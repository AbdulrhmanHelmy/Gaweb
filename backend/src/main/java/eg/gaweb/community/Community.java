package eg.gaweb.community;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/community")
@Transactional
public class Community {
    private final JdbcTemplate db;

    public Community(JdbcTemplate db) {
        this.db = db;
    }

    record Entry(long id,String title,String language,String kind,String creator,boolean saved,
        Integer stars,Double average,String reaction,int recent) {}
    record Person(long id,String name,String avatar,boolean follows,boolean requested,boolean incoming,boolean blocked) {}
    record Connection(boolean follows,boolean requested,boolean blocked) {}
    record Review(boolean saved,@Min(1) @Max(5) Integer stars,@Pattern(regexp="👏|🔥|💡") String reaction) {}
    record Flag(@NotBlank @Size(max=500) String reason) {}

    static void requireRow(int rows) {
        if (rows!=1) throw new ResponseStatusException(NOT_FOUND);
    }

    @GetMapping
    public List<Entry> discover(Principal actor,@RequestParam(defaultValue="") @Size(max=100) String q,
        @RequestParam(defaultValue="false") boolean saved,@RequestParam(defaultValue="false") boolean following,
        @RequestParam(defaultValue="0") @Min(0) int page) {
        long user = Long.parseLong(actor.getName());
        return db.query("""
            select c.id,c.title,c.language,c.kind,case when a.public_profile and not a.minor then a.name end,
                coalesce(m.saved,false),m.stars,p.rating,m.reaction,p.recent
            from gaweb.discoverable c left join gaweb.accounts a on a.id::text=c.owner_key
            left join gaweb.reactions m on m.item=c.id and m.person=?
            left join gaweb.connections link on link.person=? and link.target=a.id
            left join gaweb.connections other on other.person=a.id and other.target=?
            cross join lateral (
                select avg(stars)::double precision rating,count(*) filter(where changed>now()-interval '7 days'
                and (saved or stars is not null or reaction is not null)) recent from gaweb.reactions where item=c.id
            ) p
            where c.published and c.visibility='PUBLIC' and c.kind<>'CURRICULUM'
                and (c.owner_key is null or a.id is not null)
                and not coalesce(link.blocked,false) and not coalesce(other.blocked,false)
                and (not ? or m.saved) and (not ? or link.follows and a.public_profile)
                and (strpos(lower(c.title),lower(?))>0 or a.public_profile and strpos(lower(a.name),lower(?))>0)
            order by p.recent desc,c.id limit 40 offset ?
            """,(r,n)->new Entry(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),
                r.getBoolean(6),r.getObject(7,Integer.class),r.getObject(8,Double.class),r.getString(9),r.getInt(10)),
            user,user,user,saved,following,q,q,page*40L);
    }

    @PutMapping("/items/{id}")
    public void review(Principal actor,@PathVariable long id,@Valid @RequestBody Review review) {
        long user = Long.parseLong(actor.getName());
        requireRow(db.update("""
            insert into gaweb.reactions(person,item,saved,stars,reaction)
            select ?,id,?,?,? from gaweb.discoverable c where id=? and published and visibility='PUBLIC'
            and (owner_key is distinct from ? or (?::integer is null and ?::text is null))
            and not exists(select 1 from gaweb.connections where blocked and
                ((person=? and target::text=c.owner_key) or (target=? and person::text=c.owner_key)))
            on conflict(person,item) do update set saved=excluded.saved,stars=excluded.stars,
                reaction=excluded.reaction,changed=now()
            """,user,review.saved(),review.stars(),review.reaction(),id,actor.getName(),review.stars(),review.reaction(),user,user));
    }

    @PostMapping("/items/{id}/report")
    public void report(Principal actor,@PathVariable long id,@Valid @RequestBody Flag flag) {
        db.update("""
            insert into gaweb.reports(reporter,item,reason)
            select ?,id,? from gaweb.discoverable where id=? and published and visibility='PUBLIC' on conflict do nothing
            """,Long.valueOf(actor.getName()),flag.reason(),id);
    }

    @GetMapping("/people")
    public List<Person> people(Principal actor,@RequestParam(defaultValue="") @Size(max=60) String q) {
        long user = Long.parseLong(actor.getName());
        return db.query("""
            select a.id,a.name,a.avatar,x.follows,x.requested,y.requested,x.blocked from gaweb.accounts a
            left join gaweb.connections x on x.person=? and x.target=a.id
            left join gaweb.connections y on y.target=? and y.person=a.id
            where a.id<>? and a.verified and a.public_profile and not a.minor and not coalesce(y.blocked,false)
            and strpos(lower(a.name),lower(?))>0
            order by coalesce(y.requested,false) desc,coalesce(x.requested,false) desc,a.id limit 50
            """,(r,n)->new Person(r.getLong(1),r.getString(2),r.getString(3),r.getBoolean(4),r.getBoolean(5),
                r.getBoolean(6),r.getBoolean(7)),user,user,user,q);
    }

    @PutMapping("/people/{id}")
    public void connect(Principal actor,@PathVariable long id,@RequestBody Connection action) {
        long user = Long.parseLong(actor.getName());
        boolean block = action.blocked();
        db.queryForList("select id from gaweb.accounts where id in (?,?) order by id for update",id,user);
        requireRow(db.update("""
            insert into gaweb.connections(person,target,follows,requested,blocked)
            select me.id,other.id,?,?,? from gaweb.accounts me join gaweb.accounts other on other.id=?
            where me.id=? and me.id<>other.id and other.verified and other.public_profile and not other.minor
            and (? or (me.public_profile and not me.minor and me.verified and not exists(
                select 1 from gaweb.connections where person=other.id and target=me.id and blocked)))
            on conflict(person,target) do update set follows=excluded.follows,
                requested=excluded.requested,blocked=excluded.blocked
            """,!block && action.follows(),!block && action.requested(),block,id,user,block));
        if (block) {
            db.update("delete from gaweb.connections where person=? and target=? and not blocked",id,user);
            db.update("""
                delete from gaweb.members m using gaweb.circles r where r.id=m.circle
                and ((r.owner=? and m.person=?) or (r.owner=? and m.person=?))
                """,id,user,user,id);
        }
    }
}
