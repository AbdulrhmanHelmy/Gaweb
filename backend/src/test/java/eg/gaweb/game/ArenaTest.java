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


