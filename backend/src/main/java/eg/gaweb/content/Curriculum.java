package eg.gaweb.content;

import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/curriculum")
public class Curriculum {
    public record Node(long id,String type,String nameAr,String nameEn,Long parentId,int displayOrder,
                       boolean hasChildren,boolean published,long questionCount,long playableCount,List<String> languages,
                       String provenance) {}

    private final JdbcTemplate db;
    public Curriculum(JdbcTemplate db) { this.db=db; }

    @GetMapping("/{group:stages|grades|terms|subjects|units|lessons|topics|years|branches|countries}")
    List<Node> browse(Principal actor,@PathVariable String group,@RequestParam(required=false) Long parentId,
            @RequestParam(defaultValue="0") int page) {
        return nodes(actor.getName(),group.substring(0,group.length()-1).toUpperCase(Locale.ROOT)
            .replace("COUNTRIE","COUNTRY").replace("BRANCHE","BRANCH"),parentId,null,page);
    }

    @GetMapping("/children")
    List<Node> children(Principal actor,@RequestParam long parentId,@RequestParam(defaultValue="0") int page) {
        return nodes(actor.getName(),"",parentId,null,page);
    }

    @GetMapping("/nodes/{id}")
    Node node(Principal actor,@PathVariable long id) {
        return nodes(actor.getName(),"",null,id,0).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND,"INVALID_CURRICULUM_SELECTION"));
    }

    public List<Node> grades(String user,int grade) {
        return nodes(user,"GRADE",null,null,0).stream().filter(n->n.displayOrder()==grade).toList();
    }

    private List<Node> nodes(String user,String level,Long parent,Long id,int page) {
        if (page<0 || parent!=null && !db.queryForObject("""
            select exists(select from gaweb.content where kind='CURRICULUM' and id=? and gaweb.visible(id,?,true))
            """,Boolean.class,parent,user)) throw new ResponseStatusException(BAD_REQUEST,"INVALID_CURRICULUM_SELECTION");
        return db.query("""
            with recursive roots as (
              select c.*,coalesce(data->>'level','UNKNOWN') lvl from gaweb.content c
              where kind='CURRICULUM' and gaweb.visible(id,?,false)
               and (?='' or data->>'level'=?) and (?::bigint is null or parent_id=?)
               and (?::bigint is null or id=?) order by id limit 50 offset ?
            ), tree(root,id,kind,language) as (
              select id,id,kind,language from roots
              union select t.root,c.id,c.kind,c.language from tree t join gaweb.content c on c.parent_id=t.id
              where gaweb.visible(c.id,?,false)
            )
            select r.*,case when data->>'order' ~ '^[0-9]{1,8}$' then (data->>'order')::int else 0 end sort_order,
              data->>'en' english, data->>'ar' arabic,
              case when owner_key is null and (id<=203 or data->>'demo'='true') then 'DEMO' when visibility='PRIVATE' then 'PRIVATE'
                when approved then 'REVIEWED' else 'COMMUNITY' end origin,exists(select from gaweb.content c where c.parent_id=r.id and gaweb.visible(c.id,?,false)) children,
              (select count(*) from tree where root=r.id and kind='QUESTION') total,
              (select count(*) from tree t join gaweb.content q on q.id=t.id where root=r.id and t.kind='QUESTION'
                and (q.owner_key=? or q.approved)) playable,
              array(select distinct language from tree where root=r.id and kind='QUESTION' order by language) langs
            from roots r order by id
            """,(r,i)->{
                long key=r.getLong("id");
                String type=r.getString("lvl");
                String title=r.getString("title");
                var labels=labels(key,title);
                if (r.getString("english")!=null) labels[1]=r.getString("english");
                if (r.getString("arabic")!=null) labels[0]=r.getString("arabic");
                return new Node(key,type,labels[0],labels[1],r.getObject("parent_id",Long.class),
                    r.getInt("sort_order"),r.getBoolean("children"),r.getBoolean("published"),r.getLong("total"),r.getLong("playable"),
                    Arrays.asList((String[])r.getArray("langs").getArray()),
                    r.getString("origin"));
            },user,level,level,parent,parent,id,id,page*50L,user,user,user);
    }

    private String[] labels(long key,String title) {
        String en=switch(Long.toString(key)) {
            case "1" -> "Egypt (demo)";
            case "2" -> "General";
            case "200" -> "Mathematics";
            case "201" -> "Numbers";
            case "202" -> "Counting";
            case "203" -> "Counting to ten";
            case "811" -> "Science";
            case "812", "822" -> "Literature";
            case "823" -> "Natural sciences";
            case "824" -> "Mathematics";
            default -> title.replace("ابتدائي","Primary").replace("إعدادي","Preparatory")
                .replace("ثانوي","Secondary").replace("الترم","Term");
        };
        return new String[]{title,en};
    }
}
