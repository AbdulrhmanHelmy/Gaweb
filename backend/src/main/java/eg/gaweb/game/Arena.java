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
    enum Difficulty {
        EASY(35), MEDIUM(65), HARD(90);
        final int accuracy;
        Difficulty(int accuracy) { this.accuracy=accuracy; }
    }
    record Rules(@NotNull Mode mode, @Min(5) @Max(120) int seconds,
                 @NotEmpty @Size(max=30) List<@Positive @NotNull Long> questions, Difficulty difficulty) {
        Rules(Mode mode,int seconds,List<Long> questions) {
            this(mode,seconds,questions,Difficulty.MEDIUM);
        }
    }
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
        int accuracy=rules.difficulty()==null?65:rules.difficulty().accuracy;
        db.update("""
            insert into gaweb.games(code,host,mode,rounds,seconds,settings,difficulty)
            values(?,?,?,?::jsonb,?,?::jsonb,?)
            """,code,player,mode.name(),mapper.writeValueAsString(rounds),mode==Mode.RANKED?20:rules.seconds(),
            mapper.writeValueAsString(rules),accuracy);
        enroll(code,player);
        if(mode==Mode.ADVENTURE) {
            var cleared=db.queryForObject("""
                select coalesce((select cleared from gaweb.adventures where player=? and route=?),0)
                """,Integer.class,player,rules.questions().toString());
            if(cleared<rounds.size()) {
                db.update("update gaweb.players set turn=? where game=? and player=?",cleared,code,player);
            }
        }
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
            select host,mode,starts,seconds,rounds::text as deck,difficulty,settings::text as rules,
                bracket::text as tree from gaweb.games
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
                if(mode==Mode.TOURNAMENT) {
                    check((1 << Math.min(5,mapper.readValue((String)game.get("deck"),Round[].class).length))>=players.size());
                    Collections.shuffle(players);
                    db.update("update gaweb.games set bracket=?::jsonb where code=?",
                        mapper.writeValueAsString(List.of(players)),code);
                }
                startClock(code);
            }
        }
    }

    @PostMapping("/{code}/rematch")
    public UUID rematch(@PathVariable UUID code,Principal user) {
        var game=lock(code);
        check(game.get("rules")!=null && !Set.of("RANKED","DAILY").contains(game.get("mode")));
        check(db.queryForObject("select exists(select from gaweb.players where game=? and player=? and finished)",
            Boolean.class,code,Long.valueOf(user.getName())));
        return create(mapper.readValue((String)game.get("rules"),Rules.class),user);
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
        if (game.get("starts")!=null && !Set.of("ASYNC","TOURNAMENT","ADVENTURE").contains(game.get("mode"))) {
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
        if(mode==Mode.TOURNAMENT) {
            return tournament(code,player,answer,game,deck,people,elapsed);
        }
        long remaining=(mode==Mode.SPEED || mode==Mode.ADVENTURE?seconds:(turn+1)*seconds)-elapsed;
        result.put("turn",turn);
        result.put("total",deck.length);
        result.put("countdown",Math.max(0,-elapsed));
        result.put("remaining",Math.max(0,remaining));
        if(mode==Mode.BOT) {
            result.put("accuracy",game.get("difficulty"));
            result.put("bot",db.queryForObject(
                "select count(*)*100 from generate_series(1,?) i where abs(hashtext(? || i::text)::bigint)%100<?",
                Integer.class,turn,code.toString(),game.get("difficulty")));
        }
        if(mode==Mode.ADVENTURE) {
            int misses=db.queryForObject("select count(*) from gaweb.moves where game=? and player=? and not correct",
                Integer.class,code,player);
            result.put("cleared",turn-misses);
        }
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
        if(mode==Mode.ADVENTURE) {
            int cleared=right?turn+1:turn;
            var rules=mapper.readValue((String)game.get("rules"),Rules.class);
            db.update("""
                insert into gaweb.adventures(player,route,cleared) values(?,?,?)
                on conflict(player,route) do update set cleared=greatest(gaweb.adventures.cleared,excluded.cleared),
                    updated=now()
                """,player,rules.questions().toString(),cleared);
            db.update("""
                delete from gaweb.adventures where player=? and route in (
                    select route from gaweb.adventures where player=? order by updated desc offset 100)
                """,player,player);
            if(!done) startClock(code);
        }
        socket.changed(code);
        if(mode!=Mode.EXAM) result.put("correct",right);
        result.put("finished",done);
        return result;
    }

    private Map<String,Object> tournament(UUID code,long player,Answer answer,Map<String,Object> game,
            Round[] deck,List<Map<String,Object>> people,long elapsed) {
        var bracket=mapper.readValue((String)game.get("tree"),long[][].class);
        int stage=bracket.length-1;
        long[] entrants=bracket[stage];
        var result=new HashMap<String,Object>();
        result.put("mode","TOURNAMENT");
        result.put("host",game.get("host").equals(player));
        result.put("players",people);
        result.put("bracket",bracket);
        result.put("turn",stage);
        result.put("total",Integer.numberOfTrailingZeros(Integer.highestOneBit(bracket[0].length-1))+1);
        result.put("finished",entrants.length==1);
        if(entrants.length==1) {
            check(answer==null);
            result.put("champion",entrants[0]);
            return result;
        }
        long remaining=(int)game.get("seconds")-elapsed;
        result.put("countdown",Math.max(0,-elapsed));
        result.put("remaining",Math.max(0,remaining));
        var moves=new HashMap<Long,Boolean>();
        db.query("select player,correct from gaweb.moves where game=? and turn=?",
            (org.springframework.jdbc.core.RowCallbackHandler)rs->moves.put(rs.getLong(1),rs.getBoolean(2)),code,stage);
        boolean active=Arrays.stream(entrants).anyMatch(id->id==player);
        var round=deck[stage];
        if(answer!=null) {
            check(active && elapsed>=0 && remaining>0 && stage==answer.turn() && !moves.containsKey(player));
            boolean correct=round.answers().equals(answer.choices());
            db.update("insert into gaweb.moves values(?,?,?,?)",code,player,stage,correct);
            db.update("update gaweb.players set score=score+?,turn=turn+1 where game=? and player=?",
                correct?100:0,code,player);
            moves.put(player,correct);
            result.put("correct",correct);
            socket.changed(code);
        }
        if(moves.size()==entrants.length || remaining<=0) {
            var winners=new ArrayList<Long>();
            for(int i=0;i<entrants.length;i+=2) {
                long left=entrants[i];
                if(i+1==entrants.length) {
                    winners.add(left);
                    continue;
                }
                long right=entrants[i+1];
                boolean leftWins=outcome(moves.get(left))>=outcome(moves.get(right));
                winners.add(leftWins?left:right);
                db.update("update gaweb.players set finished=true where game=? and player=?",
                    code,leftWins?right:left);
            }
            db.update("update gaweb.games set bracket=bracket || ?::jsonb where code=?",
                mapper.writeValueAsString(List.of(winners)),code);
            if(winners.size()==1) {
                db.update("update gaweb.players set finished=true where game=? and player=?",code,winners.getFirst());
            } else {
                startClock(code);
            }
            socket.changed(code);
        } else if(active && elapsed>=0 && !moves.containsKey(player)) {
            result.put("title",round.title());
            result.put("options",round.options());
        } else if(elapsed>=0) {
            result.put("waiting",true);
        }
        return result;
    }

    private static int outcome(Boolean correct) {
        if(correct==null) return 0;
        return correct?2:1;
    }
}




