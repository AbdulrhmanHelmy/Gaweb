package eg.gaweb.content;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

import static eg.gaweb.content.ContentRules.require;
import static org.springframework.http.HttpStatus.*;

@Service
@Validated
public class ContentLibrary {
    private static final String READ = """
        select c.*, coalesce(owner_key=?,false) or (kind='CURRICULUM' and manager) as editable
        from gaweb.content c cross join (
            select exists(select 1 from gaweb.accounts where id=? and role='ADMIN') as manager
        ) permissions
        where not archived and ((kind='CURRICULUM' and manager) or gaweb.visible(c.id,?,?))
        """;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final SecureRandom ids = new SecureRandom();

    public ContentLibrary(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    private ContentItem map(ResultSet row, int index) throws SQLException {
        return new ContentItem(row.getLong("id"),row.getString("kind"),row.getString("title"),
            row.getObject("parent_id",Long.class),row.getString("language"),row.getString("visibility"),
            row.getBoolean("published"),json.readValue(row.getString("data"),Map.class),
            row.getInt("version"),row.getBoolean("editable"));
    }

    private void requireAdult(String user) {
        if (db.queryForObject("select exists(select from gaweb.accounts where id=? and minor)",
                Boolean.class,Long.valueOf(user))) throw new ResponseStatusException(FORBIDDEN);
    }

    private boolean admin(String user) {
        return Boolean.TRUE.equals(db.queryForObject(
            "select exists(select 1 from gaweb.accounts where id=? and role='ADMIN')",Boolean.class,Long.valueOf(user)));
    }

    public List<ContentItem> search(String user,String kind,String query,int page) {
        return db.query(READ + """
            and (?='' or kind=?) and (?='' or strpos(lower(title),lower(?))>0
                or strpos(lower((data->'tags')::text),lower(?))>0)
            order by editable desc,id limit 100 offset ?
            """,this::map,user,Long.valueOf(user),user,false,kind,kind,query,query,query,page*100L);
    }

    public ContentItem get(long id,String user) {
        return db.query(READ+" and id=?",this::map,user,Long.valueOf(user),user,true,id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }

    public ContentItem question(long id,String user) {
        var item = get(id,user);
        require(item.kind().equals("QUESTION") && item.published());
        return item;
    }

    private void checkParent(ContentItem input,String user) {
        if (input.parentId()==null) return;
        var parent = get(input.parentId(),user);
        require(parent.editable() || parent.kind().equals("CURRICULUM"));
        require(!Set.of("QUESTION","QUIZ").contains(parent.kind()));
        if (input.id()!=null) {
            var cycle = db.queryForObject("""
                with recursive ancestors as (
                    select id,parent_id from gaweb.content where id=?
                    union select c.id,c.parent_id from gaweb.content c join ancestors a on a.parent_id=c.id
                ) select exists(select 1 from ancestors where id=?)
                """,Boolean.class,input.parentId(),input.id());
            if (Boolean.TRUE.equals(cycle)) throw new ResponseStatusException(BAD_REQUEST,"INVALID_CONTENT_HIERARCHY");
        }
    }

    @Transactional
    public ContentItem save(@Valid @NotNull ContentItem input,String user) {
        if (input.published()) requireAdult(user);
        if (input.id()!=null && !input.kind().equals("CURRICULUM")) {
            var existing=get(input.id(),user);
            if (!existing.editable()) throw new ResponseStatusException(FORBIDDEN);
        }
        boolean curriculum = input.kind().equals("CURRICULUM");
        if (curriculum && !admin(user)) {
            throw new ResponseStatusException(FORBIDDEN);
        }
        String data = json.writeValueAsString(input.data());
        if (input.data().containsKey("level") && curriculum)
            require(input.data().get("level") instanceof String level && level.matches("[A-Z_]{1,40}"));
        require(data.length() <= 16000 && !data.contains("\\u0000") && !input.title().contains("\0"));
        if (input.kind().equals("QUESTION")) ContentRules.question(input.data());
        if (input.kind().equals("QUIZ")) {
            for (long ref : ContentRules.references(input.data())) {
                var source = get(ref,user);
                require(source.kind().equals("QUESTION") && (source.editable()
                    || Boolean.TRUE.equals(source.data().get("reusable"))));
                require(!input.published() || source.published());
            }
        }
        if (input.parentId()!=null) {
            db.queryForList("select pg_advisory_xact_lock(3003)");
            checkParent(input,user);
        }
        long id;
        if (input.id()==null) {
            id = ids.nextLong(1000,1L << 53);
            db.update("""
                insert into gaweb.content(id,owner_key,kind,title,parent_id,language,visibility,published,data)
                values (?,?,?,?,?,?,?,?,?::jsonb)
                """,id,user,input.kind(),input.title(),input.parentId(),input.language(),input.visibility(),input.published(),data);
        } else {
            id = input.id();
            int changed = db.update("""
                update gaweb.content set title=?,parent_id=?,language=?,visibility=?,published=?,data=?::jsonb,
                    version=version+1, updated_at=now(), approved=false
                where not archived and id=? and kind=? and version=? and (owner_key=? or ?)
                """,input.title(),input.parentId(),input.language(),input.visibility(),input.published(),data,
                id,input.kind(),input.version(),user,curriculum);
            if (changed==0) throw new ResponseStatusException(CONFLICT);
        }
        var result = db.queryForObject("select *,true as editable from gaweb.content where id=?",this::map,id);
        db.update("insert into gaweb.content_history values (?,?,?::jsonb)",id,result.version(),json.writeValueAsString(result));
        return result;
    }

    @Transactional
    public List<ContentItem> importDrafts(@NotEmpty @Size(max=100) List<@NotNull @Valid ContentItem> items,String user) {
        var sources=new HashSet<Long>();
        for (var item:items) {
            if (item.id()!=null) require(item.id()>0 && sources.add(item.id()));
        }
        // Resolve dependencies inside the uploaded file only. Never bind a foreign ID to this database.
        var pending=new ArrayList<>(items);
        var imported=new HashMap<Long,Long>();
        var drafts=new ArrayList<ContentItem>();
        while (!pending.isEmpty()) {
            int before=pending.size();
            for (var iterator=pending.iterator();iterator.hasNext();) {
                var item=iterator.next();
                if (item.parentId()!=null && sources.contains(item.parentId()) && !imported.containsKey(item.parentId())) continue;
                var data=new HashMap<>(item.data());
                if ("QUIZ".equals(item.kind())) {
                    var refs=ContentRules.references(data);
                    require(sources.containsAll(refs));
                    if (!imported.keySet().containsAll(refs)) continue;
                    data.put("questions",refs.stream().map(imported::get).toList());
                }
                var draft=save(new ContentItem(null,item.kind(),item.title(),imported.get(item.parentId()),
                    item.language(),"PRIVATE",false,data,0,true),user);
                if (item.id()!=null) imported.put(item.id(),draft.id());
                drafts.add(draft);
                iterator.remove();
            }
            require(pending.size()<before);
        }
        return drafts;
    }
    @Transactional
    public List<ContentItem> bulk(@NotEmpty @Size(max=100) List<@NotNull @Valid ContentItem> items,String user) {
        return items.stream().map(item -> save(item,user)).toList();
    }

    @Transactional
    public ContentItem copy(long id,String user) {
        var source = get(id,user);
        if (!source.editable() && !Boolean.TRUE.equals(source.data().get("reusable"))) {
            throw new ResponseStatusException(FORBIDDEN);
        }
        return save(source.copyDraft(),user);
    }

    public List<ContentItem> history(long id,String user,int page) {
        if (!get(id,user).editable()) throw new ResponseStatusException(FORBIDDEN);
        return db.query("""
            select snapshot from gaweb.content_history where content_id=? order by version desc limit 50 offset ?
            """,(rs,n)->json.readValue(rs.getString(1),ContentItem.class),id,page*50L);
    }

    @Transactional
    public void grant(long id,String user,List<String> emails) {
        requireAdult(user);
        if (db.queryForList("select id from gaweb.content where id=? and not archived and owner_key=? for update",id,user).isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND);
        }
        db.update("delete from gaweb.content_access where content_id=?",id);
        for (String email : emails) {
            db.update("""
                insert into gaweb.content_access select ?,id from gaweb.accounts
                where email=lower(?) and verified and not minor on conflict do nothing
                """,id,email.strip());
        }
    }
}
