package eg.gaweb.admin;

import java.security.Principal;
import java.time.LocalDate;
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

    enum Operation { SUSPEND, RESTORE, ROLE, APPROVE, HIDE, RESOLVE, CANCEL, LIMIT, REMOVE }
    record Change(@NotNull Operation operation, @Min(0) long id, @Min(0) int version,
                  @Size(max=20) String role, UUID code) {}

    private boolean manager(long user) {
        String role = db.queryForObject("select role from gaweb.accounts where id=? and verified and not suspended",
            String.class,user);
        if ("ADMIN".equals(role)) return true;
        if (!"MODERATOR".equals(role)) throw new ResponseStatusException(FORBIDDEN);
        return false;
    }

    record PrivateQuestion(@NotBlank @Size(max=500) String title,
        @NotNull @Size(min=2,max=10) List<@NotBlank @Size(max=200) String> options,
        @NotEmpty @Size(max=10) List<@NotNull @Min(0) Integer> answers,
        @NotNull @Pattern(regexp="[A-Z]{1,40}") String subject, @Positive Long scopeId) {}

    @PostMapping("/ranked")
    @Transactional
    public void addRanked(@Valid @RequestBody PrivateQuestion question, Principal actor) {
        long admin=requireAdmin(actor);
        if(new HashSet<>(question.options).size()!=question.options.size()
            || new HashSet<>(question.answers).size()!=question.answers.size()
            || Collections.max(question.answers)>=question.options.size()) throw new ResponseStatusException(BAD_REQUEST);
        if(question.scopeId()!=null && !db.queryForObject("""
            select exists(select from gaweb.content where id=? and kind='CURRICULUM' and gaweb.visible(id,null,false))
            """,Boolean.class,question.scopeId())) throw new ResponseStatusException(BAD_REQUEST);
        String payload=new tools.jackson.databind.ObjectMapper().writeValueAsString(question);
        Integer id=db.queryForObject("""
            insert into gaweb.competition_pool(payload,subject,scope_id)
            values(?::jsonb,?,?) returning id
            """,Integer.class,payload,question.subject,question.scopeId());
        db.update("insert into gaweb.audit_log(actor,operation,target) values (?,'RANKED',?)",admin,id.toString());
    }

    enum Category { SEASON, ACHIEVEMENT }
    enum Metric { MATCHES, WINS, XP, DAYS }
    record Rule(@NotNull Category category, @Positive Integer id,
                @NotBlank @Size(max=100) String en, @NotBlank @Size(max=100) String ar,
                LocalDate starts, LocalDate ends, Metric metric, @Positive Integer goal) {}

    private long requireAdmin(Principal actor) {
        long user = Long.parseLong(actor.getName());
        if (!manager(user)) throw new ResponseStatusException(FORBIDDEN);
        return user;
    }

    @PostMapping("/rules")
    @Transactional
    public void save(@Valid @RequestBody Rule rule,Principal actor) {
        long user = requireAdmin(actor);
        Integer id = rule.id;
        if (rule.category==Category.SEASON) {
            if (rule.starts==null || rule.ends==null || rule.ends.isBefore(rule.starts))
                throw new ResponseStatusException(BAD_REQUEST);
            db.execute("lock table gaweb.seasons in share row exclusive mode");
            if (Boolean.TRUE.equals(db.queryForObject("""
                select exists(select from gaweb.seasons where id is distinct from ? and starts<=? and ends>=?)
                """,Boolean.class,id,rule.ends,rule.starts))) throw new ResponseStatusException(CONFLICT);
            if (id==null) id=db.queryForObject("""
                insert into gaweb.seasons(en,ar,starts,ends) values(?,?,?,?) returning id
                """,Integer.class,rule.en,rule.ar,rule.starts,rule.ends);
            else if (db.update("update gaweb.seasons set en=?,ar=?,starts=?,ends=? where id=?",
                rule.en,rule.ar,rule.starts,rule.ends,id)!=1) throw new ResponseStatusException(NOT_FOUND);
        } else {
            if (rule.metric==null || rule.goal==null || rule.goal<=0) throw new ResponseStatusException(BAD_REQUEST);
            if (id==null) id=db.queryForObject("""
                insert into gaweb.achievements(en,ar,metric,goal) values(?,?,?,?) returning id
                """,Integer.class,rule.en,rule.ar,rule.metric.name(),rule.goal);
            else if (db.update("update gaweb.achievements set en=?,ar=?,metric=?,goal=? where id=?",
                rule.en,rule.ar,rule.metric.name(),rule.goal,id)!=1) throw new ResponseStatusException(NOT_FOUND);
        }
        db.update("insert into gaweb.audit_log(actor,operation,target) values(?,?,?)",user,
            rule.id==null?"CREATE":"EDIT",rule.category+" "+id);
    }

    @DeleteMapping("/rules/{category}/{id}")
    @Transactional
    public void delete(@PathVariable Category category,@PathVariable int id,Principal actor) {
        long user = requireAdmin(actor);
        int changed = db.update(category==Category.SEASON ?
            "delete from gaweb.seasons where id=?" : "delete from gaweb.achievements where id=?",id);
        if (changed!=1) throw new ResponseStatusException(NOT_FOUND);
        db.update("insert into gaweb.audit_log(actor,operation,target) values(?,?,?)",user,"DELETE",category+" "+id);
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
            from gaweb.discoverable where kind='QUESTION' and published and visibility='PUBLIC'
            order by approved,id desc limit 20 offset ?
            """,offset).stream().map(row -> {
                row.put("choices",Objects.toString(row.get("choices")));
                row.put("correct",Objects.toString(row.get("correct")));
                return row;
            }).toList());
        if (admin) {
            result.put("seasons",db.queryForList("""
                select id,en,ar,starts::text,ends::text from gaweb.seasons order by starts desc limit 20 offset ?
                """,offset));
            result.put("achievements",db.queryForList("""
                select id,en,ar,metric,goal from gaweb.achievements order by id desc limit 20 offset ?
                """,offset));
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
                and gaweb.visible(id,null,false) and id=? and version=? and not approved and owner_key is distinct from ?
                """,id,request.version,actor.getName());
            case CANCEL -> db.update("update gaweb.games set cancelled=true where code=? and not cancelled and expires>now()",request.code);
            case LIMIT -> db.update("update gaweb.ai_policy set daily=? where ? between 0 and 100",id,id);
            case REMOVE -> {
                db.execute("lock table gaweb.competition_pool in share row exclusive mode");
                yield db.update("delete from gaweb.competition_pool where id=?",id);
            }
        };
        if (changed!=1) throw new ResponseStatusException(CONFLICT);
        String target = op==Operation.CANCEL ? request.code.toString() : Long.toString(id);
        if (op==Operation.ROLE) target += " " + request.role;
        db.update("insert into gaweb.audit_log(actor,operation,target) values (?,?,?)",user,op.name(),target);
    }
}
