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

    static String league(long rating) {
        if (rating >= 1300) return "DIAMOND";
        if (rating >= 1100) return "GOLD";
        if (rating >= 1000) return "SILVER";
        return "BRONZE";
    }

    record Zone(@NotBlank @Size(max=80) String timeZone) {}

    @PutMapping("/time-zone")
    public void zone(@Valid @RequestBody Zone input,Principal actor) {
        Arena.check(java.time.ZoneId.getAvailableZoneIds().contains(input.timeZone()));
        Arena.check(db.queryForObject("select exists(select from pg_timezone_names where name=?)",
            Boolean.class,input.timeZone()));
        db.update("update gaweb.accounts set time_zone=? where id=?",input.timeZone(),Long.valueOf(actor.getName()));
    }

    Map<String,Object> totals(long id) {
        var summary=db.queryForMap("""
            select count(*) as matches, coalesce(sum(score),0) as xp,
            1000+coalesce(sum(rating_delta),0) as rating,
            count(*) filter(where rating_delta>0) as wins,
            count(distinct played::date) as days,
            coalesce(sum(score),0)/100 - 10*(select count(*) from gaweb.cosmetics where player=?) as coins
            from gaweb.results where player=?
            """,id,id);
        var settings=db.queryForMap("""
            select time_zone,not minor or (guardian_id is not null and multiplayer_allowed) as multiplayer
            from gaweb.accounts where id=?
            """,id);
        String zone=(String)settings.get("time_zone");
        summary.put("timeZone",zone);
        summary.put("multiplayerAllowed",settings.get("multiplayer"));
        // A streak stays live until a complete local day passes without activity.
        summary.put("streak",db.queryForObject("""
            with activity(day) as (
                select (played at time zone ?)::date from gaweb.results where player=?
                union select (attempted_at at time zone ?)::date from gaweb.attempts where account_id=?
            ), runs as (
                select day,day-(row_number() over(order by day))::int as run from activity
                where day<=(now() at time zone ?)::date
            )
            select coalesce((select count(*) from runs group by run
                having max(day)>=(now() at time zone ?)::date-1 order by run desc limit 1),0)
            """,Long.class,zone,id,zone,id,zone,zone));
        summary.put("league",league(((Number)summary.get("rating")).longValue()));
        return summary;
    }

    @GetMapping
    public Map<String,Object> mine(Principal principal) {
        long id=Long.parseLong(principal.getName());
        var summary=totals(id);
        var season=db.queryForMap("""
            select max(s.id) as id,1000+coalesce(sum(r.rating_delta),0) as rating
            from gaweb.seasons s left join gaweb.results r on r.player=? and r.mode='RANKED'
            and (r.played at time zone 'UTC')::date between s.starts and s.ends
            where (now() at time zone 'UTC')::date between s.starts and s.ends
            """,id);
        summary.put("activeSeason",season.get("id"));
        summary.put("seasonRating",season.get("rating"));
        summary.put("seasonLeague",league(((Number)season.get("rating")).longValue()));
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
        @RequestParam(required=false) String subject,@RequestParam(required=false) Integer season,
        @RequestParam(defaultValue="false") boolean friends) {
        long viewer=Long.parseLong(principal.getName());
        return db.queryForList("""
            select a.name,a.avatar,1000+sum(r.rating_delta) as rating from gaweb.results r
            join gaweb.accounts a on a.id=r.player
            where r.mode='RANKED' and a.public_profile and not a.minor and not a.suspended
            and ((?::int is null and played>=date_trunc(?,now(),'UTC')) or exists(
                select 1 from gaweb.seasons s where s.id=? and (played at time zone 'UTC')::date between starts and ends))
            and (?::text is null or a.board_country=?)
            and (?::int is null or a.board_grade=?)
            and (?::text is null or ?=any(r.subjects))
            and (not ? or a.id=? or exists(
                select 1 from gaweb.connections x join gaweb.connections y on y.target=x.person and y.person=x.target
                where x.person=? and x.target=a.id and x.requested and y.requested))
            and not exists(select 1 from gaweb.connections where blocked and
                ((person=a.id and target=?) or (target=a.id and person=?)))
            group by a.id order by rating desc,a.id limit 50
            """,season,period.name().toLowerCase(Locale.ROOT),season,country,country,grade,grade,subject,subject,
            friends,viewer,viewer,viewer,viewer);
    }
}
