package eg.gaweb.game;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.*;

@RestController
@RequestMapping("/api/rewards")
public class Rewards {
    private final JdbcTemplate db;
    public Rewards(JdbcTemplate db) {this.db=db;}

    @GetMapping
    public Map<String,Object> mine(Principal principal) {
        long id=Long.parseLong(principal.getName());
        var summary=db.queryForMap("""
            select count(*) as matches, coalesce(sum(score),0) as xp,
            1000+coalesce(sum(rating_delta),0) as rating,
            count(*) filter(where rating_delta>0) as wins,
            count(distinct played::date) as days,
            coalesce(sum(score),0)/100 - 10*(select count(*) from gaweb.cosmetics where player=?) as coins
            from gaweb.results where player=?
            """,id,id);
        summary.put("items",db.queryForList("select item from gaweb.cosmetics where player=?",String.class,id));
        return summary;
    }

    record Purchase(@NotNull @Pattern(regexp="🌙|🦅|💎") String item) {}
    @Transactional
    @PostMapping
    public void equip(@Valid @RequestBody Purchase purchase,Principal principal) {
        long id=Long.parseLong(principal.getName());
        db.queryForObject("select id from gaweb.accounts where id=? for update",Long.class,id);
        var owned=(List<?>)mine(principal).get("items");
        if(!owned.contains(purchase.item())) {
            Arena.check(((Number)mine(principal).get("coins")).longValue()>=10);
            db.update("insert into gaweb.cosmetics values(?,?)",id,purchase.item());
        }
        db.update("update gaweb.accounts set avatar=? where id=?",purchase.item(),id);
    }

    enum Period { WEEK, QUARTER, YEAR }
    @GetMapping("/board")
    public List<Map<String,Object>> board(@RequestParam Period period,Principal principal) {
        return db.queryForList("""
            select a.name,a.avatar,1000+sum(r.rating_delta) as rating from gaweb.results r
            join gaweb.accounts a on a.id=r.player
            where r.mode='RANKED' and a.public_profile and not a.minor
            and played>=date_trunc(?,now())
            and not exists(select 1 from gaweb.connections where blocked and
                ((person=a.id and target=?) or (target=a.id and person=?)))
            group by a.id order by rating desc,a.id limit 50
            """,period.name().toLowerCase(Locale.ROOT),Long.valueOf(principal.getName()),Long.valueOf(principal.getName()));
    }
}
