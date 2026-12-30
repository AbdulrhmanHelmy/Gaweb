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
        summary.put("profile",db.queryForMap("select board_country as country,board_grade as grade from gaweb.accounts where id=?",id));
        summary.put("badges",db.queryForList("select en,ar,metric,goal from gaweb.achievements order by id"));
        summary.put("seasons",db.queryForList("""
            select id,en,ar,starts::text,ends::text from gaweb.seasons
            where starts<=(now() at time zone 'UTC')::date order by starts desc limit 30
            """));
        summary.put("subjects",db.queryForList("select distinct subject from gaweb.competition_pool where subject is not null",String.class));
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

    record Profile(@Pattern(regexp="[A-Z]{2}") String country,@Min(1) @Max(12) Integer grade) {}

    @PutMapping("/profile")
    public void profile(@Valid @RequestBody Profile profile,Principal principal) {
        if (profile.country()!=null) Arena.check(Locale.getISOCountries(Locale.IsoCountryCode.PART1_ALPHA2).contains(profile.country()));
        db.update("update gaweb.accounts set board_country=?,board_grade=? where id=?",
            profile.country(),profile.grade(),Long.valueOf(principal.getName()));
    }

    enum Period { WEEK, QUARTER, YEAR }
    @GetMapping("/board")
    public List<Map<String,Object>> board(@RequestParam Period period,Principal principal,
        @RequestParam(required=false) String country,@RequestParam(required=false) Integer grade,
        @RequestParam(required=false) String subject,@RequestParam(required=false) Integer season) {
        return db.queryForList("""
            select a.name,a.avatar,1000+sum(r.rating_delta) as rating from gaweb.results r
            join gaweb.accounts a on a.id=r.player
            where r.mode='RANKED' and a.public_profile and not a.minor and not a.suspended
            and ((?::int is null and played>=date_trunc(?,now())) or exists(
                select 1 from gaweb.seasons s where s.id=? and (played at time zone 'UTC')::date between starts and ends))
            and (?::text is null or a.board_country=?)
            and (?::int is null or a.board_grade=?)
            and (?::text is null or ?=any(r.subjects))
            and not exists(select 1 from gaweb.connections where blocked and
                ((person=a.id and target=?) or (target=a.id and person=?)))
            group by a.id order by rating desc,a.id limit 50
            """,season,period.name().toLowerCase(Locale.ROOT),season,country,country,grade,grade,subject,subject,
            Long.valueOf(principal.getName()),Long.valueOf(principal.getName()));
    }
}
