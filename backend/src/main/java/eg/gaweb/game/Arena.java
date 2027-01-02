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
    public enum Mode {
        CLASSIC, RANKED, FRIENDLY, BOT, SPEED, SURVIVAL, TEAM, ROYALE,
        ROOM, DAILY, TOURNAMENT, ADVENTURE, CARDS, EXAM, ASYNC;

        boolean lobby() {
            return switch(this) {
                case RANKED, FRIENDLY, TEAM, ROYALE, ROOM, TOURNAMENT -> true;
                default -> false;
            };
        }
    }
    public enum Difficulty {
        EASY(35), MEDIUM(65), HARD(90);
        final int accuracy;
        Difficulty(int accuracy) { this.accuracy=accuracy; }
    }
    public record Rules(@NotNull Mode mode, @Min(5) @Max(120) int seconds,
                 @NotNull @Size(max=30) List<@Positive @NotNull Long> questions, Difficulty difficulty, @Positive Long sourceId,
                 @Min(1) @Max(30) Integer count, Difficulty questionDifficulty,
                 @Pattern(regexp="ar|en") String language, @Min(2) @Max(32) Integer playerLimit) {
        public Rules(Mode mode,int seconds,List<Long> questions,Difficulty difficulty,Long sourceId) {
            this(mode,seconds,questions,difficulty,sourceId,null,null,null,null);
        }
        Rules deck(List<Long> ids) {
            return new Rules(mode,seconds,ids,difficulty,sourceId,count,questionDifficulty,language,playerLimit);
        }
        Rules(Mode mode,int seconds,List<Long> questions,Difficulty difficulty) {
            this(mode,seconds,questions,difficulty,null);
        }
        Rules(Mode mode,int seconds,List<Long> questions) {
            this(mode,seconds,questions,Difficulty.MEDIUM);
        }
    }
    record Answer(@Min(0) int turn, @NotNull @Size(max=20) Set<@Min(0) @NotNull Integer> choices, Boolean marked) {
        Answer(int turn,Set<Integer> choices) { this(turn,choices,false); }
    }
    record Round(String title, List<String> options, Set<Integer> answers, String math, String image, String subject, String explanation) {}

    private final JdbcTemplate db;
    @org.springframework.beans.factory.annotation.Autowired Exams exams;
    @org.springframework.beans.factory.annotation.Autowired Adventures adventures;
    private final Map<Long,Window> invites=new HashMap<>();
    private record Window(Instant until,int attempts) {}

    private synchronized void throttle(long player) {
        Instant now=Instant.now();
        if(invites.size()>=1024) invites.values().removeIf(window->!window.until().isAfter(now));
        var window=invites.get(player);
        if(window==null || !window.until().isAfter(now)) window=new Window(now.plusSeconds(60),0);
        if(window.attempts()>=30 || invites.size()>=4096 && !invites.containsKey(player))
            throw new ResponseStatusException(TOO_MANY_REQUESTS);
        invites.put(player,new Window(window.until(),window.attempts()+1));
    }
    private final ObjectMapper mapper;
    private final RoomSocket socket;
    private final eg.gaweb.content.Selection selection;
    public Arena(JdbcTemplate db, ObjectMapper mapper, RoomSocket socket, eg.gaweb.content.Selection selection) {
        this.selection=selection;
        this.socket=socket;
        this.db=db;
        this.mapper=mapper;
    }

    static void check(boolean allowed) {
        if (!allowed) throw new ResponseStatusException(CONFLICT);
    }

    private static final Random random=new java.security.SecureRandom();

    private boolean ownedTopic(Mode mode,Long root,String owner) {
        return mode==Mode.FRIENDLY && root!=null && db.queryForObject("""
            select exists(select from gaweb.content c join gaweb.accounts a on c.owner_key=a.id::text
                where c.id=? and c.kind='BANK' and c.visibility='PRIVATE' and c.owner_key=?
                  and not a.minor and gaweb.visible(c.id,?,true))
            """,Boolean.class,root,owner,owner);
    }

    @GetMapping("/pool")
    public Map<String,Integer> pool(Principal actor,@RequestParam Mode mode,
            @RequestParam(required=false) @Positive Long sourceId,
            @RequestParam(required=false) Difficulty questionDifficulty,
            @RequestParam(required=false) @Pattern(regexp="ar|en") String language) {
        if(mode.lobby() || mode==Mode.ASYNC) eligible(Long.parseLong(actor.getName()));
        if(mode==Mode.RANKED || mode==Mode.DAILY) {
            check((mode==Mode.RANKED || sourceId==null) && questionDifficulty==null && language==null);
            if(mode==Mode.RANKED) return Map.of("available",db.queryForObject("select count(*) from gaweb.competitive_ids(?)",Integer.class,sourceId));
            return Map.of("available",db.queryForObject(
                "select count(*) from gaweb.discoverable where kind='QUESTION' and approved and visibility='PUBLIC' and published",Integer.class));
        }
        boolean privateDeck=ownedTopic(mode,sourceId,actor.getName());
        return Map.of("available",selection.available(actor.getName(),sourceId,(mode.lobby() || mode==Mode.ASYNC) && !privateDeck,privateDeck,Objects.toString(questionDifficulty,""),Objects.toString(language,"")));
    }

    @GetMapping("/counts")
    public Map<Long,Integer> counts(Principal actor,@RequestParam Mode mode,
            @RequestParam @Size(min=1,max=50) List<@Positive Long> roots) {
        check(mode!=Mode.DAILY);
        if(mode.lobby() || mode==Mode.ASYNC) eligible(Long.parseLong(actor.getName()));
        if(mode==Mode.RANKED) {
            Map<Long,Integer> totals=new LinkedHashMap<>();
            db.query("""
                select root, (select count(*) from gaweb.competitive_ids(root)) as available
                from unnest(?::bigint[]) as scopes(root)
                """, (org.springframework.jdbc.core.RowCallbackHandler) row -> {
                    totals.put(row.getLong("root"),row.getInt("available"));
                }, (Object) roots.toArray(Long[]::new));
            return totals;
        }
        return selection.counts(actor.getName(),roots,mode.lobby() || mode==Mode.ASYNC);
    }

    @ExceptionHandler(InsufficientPool.class)
    @ResponseStatus(UNPROCESSABLE_ENTITY)
    Map<String,Object> poolFailure(InsufficientPool failure) {
        return Map.of("code","INSUFFICIENT_POOL","available",failure.available,"requested",failure.requested);
    }

    static class InsufficientPool extends ResponseStatusException {
        final int available,requested;
        InsufficientPool(int available,int requested) {
            super(UNPROCESSABLE_ENTITY,"INSUFFICIENT_POOL");
            this.available=available;
            this.requested=requested;
        }
    }

    private static void enough(int available,int requested) {
        if(available<requested) throw new InsufficientPool(available,requested);
    }

    private int capacity(Map<String,Object> game,Mode mode) {
        if(mode==Mode.FRIENDLY) return 2;
        if(game.get("rules")==null) return 32;
        var settings=mapper.readValue((String)game.get("rules"),Rules.class);
        if(mode==Mode.TOURNAMENT && settings.playerLimit()==null)
            return 1 << Math.min(5,settings.questions().size()/4);
        return Objects.requireNonNullElse(settings.playerLimit(),32);
    }

    private void eligible(long player) {
        check(db.queryForObject("""
            select exists(select from gaweb.accounts where id=? and verified and not suspended
                and (not minor or (multiplayer_allowed and guardian_id is not null)))
            """,Boolean.class,player));
    }

    @PostMapping
    public UUID launch(@Valid @RequestBody Rules rules,Principal user,@RequestParam(defaultValue="false") boolean untimed) {
        check(!untimed || rules.mode()==Mode.EXAM);
        UUID code=create(rules,user);
        if(untimed) db.update("update gaweb.exams set deadline=null where game=?",code);
        return code;
    }

    public UUID create(@Valid @RequestBody Rules rules, Principal user) {
        long player=Long.parseLong(user.getName());
        db.update("delete from gaweb.games where code in (select code from gaweb.games where expires<now() and mode<>'EXAM' limit 50)");
        db.queryForObject("select id from gaweb.accounts where id=? for update", Long.class,player);
        check(db.queryForObject("select count(*) from gaweb.games where host=? and expires>now() and (mode<>'EXAM' or exists(select from gaweb.exams where game=code and submitted is null))",Integer.class,player)<20);
        Mode mode=rules.mode();
        check(rules.seconds()>=5 && rules.seconds()<=120);
        if(rules.count()!=null) check(rules.count()>=1 && rules.count()<=30);
        if(rules.playerLimit()!=null) check(rules.playerLimit()>=2 && rules.playerLimit()<=32);
        if(mode==Mode.DAILY) {
            var today=db.queryForList("""
                select code from gaweb.games where host=? and mode='DAILY' and not cancelled
                  and starts>=current_date and expires>now() order by starts limit 1
                """,UUID.class,player);
            if(!today.isEmpty()) return today.getFirst();
        }
        Long scope=mode==Mode.RANKED?rules.sourceId():null;
        if(mode==Mode.RANKED || mode==Mode.DAILY) check(rules.count()==null && rules.language()==null && rules.questionDifficulty()==null && rules.playerLimit()==null && (mode==Mode.RANKED || rules.sourceId()==null));
        if (mode==Mode.RANKED) rules=new Rules(mode,20,List.of());
        if (mode==Mode.DAILY) rules=new Rules(mode,30,List.of());
        if(mode.lobby() || mode==Mode.ASYNC) eligible(player);
        boolean configured=rules.count()!=null || rules.language()!=null || rules.questionDifficulty()!=null || rules.playerLimit()!=null;
        if(configured) {
            check(mode!=Mode.RANKED && mode!=Mode.DAILY && rules.questions().isEmpty() && rules.count()!=null);
            check(rules.difficulty()==null || mode==Mode.BOT);
            check(mode!=Mode.CARDS || rules.seconds()==20);
            if(rules.playerLimit()!=null) {
                check((mode.lobby() || mode==Mode.ASYNC) && mode!=Mode.FRIENDLY);
                check(mode!=Mode.TOURNAMENT || rules.playerLimit()<=(1<<Math.min(5,rules.count())));
            }
        }
        boolean privateDeck=ownedTopic(mode,rules.sourceId(),user.getName());
        String key=mode==Mode.ADVENTURE?adventures.key(rules):null;
        var saved=mode==Mode.ADVENTURE?adventures.find(player,key):Optional.<Adventures.Route>empty();
        if(saved.isPresent()) {
            check(rules.questions().isEmpty() || rules.sourceId()==null && !configured);
            rules=rules.deck(saved.get().ids());
        } else if (rules.sourceId()!=null || configured) {
            check(mode!=Mode.RANKED && mode!=Mode.DAILY && rules.questions().isEmpty());
            var ids=new ArrayList<>(selection.sample(user.getName(),rules.sourceId(),(mode.lobby() || mode==Mode.ASYNC) && !privateDeck,privateDeck,Objects.toString(rules.questionDifficulty(),""),Objects.toString(rules.language(),"")));
            int count=rules.count()==null?Math.min(30,ids.size()):rules.count();
            enough(ids.size(),Math.max(count,1));
            if(mode==Mode.ADVENTURE) ids.sort(Comparator.comparingLong(id->UUID.nameUUIDFromBytes((user.getName()+"/"+id).getBytes(java.nio.charset.StandardCharsets.UTF_8)).getLeastSignificantBits()));
            else Collections.shuffle(ids,random);
            rules=rules.deck(ids.subList(0,count));
        }
        if (mode==Mode.RANKED) {
            db.execute("select pg_advisory_xact_lock(38157)");
            check(!db.queryForObject("""
                select exists(select from gaweb.players join gaweb.games on game=code
                    where player=? and mode='RANKED' and expires>now() and not cancelled
                    and exists(select from gaweb.players p where p.game=code and not finished))
                """,Boolean.class,player));
            UUID waiting=pair(player,scope,rating(player));
            if(waiting!=null) return waiting;
        }
        List<Round> rounds=new ArrayList<>();
        if(saved.isPresent()) rounds.addAll(saved.get().deck());
        else if(mode==Mode.RANKED) {
            rounds.addAll(db.query("""
                select payload::text from gaweb.competitive_ids(?) ids join gaweb.competition_pool using(id) order by random() limit 10
                """,(rs,n)->mapper.readValue(rs.getString(1),Round.class),scope));
            enough(rounds.size(),10);
            Collections.shuffle(rounds,random);
        } else {
            List<Long> questions=mode==Mode.DAILY ? db.queryForList("""
                select id from gaweb.discoverable where kind='QUESTION' and visibility='PUBLIC' and published and approved
                order by md5(id::text || current_date::text) limit 10
                """,Long.class) : rules.questions();
            if(mode==Mode.DAILY) enough(questions.size(),1);
            if (mode!=Mode.DAILY && rules.sourceId()==null && questions.isEmpty()) {
                questions=db.queryForList("""
                    select id from gaweb.discoverable where kind='QUESTION' and approved
                    order by random() limit 10
                    """,Long.class);
            }
            if(mode==Mode.ADVENTURE) rules=rules.deck(questions);
            for(long id:questions) {
                var rows=db.query("""
                    select jsonb_build_object('title',title,'options',data->'options','answers',data->'answers',
                        'explanation',data->'explanation','math',data->'math','image',data->'image')::text
                    from gaweb.content where id=? and kind='QUESTION' and (published and approved and gaweb.visible(id,null,false) or ? and gaweb.visible(id,?,true))
                    """,(rs,n)->mapper.readValue(rs.getString(1),Round.class),id,privateDeck || rules.sourceId()!=null && !mode.lobby() && mode!=Mode.ASYNC,user.getName());
                if(privateDeck) check(db.queryForObject(
                    "select exists(select from gaweb.content where id=? and owner_key=?)",Boolean.class,id,user.getName()));
                check(rows.size()==1);
                rounds.add(rows.getFirst());
            }
        }
        check(!rounds.isEmpty());
        if(mode==Mode.TOURNAMENT)
            check(rounds.size()>=4 && Objects.requireNonNullElse(rules.playerLimit(),2)<=1<<Math.min(5,rounds.size()/4));
        UUID code=UUID.randomUUID();
        int accuracy=rules.difficulty()==null?65:rules.difficulty().accuracy;
        db.update("""
            insert into gaweb.games(code,host,mode,rounds,seconds,settings,difficulty)
            values(?,?,?,?::jsonb,?,?::jsonb,?)
            """,code,player,mode.name(),mapper.writeValueAsString(rounds),mode==Mode.RANKED?20:rules.seconds(),
            mapper.writeValueAsString(rules),accuracy);
        if(privateDeck) db.update("update gaweb.games set private_deck=true where code=?",code);
        if(mode==Mode.RANKED) {
            db.update("update gaweb.games set queued_at=now(),scope_id=?,entry_rating=?,expires=now()+interval '3 minutes' where code=?",scope,rating(player),code);
        } else if(mode.lobby() || mode==Mode.ASYNC) {
            assignInvite(code,()->random.nextLong(1L<<48));
        }
        enroll(code,player);
        if(mode==Mode.ADVENTURE) {
            UUID route=saved.isPresent()?saved.get().id():
                adventures.freeze(player,key,rules.questions(),rounds,route(rounds));
            adventures.authorize(route,player,rules.sourceId(),privateDeck);
            db.update("update gaweb.games set route_id=? where code=?",route,code);
            int cleared=adventures.checkpoint(player,route);
            if(cleared<rounds.size()) {
                db.update("update gaweb.players set turn=? where game=? and player=?",cleared,code,player);
            }
        }
        if(mode==Mode.DAILY) {
            db.update("update gaweb.games set expires=current_date+interval '1 day' where code=?",code);
        }
        if(mode==Mode.ASYNC) {
            db.update("update gaweb.games set expires=now()+interval '7 days' where code=?",code);
        }
        if (!mode.lobby() && !(mode==Mode.ADVENTURE && (configured || rules.sourceId()!=null))) startClock(code);
        if(mode==Mode.EXAM) exams.open(code);
        return code;
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=3000)
    public void advanceRounds() {
        exams.expire();
        var clocks=db.queryForList("""
            select g.code,p.player from gaweb.games g join gaweb.players p on p.game=g.code
            where g.mode in ('RANKED','FRIENDLY','TEAM','ROOM','ROYALE','ASYNC')
              and not g.cancelled and not p.finished and g.expires>now()
              and (g.mode<>'ROYALE' or not exists(select from gaweb.moves m
                  where m.game=g.code and m.player=p.player and m.turn=p.turn))
              and (case when g.mode='ASYNC' then p.joined+interval '3 seconds' else g.starts end)
                  + make_interval(secs=>g.seconds*(p.turn+1))<=clock_timestamp()
            order by g.starts limit 48 for update of g skip locked
            """);
        for(var clock:clocks) state((UUID)clock.get("code"),(long)clock.get("player"),null,true);

        var due=db.queryForList("""
            select code from gaweb.games where not cancelled and expires>now()
              and mode='TOURNAMENT' and starts+make_interval(secs=>seconds)<=now()
              and not knockout_draw and jsonb_array_length(bracket->-1)>1 order by starts limit 16 for update skip locked
            """,UUID.class);
        for(UUID code:due) {
            var game=lock(code);
            tournament(code,(long)game.get("host"),null,game,mapper.readValue((String)game.get("deck"),Round[].class),
                db.queryForList("select player from gaweb.players where game=? order by player",code),0,true);
        }
        db.update("""
            with due as (
                select g.code,p.player from gaweb.games g join gaweb.players p on p.game=g.code
                where g.mode='ASYNC' and not g.cancelled and not p.finished
                  and p.joined+make_interval(secs=>3+g.seconds*jsonb_array_length(g.rounds))<=now()
                order by p.joined limit 32 for update of g skip locked
            )
            update gaweb.players p set finished=true from due
            where p.game=due.code and p.player=due.player and not p.finished
            """);
    }

    private long rating(long player) {
        return db.queryForObject("select 1000+coalesce(sum(rating_delta),0) from gaweb.results where player=?",Long.class,player);
    }

    private UUID pair(long player,Long scope,long rating) {
        var candidates=db.queryForList("""
            select code from gaweb.games g join gaweb.accounts a on a.id=g.host
            where mode='RANKED' and queued_at is not null and starts is null and not cancelled
              and expires>now() and host<>? and scope_id is not distinct from ?
              and verified and not suspended and (not minor or (multiplayer_allowed and guardian_id is not null))
              and abs(entry_rating-?)<=least(500,100+100*floor(extract(epoch from now()-queued_at)/30))
              and not exists(select from gaweb.connections where blocked and
                  ((person=g.host and target=?) or (target=g.host and person=?)))
              and not exists(select from jsonb_array_elements(rounds) item where not exists(
                  select from gaweb.competitive_ids(g.scope_id) ids join gaweb.competition_pool using(id)
                  where payload->>'title'=item->>'title' and payload->'options'=item->'options' and payload->'answers'=item->'answers'))
            order by queued_at,code limit 1 for update of g
            """,UUID.class,player,scope,rating,player,player);
        if(candidates.isEmpty()) return null;
        UUID code=candidates.getFirst();
        activate(code,player);
        return code;
    }

    private void activate(UUID code,long player) {
        enroll(code,player);
        db.update("update gaweb.players set ready=true where game=?",code);
        db.update("update gaweb.games set expires=now()+interval '1 hour' where code=?",code);
        startClock(code);
        socket.changed(code);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=5000)
    public void expandQueue() {
        if(!db.queryForObject("select pg_try_advisory_xact_lock(38157)",Boolean.class)) return;
        // Limit compatible pairs, not the head of the queue. An isolated scope must not consume the batch.
        var waiting=db.queryForList("""
            with tickets as materialized (
                select code,host,scope_id,entry_rating,queued_at,
                    least(500,100+100*floor(extract(epoch from now()-queued_at)/30)) tolerance
                from gaweb.games g join gaweb.accounts a on a.id=g.host
                where mode='RANKED' and starts is null and not cancelled and expires>now()
                  and queued_at is not null and verified and not suspended
                  and (not minor or (multiplayer_allowed and guardian_id is not null))
                  and not exists(select from jsonb_array_elements(rounds) item where not exists(
                      select from gaweb.competitive_ids(g.scope_id) ids join gaweb.competition_pool using(id)
                      where payload->>'title'=item->>'title' and payload->'options'=item->'options' and payload->'answers'=item->'answers'))
            )
            select h.code,opponent.ticket,opponent.player from tickets h
            cross join lateral (
                select t.code ticket,t.host player from tickets t
                where (t.queued_at,t.code)>(h.queued_at,h.code) and h.host<>t.host
                  and t.scope_id is not distinct from h.scope_id
                  and abs(h.entry_rating-t.entry_rating)<=h.tolerance
                  and not exists(select from gaweb.connections where blocked and
                      ((person=h.host and target=t.host) or (target=h.host and person=t.host)))
                order by t.queued_at,t.code limit 1
            ) opponent
            where h.queued_at<=now()-interval '30 seconds'
            order by h.queued_at,h.code limit 24
            """);
        var used=new HashSet<UUID>();
        for(var ticket:waiting) {
            UUID host=(UUID)ticket.get("code");
            UUID guest=(UUID)ticket.get("ticket");
            if(used.contains(host) || used.contains(guest)) continue;
            var locked=db.queryForList("""
                select code from gaweb.games where code in (?,?) and starts is null
                  and not cancelled and expires>clock_timestamp() order by code for update skip locked
                """,UUID.class,host,guest);
            if(locked.size()!=2) continue;
            activate(host,(long)ticket.get("player"));
            db.update("update gaweb.games set cancelled=true,paired_code=? where code=?",host,guest);
            used.add(host);
            used.add(guest);
            socket.changed(guest);
        }
    }

    private String route(List<Round> rounds) {
        record Legacy(String title,List<String> options,Set<Integer> answers,String math,String image,String subject) {}
        var snapshot=mapper.writeValueAsString(rounds.stream().map(q->
            new Legacy(q.title(),q.options(),q.answers(),q.math(),q.image(),q.subject())).toList());
        return db.queryForObject("select 'v2:' || encode(sha256(convert_to(?, 'UTF8')), 'hex')",String.class,snapshot);
    }

    void assignInvite(UUID code,java.util.function.LongSupplier source) {
        db.execute("select pg_advisory_xact_lock(38158)");
        for(int attempt=0;attempt<8;attempt++) {
            String token=String.format(Locale.ROOT,"%012X",source.getAsLong());
            if(db.update("""
                update gaweb.games set invite=? where code=? and invite is null
                and not exists(select from gaweb.games where invite=?)
                """,token,code,token)==1) return;
        }
        check(false);
    }

    private void enroll(UUID code,long player) {
        db.update("insert into gaweb.players(game,player) values(?,?) on conflict do nothing",code,player);
    }

    private void startClock(UUID code) {
        db.update("update gaweb.games set starts=clock_timestamp()+interval '3 seconds' where code=?",code);
    }

    private Map<String,Object> lock(UUID code) {
        var result=db.queryForList("""
            select route_id,host,mode,private_deck,invite,starts,seconds,rounds::text as deck,difficulty,settings::text as rules,
                knockout_turn,knockout_start,knockout_draw,bracket::text as tree from gaweb.games
            where code=? and (expires>now() or mode='EXAM') and not cancelled for update
            """,code);
        if(result.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        return result.getFirst();
    }

    private boolean unblocked(UUID code,long player) {
        return db.queryForObject("""
            select not exists(select 1 from gaweb.connections join gaweb.players on game=?
            where blocked and ((person=player and target=?) or (target=player and person=?)))
            """,Boolean.class,code,player,player);
    }

    @PostMapping("/{code}/watch")
    public void watch(@PathVariable UUID code,Principal user) {
        long viewer=Long.parseLong(user.getName());
        var game=lock(code);
        eligible(viewer);
        check(!Boolean.TRUE.equals(game.get("private_deck")));
        check(Set.of("FRIENDLY","ROOM","TEAM","ROYALE","TOURNAMENT").contains(game.get("mode")));
        check(unblocked(code,viewer) && db.queryForObject("""
            select not exists(select from gaweb.players p join gaweb.accounts a on p.player=a.id
                where p.game=? and (p.player=? or a.minor))
            and exists(select from gaweb.accounts where id=? and not minor)
            and (select count(*) from gaweb.spectators where game=?)<50
            """,Boolean.class,code,viewer,viewer,code));
        db.update("insert into gaweb.spectators values(?,?) on conflict do nothing",code,viewer);
    }

    @PostMapping("/invite/{invite:[A-Fa-f0-9]+}/{action:join|watch}")
    public UUID byInvite(@PathVariable String invite,@PathVariable String action,Principal user) {
        throttle(Long.parseLong(user.getName()));
        check(invite.length()==12);
        eligible(Long.parseLong(user.getName()));
        var rooms=db.queryForList("""
            select code from gaweb.games where invite=? and not cancelled and expires>now()
            """,UUID.class,invite.toUpperCase(Locale.ROOT));
        check(rooms.size()==1);
        UUID code=rooms.getFirst();
        if(action.equals("watch")) watch(code,user);
        else lobby(code,"join",user);
        return code;
    }

    @PostMapping("/{code}/{action:join|ready|start|cancel|leave|unready}")
    public void lobby(@PathVariable UUID code,@PathVariable String action,Principal user) {
        long player=Long.parseLong(user.getName());
        var game=lock(code);
        Mode mode=Mode.valueOf((String)game.get("mode"));
        socket.changed(code);
        boolean host=game.get("host").equals(player);
        if(action.equals("cancel") || (host && action.equals("leave"))) {
            check(host && (action.equals("cancel") && mode!=Mode.RANKED || game.get("starts")==null));
            db.update("update gaweb.games set cancelled=true where code=?",code);
            return;
        }
        if(action.equals("leave")) {
            check(game.get("starts")==null && db.update("delete from gaweb.players where game=? and player=?",code,player)==1);
            return;
        }
        if(mode==Mode.RANKED && game.get("starts")!=null) {
            check((action.equals("ready") || action.equals("start") && host) && db.queryForObject(
                "select exists(select from gaweb.players where game=? and player=?)",Boolean.class,code,player));
            return;
        }
        check((mode.lobby() && game.get("starts")==null) || (mode==Mode.ASYNC && action.equals("join")));
        eligible(player);
        var players=db.queryForList("select player from gaweb.players where game=?",Long.class,code);
        switch(action) {
            case "join" -> {
                check(unblocked(code,player) && !db.queryForObject(
                    "select exists(select from gaweb.spectators where game=? and viewer=?)",Boolean.class,code,player));
                check(!players.contains(player) && mode!=Mode.RANKED && players.size()<capacity(game,mode));
                if(Boolean.TRUE.equals(game.get("private_deck"))) check(db.queryForObject(
                    "select not minor from gaweb.accounts where id=?",Boolean.class,player));
                enroll(code,player);
            }
            case "ready","unready" -> {
                check(players.contains(player));
                db.update("update gaweb.players set ready=? where game=? and player=?",action.equals("ready"),code,player);
            }
            case "start" -> {
                check(host && players.size()>=2 && db.queryForObject(
                    "select bool_and(ready) from gaweb.players where game=?",Boolean.class,code));
                for(long member:players) {
                    eligible(member);
                    check(unblocked(code,member));
                }
                if(mode==Mode.TEAM) {
                    Collections.shuffle(players);
                    for (int index=0;index<players.size();index++) {
                        db.update("update gaweb.players set side=? where game=? and player=?",index%2,code,players.get(index));
                    }
                }
                if(mode==Mode.TOURNAMENT) {
                    check((1 << Math.min(5,mapper.readValue((String)game.get("deck"),Round[].class).length/4))>=players.size());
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
        check(!Boolean.TRUE.equals(game.get("private_deck")) || game.get("host").equals(Long.valueOf(user.getName())));
        var rules=mapper.readValue((String)game.get("rules"),Rules.class);
        if (rules.sourceId()!=null || rules.count()!=null) rules=rules.deck(List.of());
        return create(rules,user);
    }

    record Stage(@Min(0) @Max(29) int index) {}

    @PostMapping("/{code}/stage")
    public void stage(@PathVariable UUID code,Principal user,@Valid @RequestBody Stage stage) {
        var game=lock(code);
        long player=Long.parseLong(user.getName());
        check(game.get("host").equals(player) && game.get("route_id")!=null && game.get("starts")==null);
        var state=view(code,user);
        check(stage.index()<=(int)state.get("checkpoint") && stage.index()<(int)state.get("total"));
        db.update("update gaweb.players set turn=? where game=? and player=?",stage.index(),code,player);
        startClock(code);
    }

    @PostMapping("/{code}/submit")
    public Map<String,Object> submit(@PathVariable UUID code,Principal user) {
        return exams.read(code,Long.parseLong(user.getName()),null,true);
    }

    @GetMapping("/history")
    public List<Map<String,Object>> history(Principal user) {
        return db.queryForList("""
            select code,mode,case when mode='EXAM' and not finished then 0 else score end score,finished from gaweb.players join gaweb.games on game=code
            where player=? and not cancelled order by joined desc limit 50
            """,Long.parseLong(user.getName()));
    }

    @GetMapping("/{code}")
    public Map<String,Object> view(@PathVariable UUID code,Principal user) {
        var redirects=db.queryForList("""
            select paired_code from gaweb.games where code=? and host=? and paired_code is not null
            """,UUID.class,code,Long.valueOf(user.getName()));
        if(!redirects.isEmpty()) return Map.of("pairedCode",redirects.getFirst());
        return state(code,Long.parseLong(user.getName()),null,false);
    }

    @PostMapping("/{code}")
    public Map<String,Object> answer(@PathVariable UUID code,Principal user,@Valid @RequestBody Answer answer) {
        return state(code,Long.parseLong(user.getName()),answer,false);
    }

    private List<Map<String,Object>> participants(List<Map<String,Object>> people) {
        var views=new ArrayList<Map<String,Object>>();
        for(var row:people) {
            var view=new HashMap<>(row);
            view.put("player",views.size()+1);
            view.put("alias","P"+(views.size()+1));
            views.add(view);
        }
        return views;
    }

    private Map<String,Object> state(UUID code,long player,Answer answer,boolean deadline) {
        var game=lock(code);
        Mode mode=Mode.valueOf((String)game.get("mode"));
        if(mode==Mode.EXAM && exams.exists(code)) return exams.read(code,player,answer,false);
        if(!deadline && (mode.lobby() || mode==Mode.ASYNC)) eligible(player);
        boolean spectator=!db.queryForObject("select exists(select from gaweb.players where game=? and player=?)",Boolean.class,code,player);
        if(spectator) {
            if(answer!=null || !unblocked(code,player) || !db.queryForObject("""
                select exists(select from gaweb.spectators where game=? and viewer=?)
                and not exists(select from gaweb.players join gaweb.accounts on player=id where game=? and minor)
                """,Boolean.class,code,player,code)) throw new ResponseStatusException(FORBIDDEN);
        }
        if (answer!=null && game.get("starts")!=null && !Set.of("ASYNC","TOURNAMENT","ADVENTURE","ROYALE").contains(game.get("mode"))) {
            db.update("""
                update gaweb.players p set finished=true from gaweb.games g
                where p.game=g.code and g.code=? and not p.finished and p.player<>?
                and clock_timestamp()>=g.starts+make_interval(secs=>g.seconds*
                    case when g.mode='SPEED' then 1 else jsonb_array_length(g.rounds) end)
                """,code,player);
        }
        var people=db.queryForList("""
            select player,ready,score,turn,finished,side,placement,knockout_outcome,royale_outcome,eliminated_round from gaweb.players where game=? order by player
            """,code);
        var me=spectator?null:people.stream().filter(row->row.get("player").equals(player)).findFirst()
            .orElseThrow(()->new ResponseStatusException(FORBIDDEN));
        var result=new HashMap<String,Object>();
        result.put("spectator",spectator);
        // An opponent's live score would reveal the correctness of a single submission.
        if(mode==Mode.RANKED && people.stream().anyMatch(row->!(boolean)row.get("finished"))) {
            people.stream().filter(row->!row.get("player").equals(player)).forEach(row->row.put("score",0));
        }
        if(!spectator) {
            result.put("ready",me.get("ready"));
            result.put("myScore",me.get("score"));
            result.put("hits",(int)me.get("score")/100);
            result.put("missed",(int)me.get("turn")-(int)me.get("score")/100);
        }
        for(var person:people) {
            person.put("host",person.get("player").equals(game.get("host")));
        }
        result.put("players",participants(people));
        if (mode==Mode.TEAM && game.get("starts")!=null) {
            int[] totals=new int[2];
            for(var person:people) totals[((Number)person.get("side")).intValue()]+=(int)person.get("score");
            result.put("teams",totals);
        }
        if(mode==Mode.ROYALE && game.get("starts")!=null) {
            var alive=people.stream().filter(person->!(boolean)person.get("finished")).toList();
            result.put("alive",alive.size());
            if(!spectator && me.get("royale_outcome")!=null)
                result.put("outcome",me.get("royale_outcome"));
        }
        if(!spectator && game.get("invite")!=null) result.put("invite",game.get("invite"));
        result.put("host",game.get("host").equals(player));
        result.put("mode",game.get("mode"));
        result.put("phase",game.get("starts")==null ? (mode==Mode.RANKED?"QUEUED":"LOBBY")
            : people.stream().allMatch(row->(boolean)row.get("finished"))?"FINISHED"
            : ((java.sql.Timestamp)game.get("starts")).toInstant().isAfter(Instant.now())?"COUNTDOWN":"ACTIVE");
        UUID routeId=(UUID)game.get("route_id");
        if(routeId!=null) {
            check(!spectator);
            var rules=mapper.readValue((String)game.get("rules"),Rules.class);
            adventures.authorize(routeId,player,rules.sourceId(),Boolean.TRUE.equals(game.get("private_deck")));
            result.put("routeId",routeId);
            result.put("checkpoint",adventures.checkpoint(player,routeId));
            result.put("total",rules.questions().size());
            result.put("selectStage",game.get("starts")==null);
            if(game.get("starts")==null) {
                check(answer==null);
                result.put("finished",false);
            }
        }
        if(game.get("starts")==null) return result;
        int turn=spectator?0:(int)me.get("turn");
        int seconds=(int)game.get("seconds");
        var deck=mapper.readValue((String)game.get("deck"),Round[].class);
        Instant start=((java.sql.Timestamp)game.get("starts")).toInstant();
        if(mode==Mode.ASYNC) {
            start=db.queryForObject("select joined from gaweb.players where game=? and player=?",
                java.sql.Timestamp.class,code,player).toInstant().plusSeconds(3);
        }
        Instant now=db.queryForObject("select clock_timestamp()",java.sql.Timestamp.class).toInstant();
        long elapsed=java.time.Duration.between(start,now).getSeconds();
        if(spectator) {
            int current=people.stream().filter(row->!(boolean)row.get("finished"))
                .mapToInt(row->(int)row.get("turn")).min().orElse(deck.length-1);
            result.put("turn",current);
            result.put("total",deck.length);
            result.put("countdown",Math.max(0,-elapsed));
            result.put("remaining",Math.max(0,seconds*(current+1)-elapsed));
            result.put("finished",people.stream().allMatch(row->(boolean)row.get("finished")));
            return result;
        }
        if(mode==Mode.TOURNAMENT) {
            result.putAll(tournament(code,player,answer,game,deck,people,elapsed,false));
            return result;
        }
        long remaining=(mode==Mode.SPEED || mode==Mode.ADVENTURE?seconds:(turn+1)*seconds)-elapsed;
        result.put("turn",turn);
        result.put("total",deck.length);
        result.put("countdown",Math.max(0,-elapsed));
        if(mode!=Mode.CARDS) result.put("remaining",Math.max(0,remaining));
        if(mode==Mode.EXAM && (boolean)me.get("finished")) {
            var review=db.queryForList("""
                select turn,correct from gaweb.moves where game=? and player=? order by turn
                """,code,player);
            for(var row:review) {
                var question=deck[(int)row.get("turn")];
                row.put("title",question.title());
                row.put("solutions",question.answers().stream().sorted().map(question.options()::get).toList());
            }
            result.put("review",review);
        }
        if(mode==Mode.BOT) {
            result.put("accuracy",game.get("difficulty"));
            result.put("bot",db.queryForObject(
                "select count(*)*100 from generate_series(1,?) i where abs(hashtext(? || i::text)::bigint)%100<?",
                Integer.class,turn,code.toString(),game.get("difficulty")));
        }
        int lives = 3;
        if(mode==Mode.ADVENTURE || mode==Mode.SURVIVAL) {
            int misses=db.queryForObject("select count(*) from gaweb.moves where game=? and player=? and not correct",
                Integer.class,code,player);
            if (mode == Mode.SURVIVAL) {
                lives = Math.max(0, lives - misses);
                result.put("lives", lives);
            } else {
                result.put("cleared",turn-misses);
            }
        }
        if((boolean)me.get("finished") || elapsed<0) {
            check(answer==null);
            result.put("finished",me.get("finished"));
            return result;
        }
        if(mode==Mode.ROYALE && db.queryForObject(
            "select exists(select from gaweb.moves where game=? and player=? and turn=?)",
            Boolean.class,code,player,turn)) {
            check(answer==null);
            result.put("waiting",true);
            return result;
        }
        Round round=deck[turn];
        if(answer==null && !deadline && (mode.lobby() || mode==Mode.ASYNC) && remaining<=0) {
            result.put("waiting",true);
            return result;
        }
        if(answer==null && (remaining>0 || mode==Mode.CARDS)) {
            result.put("title",round.title());
            result.put("options",round.options());
            if(round.image()!=null) result.put("image",round.image());
            if(round.math()!=null) result.put("math",round.math());
            if(mode==Mode.CARDS) result.put("back",round.answers());
            return result;
        }
        check(answer==null || answer.turn()==turn);
        boolean right=(remaining>0 || mode==Mode.CARDS) && answer!=null && round.answers().equals(answer.choices());
        if (mode == Mode.SURVIVAL && !right) {
            result.put("lives", Math.max(0, lives - 1));
        }
        boolean done=turn+1==deck.length || (mode==Mode.SPEED && remaining<=0)
            || (!right && ((mode == Mode.SURVIVAL && lives <= 1) || mode==Mode.ADVENTURE || mode==Mode.ROYALE));
        db.update("insert into gaweb.moves values(?,?,?,?)",code,player,turn,right);
        if(mode==Mode.ROYALE) {
            var survivors=db.queryForList("select player from gaweb.players where game=? and not finished",Long.class,code);
            var responses=db.queryForMap("""
                select count(*) as submitted,count(*) filter(where correct) as hits
                from gaweb.moves where game=? and turn=?
                """,code,turn);
            if((long)responses.get("submitted")==survivors.size()) {
                long hits=(long)responses.get("hits");
                boolean last=hits<=1 || turn+1==deck.length;
                db.update("""
                    update gaweb.players p set turn=p.turn+1, score=p.score+case when m.correct then 100 else 0 end,
                        finished=? or not m.correct,
                        placement=case when not m.correct then ?+1 when ? then 1 end,
                        eliminated_round=case when not m.correct then m.turn+1 end,
                        royale_outcome=case when ?=0 then 'DRAWN' when not m.correct then 'ELIMINATED'
                            when ?=1 then 'WON' when ? then 'DRAWN' end
                    from gaweb.moves m where p.game=m.game and m.player=p.player and m.game=? and m.turn=?
                    """,last,hits,last,hits,hits,last,code,turn);
                done=last || !right;
            } else {
                done=false;
                result.put("waiting",true);
            }
        } else {
            db.update("update gaweb.players set turn=turn+1,score=score+?,finished=? where game=? and player=?",
                right?100:0,done,code,player);
        }
        if(mode==Mode.ADVENTURE) {
            int cleared=right?turn+1:turn;
            db.update("""
                insert into gaweb.adventures(player,route,cleared) values(?,?,?)
                on conflict(player,route) do update set cleared=greatest(gaweb.adventures.cleared,excluded.cleared),
                    updated=now()
                """,player,routeId==null?route(Arrays.asList(deck)):routeId.toString(),cleared);
            if(!done) startClock(code);
        }
        socket.changed(code);
        if(mode!=Mode.EXAM && mode!=Mode.RANKED) result.put("correct",right);
        result.put("finished",done);
        return result;
    }

    private Map<String,Object> tournament(UUID code,long player,Answer answer,Map<String,Object> game,
            Round[] deck,List<Map<String,Object>> people,long elapsed,boolean deadline) {
        var bracket=mapper.readValue((String)game.get("tree"),long[][].class);
        int stage=bracket.length-1;
        long[] entrants=bracket[stage];
        var result=new HashMap<String,Object>();
        result.put("mode","TOURNAMENT");
        result.put("host",game.get("host").equals(player));
        result.put("players",participants(people));
        var slots=new HashMap<Long,Long>();
        for(var row:people) slots.put((Long)row.get("player"),(long)slots.size()+1);
        result.put("bracket",Arrays.stream(bracket)
            .map(stageIds->Arrays.stream(stageIds).map(slots::get).toArray()).toArray(long[][]::new));
        int cursor=(int)game.get("knockout_turn");
        int first=(int)game.get("knockout_start");
        result.put("turn",cursor);
        result.put("total",deck.length);
        if(Boolean.TRUE.equals(game.get("knockout_draw"))) {
            check(answer==null);
            result.put("finished",true);
            result.put("draw",true);
            return result;
        }

        result.put("finished",entrants.length==1);
        if(entrants.length==1) {
            check(answer==null);
            result.put("champion",slots.get(entrants[0]));
            return result;
        }
        long remaining=(int)game.get("seconds")-elapsed;
        result.put("countdown",Math.max(0,-elapsed));
        result.put("remaining",Math.max(0,remaining));
        var winners=new ArrayList<Long>();
        var activeIds=new HashSet<Long>();
        var settled=new HashMap<Integer,Long>();
        db.query("select pairing,winner from gaweb.knockout_pairs where game=? and stage=?",
            (org.springframework.jdbc.core.RowCallbackHandler) row -> {
                settled.put(row.getInt(1),row.getLong(2));
            },code,stage);
        for(int i=0;i+1<entrants.length;i+=2) {
            if(!settled.containsKey(i/2)) {
                activeIds.add(entrants[i]);
                activeIds.add(entrants[i+1]);
            }
        }
        boolean active=activeIds.contains(player);
        var round=deck[cursor];
        if(answer!=null) {
            check(active && elapsed>=0 && remaining>0 && cursor==answer.turn());
            boolean correct=round.answers().equals(answer.choices());
            check(db.update("insert into gaweb.moves values(?,?,?,?) on conflict do nothing",
                code,player,cursor,correct)==1);
            db.update("update gaweb.players set score=score+?,turn=turn+1 where game=? and player=?",
                correct?100:0,code,player);
            result.put("correct",correct);
            socket.changed(code);
        }
        var moves=db.queryForList("select player from gaweb.moves where game=? and turn=?",Long.class,code,cursor);
        if(deadline || (answer!=null && moves.containsAll(activeIds))) {
            var scores=new HashMap<Long,Integer>();
            db.query("""
                select player,count(*) from gaweb.moves where game=? and turn between ? and ?
                and correct group by player
                """,(org.springframework.jdbc.core.RowCallbackHandler) row -> {
                    scores.put(row.getLong(1),row.getInt(2));
                },code,first,cursor);
            int question=cursor-first+1;
            boolean pending=question<3;
            int place=(entrants.length+1)/2+1;
            for(int i=0;i<entrants.length;i+=2) {
                if(settled.containsKey(i/2)) {
                    long winner=settled.get(i/2);
                    if(winner!=0) winners.add(winner);
                    continue;
                }
                long left=entrants[i];
                Long right=i+1<entrants.length?entrants[i+1]:null;
                Long winner=left;
                if(right!=null) {
                    int comparison=Integer.compare(scores.getOrDefault(left,0),scores.getOrDefault(right,0));
                    if(question<3 || comparison==0 && question<4) {
                        pending=true;
                        continue;
                    }
                    if(comparison==0) winner=null;
                    else if(comparison<0) winner=right;
                    db.update("""
                        update gaweb.players set finished=true,placement=?,knockout_outcome=?
                        where game=? and player in (?,?) and player<>?
                        """,winner==null && entrants.length==2?1:place,winner==null?"DRAWN":"ELIMINATED",
                        code,left,right,winner==null?0L:winner);
                }
                db.update("insert into gaweb.knockout_pairs values(?,?,?,?,?,?,?)",
                    code,stage,i/2,left,right,winner,right==null?"BYE":winner==null?"DRAWN":"WON");
                if(winner!=null) winners.add(winner);
            }
            if(pending) {
                db.update("update gaweb.games set knockout_turn=knockout_turn+1 where code=?",code);
                startClock(code);
            } else if(winners.isEmpty()) {
                db.update("update gaweb.games set knockout_draw=true where code=?",code);
            } else {
                if(winners.size()%2==1 && winners.size()>1 && entrants.length%2==1 &&
                    winners.getLast()==entrants[entrants.length-1]) Collections.rotate(winners,1);
                db.update("""
                    update gaweb.games set bracket=bracket || ?::jsonb,
                    knockout_start=knockout_turn+1, knockout_turn=knockout_turn+1 where code=?
                    """,mapper.writeValueAsString(List.of(winners)),code);
                if(winners.size()>1) startClock(code);
                else db.update("update gaweb.players set finished=true,placement=1,knockout_outcome='WON' where game=? and player=?",
                    code,winners.getFirst());
            }
            socket.changed(code);
        } else if(active && elapsed>=0 && !moves.contains(player)) {
            result.put("title",round.title());
            result.put("options",round.options());
        } else if(elapsed>=0) {
            result.put("waiting",true);
        }
        return result;
    }

}
