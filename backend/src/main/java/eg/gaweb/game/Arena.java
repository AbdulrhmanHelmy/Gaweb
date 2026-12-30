package eg.gaweb.game;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/games")
@Transactional
public class Arena {
    enum Mode {
        CLASSIC, RANKED, FRIENDLY, BOT, SPEED, SURVIVAL, TEAM, ROYALE,
        ROOM, DAILY, TOURNAMENT, ADVENTURE, CARDS, EXAM, ASYNC;

        boolean lobby() {
            return switch(this) {
                case RANKED, FRIENDLY, TEAM, ROYALE, ROOM, TOURNAMENT -> true;
                default -> false;
            };
        }
    }
    record Rules(@NotNull Mode mode, @Min(5) @Max(120) int seconds,
                 @NotEmpty @Size(max=30) List<@Positive @NotNull Long> questions) {}
    record Answer(@Min(0) int turn, @NotNull @Size(max=20) Set<@Min(0) @NotNull Integer> choices) {}
    record Round(String title, List<String> options, Set<Integer> answers) {}

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final RoomSocket socket;
    public Arena(JdbcTemplate db, ObjectMapper mapper, RoomSocket socket) {
        this.socket=socket;
        this.db=db;
        this.mapper=mapper;
    }

    static void check(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(CONFLICT);
    }

    @PostMapping
    public UUID create(@Valid @RequestBody Rules rules, Principal user) {
        long player=Long.parseLong(user.getName());
        db.update("delete from gaweb.games where code in (select code from gaweb.games where expires<now() limit 50)");
        db.queryForObject("select id from gaweb.accounts where id=? for update", Long.class,player);
        check(db.queryForObject("select count(*) from gaweb.games where host=? and expires>now()",Integer.class,player)<20);
        Mode mode=rules.mode();
        if (mode==Mode.RANKED) {
            db.execute("select pg_advisory_xact_lock(38157)");
            var waiting=db.queryForList("""
                select code from gaweb.games g where mode='RANKED' and starts is null and host<>?
                and (select count(*) from gaweb.players where game=g.code)=1
                and not exists(select 1 from gaweb.connections where blocked and
                    ((person=g.host and target=?) or (target=g.host and person=?)))
                and expires>now() and not cancelled order by expires limit 1 for update
                """,UUID.class,player,player,player);
            if (!waiting.isEmpty()) {
                UUID code=waiting.getFirst();
                enroll(code,player);
                socket.changed(code);
                return code;
            }
        }
        List<Round> rounds=new ArrayList<>();
        if(mode==Mode.RANKED || mode==Mode.DAILY) {
            rounds.addAll(db.query("""
                select payload::text from gaweb.competition_pool
                order by md5(id::text || current_date::text) limit 10
                """,(rs,n)->mapper.readValue(rs.getString(1),Round.class)));
        } else {
            for(long id:rules.questions()) {
                var rows=db.query("""
                    select jsonb_build_object('title',title,'options',data->'options','answers',data->'answers')::text
                    from gaweb.content where id=? and kind='QUESTION' and visibility='PUBLIC' and published and approved
                    """,(rs,n)->mapper.readValue(rs.getString(1),Round.class),id);
                check(rows.size()==1);
                rounds.add(rows.getFirst());
            }
        }
        check(!rounds.isEmpty());
        UUID code=UUID.randomUUID();
        db.update("insert into gaweb.games(code,host,mode,rounds,seconds) values(?,?,?,?::jsonb,?)",
            code,player,mode.name(),mapper.writeValueAsString(rounds),mode==Mode.RANKED?20:rules.seconds());
        enroll(code,player);
        if(mode==Mode.ASYNC) {
            db.update("update gaweb.games set expires=now()+interval '7 days' where code=?",code);
        }
        if (!mode.lobby()) startClock(code);
        return code;
    }

    private void enroll(UUID code,long player) {
        db.update("insert into gaweb.players(game,player) values(?,?) on conflict do nothing",code,player);
    }

    private void startClock(UUID code) {
        db.update("update gaweb.games set starts=clock_timestamp()+interval '3 seconds' where code=?",code);
    }

    private Map<String,Object> lock(UUID code) {
        var result=db.queryForList("""
            select host,mode,starts,seconds,rounds::text as deck from gaweb.games
            where code=? and expires>now() and not cancelled for update
            """,code);
        if(result.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        return result.getFirst();
    }

    @PostMapping("/{code}/{action:join|ready|start|cancel}")
    public void lobby(@PathVariable UUID code,@PathVariable String action,Principal user) {
        long player=Long.parseLong(user.getName());
        var game=lock(code);
        Mode mode=Mode.valueOf((String)game.get("mode"));
        socket.changed(code);
        boolean host=game.get("host").equals(player);
        if(action.equals("cancel")) {
            check(host && (mode!=Mode.RANKED || game.get("starts")==null));
            db.update("update gaweb.games set cancelled=true where code=?",code);
            return;
        }
        check((mode.lobby() && game.get("starts")==null) || (mode==Mode.ASYNC && action.equals("join")));
        var players=db.queryForList("select player from gaweb.players where game=?",Long.class,code);
        switch(action) {
            case "join" -> {
                check(db.queryForObject("""
                    select not exists(select 1 from gaweb.connections join gaweb.players on game=?
                    where blocked and ((person=player and target=?) or (target=player and person=?)))
                    """, Boolean.class,code,player,player));
                check(mode!=Mode.RANKED && players.size()<(mode==Mode.FRIENDLY?2:32));
                enroll(code,player);
            }
            case "ready" -> {
                check(players.contains(player));
                db.update("update gaweb.players set ready=true where game=? and player=?",code,player);
            }
            case "start" -> {
                check(host && players.size()>=2 && db.queryForObject(
                    "select bool_and(ready) from gaweb.players where game=?",Boolean.class,code));
                startClock(code);
            }
        }
    }

    @GetMapping("/history")
    public List<Map<String,Object>> history(Principal user) {
        return db.queryForList("""
            select code,mode,score,finished from gaweb.players join gaweb.games on game=code
            where player=? and not cancelled order by expires desc limit 50
            """,Long.parseLong(user.getName()));
    }

    @GetMapping("/{code}")
    public Map<String,Object> view(@PathVariable UUID code,Principal user) {
        return state(code,Long.parseLong(user.getName()),null);
    }

    @PostMapping("/{code}")
    public Map<String,Object> answer(@PathVariable UUID code,Principal user,@Valid @RequestBody Answer answer) {
        return state(code,Long.parseLong(user.getName()),answer);
    }

    private Map<String,Object> state(UUID code,long player,Answer answer) {
        var game=lock(code);
        check(db.queryForObject("select exists(select from gaweb.players where game=? and player=?)",Boolean.class,code,player));
        if (game.get("starts")!=null && !"ASYNC".equals(game.get("mode"))) {
            db.update("""
                update gaweb.players p set finished=true from gaweb.games g
                where p.game=g.code and g.code=? and not p.finished and p.player<>?
                and clock_timestamp()>=g.starts+make_interval(secs=>g.seconds*
                    case when g.mode='SPEED' then 1 else jsonb_array_length(g.rounds) end)
                """,code,player);
        }
        var people=db.queryForList("""
            select player,ready,score,turn,finished from gaweb.players where game=? order by player
            """,code);
        var me=people.stream().filter(row->row.get("player").equals(player)).findFirst()
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN));
        var result=new HashMap<String,Object>();
        result.put("players",people);
        if ("TEAM".equals(game.get("mode"))) {
            int[] totals=new int[2];
            for(int i=0;i<people.size();i++) totals[i%2]+=(int)people.get(i).get("score");
            result.put("teams",totals);
        }
        result.put("host",game.get("host").equals(player));
        result.put("mode",game.get("mode"));
        if(game.get("starts")==null) return result;
        Mode mode=Mode.valueOf((String)game.get("mode"));
        int turn=(int)me.get("turn");
        int seconds=(int)game.get("seconds");
        var deck=mapper.readValue((String)game.get("deck"),Round[].class);
        Instant start=((java.sql.Timestamp)game.get("starts")).toInstant();
        if(mode==Mode.ASYNC) {
            start=db.queryForObject("select joined from gaweb.players where game=? and player=?",
                java.sql.Timestamp.class,code,player).toInstant().plusSeconds(3);
        }
        long elapsed=Instant.now().getEpochSecond()-start.getEpochSecond();
        long remaining=(mode==Mode.SPEED?seconds:(turn+1)*seconds)-elapsed;
        result.put("turn",turn);
        result.put("total",deck.length);
        result.put("countdown",Math.max(0,-elapsed));
        result.put("remaining",Math.max(0,remaining));
        if(mode==Mode.BOT) result.put("bot",db.queryForObject(
            "select count(*)*100 from generate_series(1,?) i where abs(hashtext(? || i::text)::bigint)%100<65",
            Integer.class,turn,code.toString()));
        if((boolean)me.get("finished") || elapsed<0) {
            check(answer==null);
            result.put("finished",me.get("finished"));
            return result;
        }
        Round round=deck[turn];
        if(answer==null && remaining>0) {
            result.put("title",round.title());
            result.put("options",round.options());
            if(mode==Mode.CARDS) result.put("back",round.answers());
            return result;
        }
        check(answer==null || answer.turn()==turn);
        boolean right=remaining>0 && answer!=null && round.answers().equals(answer.choices());
        boolean done=turn+1==deck.length || (mode==Mode.SPEED && remaining<=0)
            || (!right && (mode==Mode.SURVIVAL || mode==Mode.ADVENTURE || mode==Mode.ROYALE));
        db.update("insert into gaweb.moves values(?,?,?,?)",code,player,turn,right);
        db.update("update gaweb.players set turn=turn+1,score=score+?,finished=? where game=? and player=?",
            right?100:0,done,code,player);
        socket.changed(code);
        if(mode!=Mode.EXAM) result.put("correct",right);
        result.put("finished",done);
        return result;
    }
}




