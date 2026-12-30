package eg.gaweb.admin;

import java.security.Principal;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin")
public class Administration {
    private final JdbcTemplate db;

    Administration(JdbcTemplate db) { this.db = db; }

    enum Operation { SUSPEND, RESTORE, ROLE, APPROVE, HIDE, RESOLVE, CANCEL, LIMIT, INCLUDE, REMOVE }
    record Change(@NotNull Operation operation, @Min(0) long id, @Min(0) int version,
                  @Size(max=20) String role, UUID code) {}

    private boolean manager(long user) {
        String role = db.queryForObject("select role from gaweb.accounts where id=? and verified and not suspended",
            String.class,user);
        if ("ADMIN".equals(role)) return true;
        if (!"MODERATOR".equals(role)) throw new ResponseStatusException(FORBIDDEN);
        return false;
    }

    @GetMapping
    Map<String,Object> dashboard(Principal actor, @RequestParam(defaultValue="0") int page) {
        boolean admin = manager(Long.parseLong(actor.getName()));
        if (page<0 || page>100000) throw new ResponseStatusException(BAD_REQUEST);
        int offset = page*20;
        var result = new HashMap<String,Object>();
        result.put("admin",admin);
        result.put("reports", db.queryForList("""
            select r.id,r.item,r.reason,c.title from gaweb.reports r join gaweb.content c on c.id=r.item
            where not r.resolved order by r.id limit 20 offset ?
            """,offset));
        result.put("questions",db.queryForList("""
            select id,title,version,approved,data->'options' as choices,data->'answers' as correct
            from gaweb.content where kind='QUESTION' and published and visibility='PUBLIC'
            order by approved,id desc limit 20 offset ?
            """,offset).stream().map(row -> {
                row.put("choices",Objects.toString(row.get("choices")));
                row.put("correct",Objects.toString(row.get("correct")));
                return row;
            }).toList());
        if (admin) {
            result.put("users",db.queryForList("""
                select id,name,email,minor,role,suspended from gaweb.accounts order by id desc limit 20 offset ?
                """,offset));
            result.put("stats", db.queryForMap("""
                select (select count(*) from gaweb.accounts) users,
                (select count(*) from gaweb.games) games,
                (select count(*) from gaweb.ai_jobs) jobs,
                (select coalesce(sum(tokens),0) from gaweb.ai_jobs) tokens,
                (select count(*) from gaweb.ai_jobs where status='FAILED') failed,
                (select daily from gaweb.ai_policy) daily
                """));
            result.put("games",db.queryForList("""
                select code,mode,expires from gaweb.games where not cancelled and expires>now()
                order by expires desc limit 20 offset ?
                """,offset));
            result.put("pool",db.queryForList("""
                select id,payload->>'title' as title from gaweb.competition_pool order by id desc limit 20 offset ?
                """,offset));
            result.put("audit",db.queryForList("""
                select id,actor,operation,target,created from gaweb.audit_log order by id desc limit 20 offset ?
                """,offset));
        }
        return result;
    }

    private int setRole(long id, String role) {
        if (role==null || !Set.of("STUDENT","CREATOR","TEACHER","PARENT","MODERATOR","ADMIN").contains(role))
            throw new ResponseStatusException(BAD_REQUEST);
        return db.update("""
            update gaweb.accounts a set role=?,session_version=session_version+1 where id=? and not minor
            and verified and (role<>'PARENT' or not exists(select from gaweb.accounts where guardian_id=a.id))
            """,role,id);
    }

    @PostMapping
    @Transactional
    public void change(@Valid @RequestBody Change request, Principal actor) {
        long user = Long.parseLong(actor.getName());
        boolean admin = manager(user);
        var op = request.operation;
        if (!admin && op!=Operation.HIDE && op!=Operation.RESOLVE) throw new ResponseStatusException(FORBIDDEN);
        long id = request.id;
        if (id==user && (op==Operation.ROLE || op==Operation.SUSPEND)) throw new ResponseStatusException(FORBIDDEN);
        int changed = switch (op) {
            case ROLE -> setRole(id,request.role);
            case SUSPEND, RESTORE -> db.update("""
                update gaweb.accounts set suspended=?,session_version=session_version+1 where id=? and role<>'ADMIN'
                """,op==Operation.SUSPEND,id);
            case RESOLVE -> db.update("update gaweb.reports set resolved=true where id=? and not resolved",id);
            case HIDE -> db.update("""
                update gaweb.content set approved=false,published=false,version=version+1
                where id=? and version=? and published and visibility='PUBLIC' and kind='QUESTION'
                """,id,request.version);
            case APPROVE -> db.update("""
                update gaweb.content set approved=true where kind='QUESTION' and published and visibility='PUBLIC'
                and id=? and version=? and not approved and owner_key is distinct from ?
                """,id,request.version,actor.getName());
            case CANCEL -> db.update("update gaweb.games set cancelled=true where code=? and not cancelled and expires>now()",request.code);
            case LIMIT -> db.update("update gaweb.ai_policy set daily=? where ? between 0 and 100",id,id);
            case INCLUDE -> db.update("""
                insert into gaweb.competition_pool(payload)
                select jsonb_build_object('title',title,'options',data->'options','answers',data->'answers')
                from gaweb.content where id=? and approved and version=? and published and visibility='PUBLIC'
                and kind='QUESTION' and not exists(select from gaweb.competition_pool where payload->>'title'=title)
                """,id,request.version);
            case REMOVE -> {
                db.execute("lock table gaweb.competition_pool in share row exclusive mode");
                yield db.update("delete from gaweb.competition_pool where id=? and (select count(*) from gaweb.competition_pool)>1",id);
            }
        };
        if (changed!=1) throw new ResponseStatusException(CONFLICT);
        String target = op==Operation.CANCEL ? request.code.toString() : Long.toString(id);
        if (op==Operation.ROLE) target += " " + request.role;
        db.update("insert into gaweb.audit_log(actor,operation,target) values (?,?,?)",user,op.name(),target);
    }
}
