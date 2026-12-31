package eg.gaweb.community;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/circles")
@Transactional
public class Classrooms {
    private final JdbcTemplate db;
    public Classrooms(JdbcTemplate db) {
        this.db = db;
    }
    record NewCircle(@NotBlank @Size(max=100) String title,boolean classroom) {}
    record Join(@NotNull UUID invite) {}
    record Circle(int id,String title,boolean classroom,UUID invite) {}
    record Member(long id,String name,int attempted,int correct) {}
    record Task(long id,String title) {}
    record Detail(List<Member> members,List<Task> tasks,java.time.Instant deadline) {}
    record Contest(@NotNull @Min(1) @Max(10080) Integer minutes) {}

    @PostMapping("/{id}/contest")
    public void startContest(Principal actor,@PathVariable int id,@Valid @RequestBody Contest contest) {
        allowed(db.update("""
            update gaweb.circles set opening=clock_timestamp(),deadline=clock_timestamp()+make_interval(mins=>?)
            where id=? and owner=? and classroom and (deadline is null or deadline<now())
            and exists(select 1 from gaweb.tasks where circle=?)
            and exists(select 1 from gaweb.accounts where id=owner and role in ('TEACHER','ADMIN'))
            """,contest.minutes(),id,Long.valueOf(actor.getName()),id)==1);
    }
    record Family(String name,String subject,String topic,long attempts,long correct) {}

    private static void allowed(boolean ok) {
        if (!ok) throw new ResponseStatusException(FORBIDDEN);
    }

    record Child(long id,String name,boolean multiplayerAllowed,boolean groupsAllowed) {}
    record Controls(@NotNull Boolean multiplayerAllowed,@NotNull Boolean groupsAllowed) {}

    @GetMapping("/children")
    public List<Child> children(Principal actor) {
        return db.query("""
            select c.id,c.name,c.multiplayer_allowed,c.groups_allowed
            from gaweb.accounts c join gaweb.accounts p on p.id=c.guardian_id
            where p.id=? and p.role='PARENT' and p.verified and not p.suspended and c.minor
            order by c.id
            """,(rs,n)->new Child(rs.getLong(1),rs.getString(2),rs.getBoolean(3),rs.getBoolean(4)),
            Long.valueOf(actor.getName()));
    }

    @PutMapping("/children/{id}")
    public void controls(Principal actor,@PathVariable long id,@Valid @RequestBody Controls input) {
        allowed(db.update("""
            update gaweb.accounts c set multiplayer_allowed=?,groups_allowed=?
            from gaweb.accounts p where p.id=c.guardian_id and c.id=? and p.id=?
            and c.minor and p.verified and not p.suspended and p.role='PARENT'
            """,input.multiplayerAllowed(),input.groupsAllowed(),id,Long.valueOf(actor.getName()))==1);
        if (!input.groupsAllowed()) {
            db.update("""
                delete from gaweb.members m using gaweb.circles c
                where m.person=? and m.circle=c.id and not c.classroom
                """,id);
            db.update("delete from gaweb.circles where owner=? and not classroom",id);
        }
    }

    private void checkGroups(long user) {
        allowed(db.queryForObject("""
            select not minor or (guardian_id is not null and groups_allowed)
            from gaweb.accounts where id=? for update
            """,Boolean.class,user));
    }

    @PostMapping
    public UUID create(Principal actor,@Valid @RequestBody NewCircle input) {
        if (!input.classroom()) checkGroups(Long.parseLong(actor.getName()));
        return db.query("""
            insert into gaweb.circles(owner,title,classroom)
            select id,?,? from gaweb.accounts where id=? and verified
                and (not ? or role in ('ADMIN','TEACHER')) returning invite
            """,(rs,n)->rs.getObject(1,UUID.class),input.title(),input.classroom(),Long.valueOf(actor.getName()),input.classroom())
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(FORBIDDEN));
    }

    @PostMapping("/join")
    public void join(Principal actor,@Valid @RequestBody Join input) {
        long user = Long.parseLong(actor.getName());
        if (!db.queryForObject("select exists(select from gaweb.circles where invite=? and classroom)",
                Boolean.class,input.invite())) checkGroups(user);
        allowed(db.update("""
            insert into gaweb.members(circle,person) select c.id,a.id from gaweb.circles c
            join gaweb.accounts a on a.id=? and a.verified and (not a.minor or a.guardian_id is not null)
            where c.invite=? and c.owner<>a.id and not exists(select 1 from gaweb.connections
                where blocked and ((person=c.owner and target=a.id) or (person=a.id and target=c.owner)))
            on conflict do nothing
            """,user,input.invite())==1);
    }

    @GetMapping
    public List<Circle> list(Principal actor) {
        long user = Long.parseLong(actor.getName());
        return db.query("""
            select id,title,classroom,case when owner=? then invite end from gaweb.circles
            where owner=? or id in (select circle from gaweb.members where person=?) order by id desc limit 100
            """,(rs,n)->new Circle(rs.getInt(1),rs.getString(2),rs.getBoolean(3),rs.getObject(4,UUID.class)),user,user,user);
    }

    @GetMapping("/{id}")
    public Detail detail(Principal actor,@PathVariable int id) {
        long user = Long.parseLong(actor.getName());
        boolean owner = Boolean.TRUE.equals(db.queryForObject(
            "select exists(select 1 from gaweb.circles where id=? and owner=?)",Boolean.class,id,user));
        allowed(owner || Boolean.TRUE.equals(db.queryForObject(
            "select exists(select 1 from gaweb.members where circle=? and person=?)",Boolean.class,id,user)));
        var tasks = db.query("""
            select c.id,c.title from gaweb.tasks t join gaweb.discoverable c on c.id=t.question
            where t.circle=? and c.published and c.visibility='PUBLIC' order by t.assigned desc limit 100
            """,(rs,n)->new Task(rs.getLong(1),rs.getString(2)),id);
        var members = db.query("""
            select a.id,a.name,count(result.correct),count(*) filter(where result.correct)
            from gaweb.members m join gaweb.accounts a on a.id=m.person
            join gaweb.circles r on r.id=m.circle
            left join gaweb.tasks t on t.circle=r.id and r.classroom
            left join lateral (
                select correct from gaweb.attempts where account_id=m.person and question_id=t.question
                and attempted_at>=greatest(m.joined,t.assigned,r.opening)
                and (r.deadline is null or attempted_at<=r.deadline) order by id limit 1
            ) result on true
            where m.circle=? and (? or m.person=?) group by a.id order by 4 desc,3 desc,a.id limit 200
            """,(rs,n)->new Member(rs.getLong(1),rs.getString(2),rs.getInt(3),rs.getInt(4)),id,owner,user);
        var deadline=db.queryForObject("select deadline from gaweb.circles where id=?",java.sql.Timestamp.class,id);
        return new Detail(members,tasks,deadline==null?null:deadline.toInstant());
    }

    @PutMapping("/{id}/tasks/{question}")
    public void assign(Principal actor,@PathVariable int id,@PathVariable long question) {
        allowed(db.update("""
            insert into gaweb.tasks(circle,question) select r.id,c.id from gaweb.circles r
            join gaweb.accounts a on a.id=r.owner join gaweb.discoverable c on c.id=?
            where r.id=? and r.owner=? and r.classroom and (r.deadline is null or r.deadline<now()) and a.role in ('TEACHER','ADMIN')
            and c.published and c.visibility='PUBLIC' and c.kind='QUESTION'
            on conflict do nothing
            """,question,id,Long.valueOf(actor.getName()))==1);
    }

    @DeleteMapping("/{id}/members/{person}")
    public void leave(Principal actor,@PathVariable int id,@PathVariable long person) {
        long user = Long.parseLong(actor.getName());
        allowed(db.update("""
            delete from gaweb.members where circle=? and person=? and
            (person=? or exists (select 1 from gaweb.circles where id=? and owner=?))
            """,id,person,user,id,user)==1);
    }

    @GetMapping("/family")
    public List<Family> family(Principal actor) {
        return db.query("""
            select c.name,t.subject,t.topic,count(t.id),count(*) filter(where t.correct)
            from gaweb.accounts c join gaweb.accounts p on p.id=c.guardian_id
            left join gaweb.attempts t on t.account_id=c.id
            where p.id=? and p.role='PARENT' and p.verified and not p.suspended and c.minor
            group by c.id,c.name,t.subject,t.topic order by c.id,t.subject,t.topic limit 200
            """,(rs,n)->new Family(rs.getString(1),rs.getString(2),rs.getString(3),rs.getLong(4),rs.getLong(5)),
            Long.valueOf(actor.getName()));
    }
}

