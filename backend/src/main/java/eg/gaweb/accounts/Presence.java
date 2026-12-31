package eg.gaweb.accounts;

import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class Presence {
    private record Visit(long account,long version,String role,Instant seen) {}
    public record Summary(int onlineUsers,long activeMatches,int presenceWindowSeconds,Instant measuredAt) {}
    private final LinkedHashMap<String,Visit> visits = new LinkedHashMap<>();
    private final JdbcTemplate db;
    private final Clock clock;
    private final int capacity;

    @org.springframework.beans.factory.annotation.Autowired
    public Presence(JdbcTemplate db) {
        this(db,Clock.systemUTC(),10000);
    }

    Presence(JdbcTemplate db,Clock clock,int capacity) {
        this.db=db;
        this.clock=clock;
        this.capacity=capacity;
    }

    synchronized void touch(String key,long account,long version,String role) {
        visits.remove(key);
        if (visits.size()>=capacity) visits.pollFirstEntry();
        visits.put(key,new Visit(account,version,role,clock.instant()));
    }

    synchronized void remove(String key) {
        visits.remove(key);
    }

    void activity(HttpSession session,long account,long version,String role) {
        synchronized(session) {
            String key=session.getId();
            if (session.getAttribute("gaweb.visit")==null) {
                session.setAttribute("gaweb.visit",new HttpSessionBindingListener() {
                    public void valueUnbound(HttpSessionBindingEvent event) { remove(key); }
                });
            }
            touch(key,account,version,role);
        }
    }

    @Scheduled(fixedDelay=30000)
    synchronized void expire() {
        Instant cutoff=clock.instant().minusSeconds(90);
        visits.values().removeIf(v->!v.seen().isAfter(cutoff));
    }

    synchronized List<Long> online() {
        expire();
        return visits.values().stream().map(Visit::account).distinct().toList();
    }

    public Summary summary() {
        List<Visit> snapshot;
        synchronized(this) {
            expire();
            snapshot=List.copyOf(visits.values());
        }
        int count=0;
        if (!snapshot.isEmpty()) {
            count=db.queryForObject("""
                select count(distinct a.id) from gaweb.accounts a
                join unnest(?::bigint[],?::bigint[],?::text[]) v(id,version,role)
                 on a.id=v.id and a.session_version=v.version and a.role=v.role
                where a.verified and not a.suspended and (not a.minor or exists(
                  select from gaweb.accounts p where p.id=a.guardian_id and p.verified
                  and not p.suspended and p.role='PARENT'))
                """,Integer.class,snapshot.stream().map(Visit::account).toArray(Long[]::new),
                snapshot.stream().map(Visit::version).toArray(Long[]::new),
                snapshot.stream().map(Visit::role).toArray(String[]::new));
        }
        var now=clock.instant();
        long matches=db.queryForObject("""
            select count(*) from gaweb.games g where starts<=? and expires>? and not cancelled
              and exists(select from gaweb.players p where p.game=g.code and not finished and turn<jsonb_array_length(g.rounds)
                and (g.mode='CARDS' or
                    (case when g.mode='ASYNC' then p.joined else g.starts end)
                    + g.seconds * (case when g.mode in ('SPEED','ADVENTURE','TOURNAMENT') then 1
                        else jsonb_array_length(g.rounds) end) * interval '1 second'>?))
            """,Long.class,java.sql.Timestamp.from(now),java.sql.Timestamp.from(now),java.sql.Timestamp.from(now));
        return new Summary(count,matches,90,now);
    }
}
