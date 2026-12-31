package eg.gaweb.game;

import java.security.Principal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ArenaTest {
    @Autowired Arena arena;
    @Autowired JdbcTemplate db;

    Principal player() {
        var id=db.queryForObject("""
            insert into gaweb.accounts(email,name,password_hash,minor,verified)
            values(?,'Player','disabled',false,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.invalid");
        return id::toString;
    }

    @Test
    void roomCodeResolvesOnlyThroughNormalAdmission() {
        var host=player();
        var visitor=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.ROOM,30,List.of(4L)),host);
        var invite=(String)arena.view(code,host).get("invite");
        assertEquals(12,invite.length());
        assertEquals(code,arena.byInvite(invite.toLowerCase(Locale.ROOT),"join",visitor));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.players where game=?",Integer.class,code));
        arena.lobby(code,"cancel",host);
        assertThrows(ResponseStatusException.class,()->arena.byInvite(invite,"join",player()));
    }

    @Test
    void examReleasesReviewOnlyAfterCompletion() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.EXAM,60,List.of(4L,5L)),user);
        beginRound(code);
        assertFalse(arena.view(code,user).containsKey("review"));
        assertFalse(arena.answer(code,user,new Arena.Answer(0,Set.of(1))).containsKey("correct"));
        assertFalse(arena.view(code,user).containsKey("review"));
        arena.answer(code,user,new Arena.Answer(1,Set.of(1)));
        var summary=arena.view(code,user);
        assertEquals(2,((List<?>)summary.get("review")).size());
        assertEquals(100,summary.get("myScore"));
    }

    @Test
    void dailyReusesOneServerTimedAttempt() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.DAILY,5,List.of()),user);
        assertEquals(code,arena.create(new Arena.Rules(Arena.Mode.DAILY,95,List.of()),user));
        assertEquals(30,db.queryForObject("select seconds from gaweb.games where code=?",Integer.class,code));
    }

    @Test
    void cardsStayOpenAndRevealTheBackUntilAssessment() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.CARDS,5,List.of(4L)),user);
        db.update("update gaweb.games set starts=clock_timestamp()-interval '1 hour' where code=?",code);
        assertEquals(Set.of(1),arena.view(code,user).get("back"));
        assertEquals(true,arena.answer(code,user,new Arena.Answer(0,Set.of(1))).get("correct"));
    }

    @Test
    void teamsPersistAcrossReconnectAndStayBalanced() {
        var host=player();
        var players=List.of(host,player(),player(),player());
        var code=arena.create(new Arena.Rules(Arena.Mode.TEAM,30,List.of(4L)),host);
        for(var member:players) {
            if(member!=host) arena.lobby(code,"join",member);
            arena.lobby(code,"ready",member);
        }
        arena.lobby(code,"start",host);
        beginRound(code);
        assertEquals(2,db.queryForObject("select count(*) from gaweb.players where game=? and side=1",Integer.class,code));
        assertEquals(arena.view(code,host).get("players"),arena.view(code,players.getLast()).get("players"));
        arena.answer(code,host,new Arena.Answer(0,Set.of(1)));
        assertEquals(100,Arrays.stream((int[])arena.view(code,host).get("teams")).sum());
    }

    @Test
    void rankedPairUsesPrivateSnapshot() {
        var first=player();
        var second=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,30,List.of(4L));
        var code=arena.create(rules,first);
        assertEquals(code,arena.create(rules,second));
        arena.lobby(code,"ready",first);
        arena.lobby(code,"ready",second);
        arena.lobby(code,"start",first);
        db.update("update gaweb.games set starts=now()-interval '4 seconds' where code=?",code);
        var view=arena.view(code,first);
        assertTrue(view.containsKey("options"));
        assertFalse(view.containsKey("answers"));
        assertThrows(ResponseStatusException.class,()->arena.view(code,player()));
    }

    @Test
    void spectatorCanResumeButCannotPlayOrReadQuestion() {
        var host=player();
        var guest=player();
        var spectator=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.FRIENDLY,20,List.of(4L)),host);
        arena.lobby(code,"join",guest);
        arena.watch(code,spectator);
        arena.lobby(code,"ready",host);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"start",host);
        beginRound(code);
        var summary=arena.view(code,spectator);
        assertEquals(true,summary.get("spectator"));
        assertFalse(summary.containsKey("title"));
        assertFalse(summary.containsKey("options"));
        assertEquals(arena.view(code,guest).get("title"),arena.view(code,guest).get("title"));
        arena.answer(code,host,new Arena.Answer(0,Set.of(1)));
        arena.answer(code,guest,new Arena.Answer(0,Set.of(0)));
        assertEquals(true,arena.view(code,spectator).get("finished"));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.players where game=?",Integer.class,code));
        assertThrows(ResponseStatusException.class,()->arena.answer(code,spectator,new Arena.Answer(0,Set.of(1))));
    }

    @Test
    void rankedPoolIsUnavailableInPractice() {
        var user=player();
        Long question=db.queryForObject("""
            insert into gaweb.competition_pool(payload,subject)
            values('{"title":"Hidden prompt","options":["red","blue"],"answers":[0],"subject":"ART"}','ART') returning id
            """,Long.class);
        assertEquals(0,db.queryForObject("""
            select count(*) from gaweb.content where title='Hidden prompt'
            """,Integer.class));
        var daily=arena.create(new Arena.Rules(Arena.Mode.DAILY,10,List.of(question)),user);
        assertFalse(db.queryForObject("select rounds::text from gaweb.games where code=?",String.class,daily).contains("Hidden prompt"));
        var ranked=arena.create(new Arena.Rules(Arena.Mode.RANKED,10,List.of()),user);
        assertTrue(db.queryForObject("select rounds::text from gaweb.games where code=?",String.class,ranked).contains("Hidden prompt"));
        assertThrows(ResponseStatusException.class,()->arena.watch(ranked,player()));
    }

    @Test
    void abandonedRankedDuelSettlesOnceAndRemovesExpiredRoom() {
        var host=player();
        var guest=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        var code=arena.create(rules,host);
        assertEquals(code,arena.create(rules,guest));
        arena.lobby(code,"ready",host);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"start",host);
        beginRound(code);
        var reply=arena.answer(code,host,new Arena.Answer(0,Set.of(0)));
        assertFalse(reply.containsKey("correct"));
        db.update("update gaweb.games set starts=now()-interval '5 minutes' where code=?",code);
        sockets.cleanup();
        sockets.cleanup();
        assertEquals(2,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
        assertEquals(0,db.queryForObject("select sum(rating_delta) from gaweb.results where game=?",Integer.class,code));
        assertEquals(true,arena.view(code,guest).get("finished"));
        db.update("update gaweb.games set expires=now()-interval '1 minute' where code=?",code);
        sockets.cleanup();
        assertEquals(0,db.queryForObject("select count(*) from gaweb.players where game=?",Integer.class,code));
    }

    @Autowired RoomSocket sockets;
    @Autowired Rewards rewards;

    private void beginRound(UUID code) {
        db.update("update gaweb.games set starts=clock_timestamp()-interval '1 second' where code=?",code);
    }

    @Test
    void bracketOnlyAdvancesWinnersAndSupportsBye() {
        var host=player();
        var entrants=List.of(host,player(),player());
        var code=arena.create(new Arena.Rules(Arena.Mode.TOURNAMENT,30,List.of(4L,4L)),host);
        for(var user:entrants) {
            if(user!=host) arena.lobby(code,"join",user);
            arena.lobby(code,"ready",user);
        }
        arena.lobby(code,"start",host);
        beginRound(code);
        var bracket=(long[][])arena.view(code,host).get("bracket");
        var byId=new HashMap<Long,Principal>();
        for(var user:entrants) byId.put(Long.valueOf(user.getName()),user);
        var first=byId.get(bracket[0][0]);
        var second=byId.get(bracket[0][1]);
        var bye=byId.get(bracket[0][2]);
        arena.answer(code,first,new Arena.Answer(0,Set.of(0)));
        arena.answer(code,second,new Arena.Answer(0,Set.of(1)));
        arena.answer(code,bye,new Arena.Answer(0,Set.of(0)));
        beginRound(code);
        assertFalse(arena.view(code,first).containsKey("options"));
        assertThrows(ResponseStatusException.class,()->arena.answer(code,first,new Arena.Answer(1,Set.of(1))));
        arena.answer(code,second,new Arena.Answer(1,Set.of(1)));
        arena.answer(code,bye,new Arena.Answer(1,Set.of(0)));
        assertEquals(Long.valueOf(second.getName()),arena.view(code,host).get("champion"));
        assertEquals(3,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
    }

    @Test
    void adventureRestartsAtLastCheckpoint() {
        var user=player();
        var game=arena.create(new Arena.Rules(Arena.Mode.ADVENTURE,30,List.of(4L,5L)),user);
        beginRound(game);
        arena.answer(game,user,new Arena.Answer(0,Set.of(1)));
        beginRound(game);
        arena.answer(game,user,new Arena.Answer(1,Set.of()));
        var retry=arena.rematch(game,user);
        assertNotEquals(game,retry);
        assertEquals(1,arena.view(retry,user).get("turn"));
        assertThrows(ResponseStatusException.class,()->arena.rematch(game,player()));
    }

    @Test
    void botDifficultySurvivesRematch() {
        var user=player();
        var game=arena.create(new Arena.Rules(Arena.Mode.BOT,30,List.of(4L),Arena.Difficulty.HARD),user);
        assertEquals(90,arena.view(game,user).get("accuracy"));
        beginRound(game);
        arena.answer(game,user,new Arena.Answer(0,Set.of(1)));
        var next=arena.rematch(game,user);
        assertEquals(90,arena.view(next,user).get("accuracy"));
        assertEquals(0,arena.view(next,user).get("turn"));
    }

    @Test
    void survivalCountsTimeoutOnceAndRejectsReplays() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.SURVIVAL,10,List.of(4L,4L,4L,4L)),user);
        beginRound(code);
        assertEquals(3,arena.view(code,user).get("lives"));
        var miss=new Arena.Answer(0,Set.of(0));
        assertEquals(2,arena.answer(code,user,miss).get("lives"));
        assertThrows(ResponseStatusException.class,()->arena.answer(code,user,miss));
        db.update("update gaweb.games set starts=clock_timestamp()-interval '21 seconds' where code=?",code);
        assertEquals(1,arena.view(code,user).get("lives"));
        assertEquals(1,arena.view(code,user).get("lives"));
        var end=arena.answer(code,user,new Arena.Answer(2,Set.of(0)));
        assertEquals(true,end.get("finished"));
        assertEquals(0,end.get("lives"));
        assertEquals(3,db.queryForObject("select count(*) from gaweb.moves where game=?",Integer.class,code));
    }

    @Test
    void survivalFinishesShortDeckWithLivesLeft() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.SURVIVAL,10,List.of(4L)),user);
        beginRound(code);
        var end=arena.answer(code,user,new Arena.Answer(0,Set.of(1)));
        assertEquals(true,end.get("finished"));
        assertEquals(3,end.get("lives"));
    }

    @Test
    void rejectsReplay() {
        var first=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.CLASSIC,30,List.of(4L)),first);
        db.update("update gaweb.games set starts=now()-interval '4 seconds' where code=?",code);
        var move=new Arena.Answer(0,Set.of(1));
        assertEquals(true,arena.answer(code,first,move).get("correct"));
        assertEquals(100,((Number)rewards.mine(first).get("xp")).intValue());
        assertEquals(1000,((Number)rewards.mine(first).get("rating")).intValue());
        assertThrows(ResponseStatusException.class,()->arena.answer(code,first,move));
    }
    @Test
    @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentMovesAwardOnce() throws Exception {
        var user=player();
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var code=arena.create(new Arena.Rules(Arena.Mode.CLASSIC,30,List.of(4L)),user);
            db.update("update gaweb.games set starts=now()-interval '4 seconds' where code=?",code);
            var gate=new java.util.concurrent.CyclicBarrier(4);
            java.util.concurrent.Callable<Boolean> submit=()->{
                gate.await(10,java.util.concurrent.TimeUnit.SECONDS);
                try {
                    arena.answer(code,user,new Arena.Answer(0,Set.of(1)));
                    return true;
                } catch(ResponseStatusException rejected) {
                    assertEquals(409,rejected.getStatusCode().value());
                    return false;
                }
            };
            int accepted=0;
            for(var outcome:pool.invokeAll(Collections.nCopies(4,submit))) {
                if(outcome.get()) accepted++;
            }
            assertEquals(1,accepted);
            assertEquals(100,((Number)rewards.mine(user).get("xp")).intValue());
        } finally {
            db.update("delete from gaweb.accounts where id=?",Long.parseLong(user.getName()));
        }
    }}


