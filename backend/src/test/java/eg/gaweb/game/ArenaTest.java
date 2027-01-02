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

    void seedCompetition(int size) {
        db.update("""
            insert into gaweb.competition_pool(payload,subject)
            select jsonb_build_object('title',gen_random_uuid()::text,'options',jsonb_build_array('A','B'),
              'answers',jsonb_build_array(0),'subject','ART'),'ART' from generate_series(1,?)
            """,size);
    }

    @Test
    void exactPoolAndPrivateRankedBoundary() {
        var actor=player();
        assertThrows(ResponseStatusException.class,()->arena.create(new Arena.Rules(Arena.Mode.RANKED,20,List.of()),actor));
        var rules=new Arena.Rules(Arena.Mode.CLASSIC,20,List.of(),null,null,30,Arena.Difficulty.HARD,"en",null);
        assertEquals(422,assertThrows(ResponseStatusException.class,()->arena.create(rules,actor)).getStatusCode().value());
        assertThrows(ResponseStatusException.class,()->arena.create(new Arena.Rules(Arena.Mode.CLASSIC,20,List.of(),null,null,1,null,null,4),actor));
    }

    @Test
    void privateQuestionsAreFilteredBeforeFreezingAndNeverSharedByRoom() {
        var owner=player();
        db.update("""
            update gaweb.content set owner_key=?,visibility='PRIVATE',published=false,approved=false,
              data=data||'{"difficulty":"HARD"}'::jsonb where id in (3,4,5)
            """,owner.getName());
        assertEquals(arena.pool(owner,Arena.Mode.CLASSIC,3L,null,null).get("available"),
            arena.counts(owner,Arena.Mode.CLASSIC,List.of(3L)).get(3L));
        assertEquals(1,arena.pool(owner,Arena.Mode.CLASSIC,3L,Arena.Difficulty.HARD,"ar").get("available"));
        assertEquals(0,arena.pool(owner,Arena.Mode.CLASSIC,3L,Arena.Difficulty.EASY,"ar").get("available"));
        assertEquals(0,arena.pool(player(),Arena.Mode.CLASSIC,3L,null,null).get("available"));
        assertEquals(0,arena.pool(owner,Arena.Mode.ROOM,3L,null,null).get("available"));
        var code=arena.create(new Arena.Rules(Arena.Mode.CLASSIC,15,List.of(),null,3L,1,Arena.Difficulty.HARD,"ar",null),owner);
        db.update("update gaweb.content set title='Changed after creation' where id=4");
        assertFalse(db.queryForObject("select rounds::text from gaweb.games where code=?",String.class,code).contains("Changed after creation"));
    }

    @Test
    void allCatalogModesStartWithTheirOwnContract() {
        seedCompetition(10);
        for(var mode:Arena.Mode.values()) {
            var user=player();
            boolean fixed=mode==Arena.Mode.RANKED || mode==Arena.Mode.DAILY;
            Integer limit=switch(mode) {
                case TOURNAMENT,ROOM,TEAM,ROYALE,ASYNC -> 2;
                default -> null;
            };
            var rules=new Arena.Rules(mode,20,List.of(),mode==Arena.Mode.BOT?Arena.Difficulty.EASY:null,
                null,fixed?null:mode==Arena.Mode.TOURNAMENT?4:1,null,null,limit);
            if(mode==Arena.Mode.TOURNAMENT) rules=new Arena.Rules(mode,20,Collections.nCopies(4,4L));
            var id=arena.create(rules,user);
            assertEquals(mode.name(),db.queryForObject("select mode from gaweb.games where code=?",String.class,id));
            if(!fixed) assertEquals(mode==Arena.Mode.TOURNAMENT?4:1,db.queryForObject("select jsonb_array_length(rounds) from gaweb.games where code=?",Integer.class,id));
        }
    }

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
        var summary=arena.submit(code,user);
        assertEquals(2,((List<?>)summary.get("review")).size());
        assertEquals(100,summary.get("myScore"));
    }

    @Test
    void draftsArePrivateEditableAndFinalizedOnce() {
        var user=player();
        var other=player();
        var code=arena.launch(new Arena.Rules(Arena.Mode.EXAM,60,List.of(4L,5L)),user,true);
        arena.answer(code,user,new Arena.Answer(1,Set.of(0),true));
        arena.answer(code,user,new Arena.Answer(1,Set.of(1),false));
        arena.answer(code,user,new Arena.Answer(0,Set.of(1)));
        arena.answer(code,user,new Arena.Answer(0,Set.of(),true));
        var saved=arena.view(code,user);
        assertEquals(1,saved.get("answered"));
        assertFalse(saved.containsKey("remaining"));
        assertFalse(saved.toString().contains("solutions"));
        assertTrue(saved.toString().contains("marked=true"));
        assertThrows(ResponseStatusException.class,()->arena.view(code,other));
        assertThrows(ResponseStatusException.class,()->arena.submit(code,other));
        assertEquals(1,arena.submit(code,user).get("unanswered"));
        assertEquals(1,arena.submit(code,user).get("unanswered"));
        assertThrows(ResponseStatusException.class,()->arena.answer(code,user,new Arena.Answer(0,Set.of(1))));
        assertEquals(1,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
    }

    @Test
    void deadlineWorkerSubmitsWithoutViewing() {
        var user=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.EXAM,60,List.of(4L)),user);
        arena.answer(code,user,new Arena.Answer(0,Set.of(1)));
        db.update("update gaweb.exams set deadline=now()-interval '1 second' where game=?",code);
        arena.advanceRounds();
        assertEquals(100,db.queryForObject("select score from gaweb.results where game=?",Integer.class,code));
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
    void deadlineWorkerAdvancesBothTurnsWithoutViews() {
        var host=player();
        var guest=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.FRIENDLY,20,List.of(4L,4L)),host);
        arena.lobby(code,"join",guest);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"ready",host);
        arena.lobby(code,"start",host);
        db.update("update gaweb.games set starts=clock_timestamp()-interval '22 seconds' where code=?",code);
        arena.advanceRounds();
        arena.advanceRounds();
        assertEquals(2,db.queryForObject("select count(*) from gaweb.moves where game=?",Integer.class,code));
        assertEquals(1,arena.view(code,guest).get("turn"));
    }

    @Test
    void privateFriendlySnapshotRequiresAdultMembership() {
        var owner=player();
        var guest=player();
        var outsider=player();
        db.update("""
            update gaweb.content set owner_key=?,visibility='PRIVATE',published=false,approved=false
            where id in (3,4,5)
            """,owner.getName());
        assertEquals(2,arena.pool(owner,Arena.Mode.FRIENDLY,3L,null,null).get("available"));
        var rules=new Arena.Rules(Arena.Mode.FRIENDLY,20,List.of(),null,3L,1,null,null,null);
        var code=arena.create(rules,owner);
        var invite=(String)arena.view(code,owner).get("invite");
        arena.byInvite(invite,"join",guest);
        arena.lobby(code,"ready",owner);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"start",owner);
        beginRound(code);
        var question=arena.view(code,guest);
        assertTrue(question.containsKey("options"));
        assertFalse(question.containsKey("answers"));
        assertEquals(0,arena.pool(guest,Arena.Mode.CLASSIC,3L,null,null).get("available"));
        assertThrows(ResponseStatusException.class,()->arena.view(code,outsider));
    }

    @Test
    void privateCurriculumCannotSupplyRankedGames() {
        var outsider=player();
        seedCompetition(10);
        db.update("update gaweb.competition_pool set scope_id=1");
        assertEquals(10,arena.pool(outsider,Arena.Mode.RANKED,1L,null,null).get("available"));
        assertEquals(1,db.update("update gaweb.content set visibility='PRIVATE',owner_key=? where id=1",player().getName()));
        assertEquals(0,arena.pool(outsider,Arena.Mode.RANKED,1L,null,null).get("available"));
        assertEquals(0,arena.counts(outsider,Arena.Mode.RANKED,List.of(1L)).get(1L));
        assertThrows(ResponseStatusException.class,()->arena.create(new Arena.Rules(Arena.Mode.RANKED,20,List.of(),null,1L),outsider));
    }

    @Test
    void curriculumAndGeneralQueuesAreIndependent() {
        seedCompetition(10);
        db.update("update gaweb.competition_pool set scope_id=1");
        seedCompetition(10);
        var user=player();
        var general=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        var school=new Arena.Rules(Arena.Mode.RANKED,20,List.of(),null,1L);
        assertEquals(10,arena.pool(user,Arena.Mode.RANKED,null,null,null).get("available"));
        assertEquals(10,arena.counts(user,Arena.Mode.RANKED,List.of(1L,Long.MAX_VALUE)).get(1L));
        assertEquals(0,arena.pool(user,Arena.Mode.RANKED,Long.MAX_VALUE,null,null).get("available"));
        var code=arena.create(school,user);
        assertNotEquals(code,arena.create(general,player()));
        assertEquals(code,arena.create(school,player()));
    }

    @Test
    void expiryAndSuspensionPreventMatching() {
        seedCompetition(10);
        var first=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        var stale=arena.create(rules,first);
        db.update("update gaweb.games set expires=now()-interval '1 second' where code=?",stale);
        var host=player();
        var ticket=arena.create(rules,host);
        assertNotEquals(stale,ticket);
        db.update("update gaweb.accounts set suspended=true where id=?",Long.parseLong(host.getName()));
        assertNotEquals(ticket,arena.create(rules,player()));
    }

    @Test
    void blocksApplyInBothDirections() {
        seedCompetition(10);
        var one=player();
        var two=player();
        db.update("insert into gaweb.connections(person,target,blocked) values(?,?,true)",
            Long.parseLong(one.getName()),Long.parseLong(two.getName()));
        var rules=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        assertNotEquals(arena.create(rules,two),arena.create(rules,one));
    }

    @Test
    void royaleDoesNotEliminateTheSecondReturningPlayerOnSubmission() {
        var host=player();
        var guest=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.ROYALE,60,List.of(4L)),host);
        arena.lobby(code,"join",guest);
        arena.lobby(code,"ready",host);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"start",host);
        beginRound(code);
        arena.answer(code,host,new Arena.Answer(0,Set.of(1)));
        assertTrue(arena.view(code,guest).containsKey("options"));
        arena.answer(code,guest,new Arena.Answer(0,Set.of(0)));
        assertEquals("WON",arena.view(code,host).get("outcome"));
        assertEquals("ELIMINATED",arena.view(code,guest).get("outcome"));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.moves where game=?",Integer.class,code));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
    }

    @Test
    void invitationRetriesSevenCollisionsAndRejectsTheEighth() {
        var host=player();
        var rules=new Arena.Rules(Arena.Mode.FRIENDLY,20,List.of(4L));
        var reserved=arena.create(rules,host);
        var next=arena.create(rules,host);
        var token=(String)arena.view(reserved,host).get("invite");
        long taken=Long.parseLong(token,16);
        long free=taken^1L;
        db.update("update gaweb.games set invite=null where code=?",next);
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        arena.assignInvite(next,()->calls.incrementAndGet()<8?taken:free);
        assertEquals(8,calls.get());
        assertEquals(String.format(Locale.ROOT,"%012X",free),arena.view(next,host).get("invite"));
        assertEquals(reserved,arena.byInvite(token,"join",player()));
        var failed=arena.create(rules,host);
        db.update("update gaweb.games set invite=null where code=?",failed);
        calls.set(0);
        assertThrows(ResponseStatusException.class,()->arena.assignInvite(failed,()->{
            calls.incrementAndGet();
            return taken;
        }));
        assertEquals(8,calls.get());
        assertNull(db.queryForObject("select invite from gaweb.games where code=?",String.class,failed));
    }

    private UUID enqueueAt(int rating,int age) {
        var code=arena.create(new Arena.Rules(Arena.Mode.RANKED,20,List.of()),player());
        db.update("update gaweb.games set entry_rating=?,queued_at=now()-make_interval(secs=>?) where code=?",
            rating,age,code);
        return code;
    }

    @Test
    void sustainedWideningSkipsAnUnmatchableHeadAndPreservesOrder() {
        seedCompetition(10);
        // PostgreSQL transaction time keeps all 76 tickets inside the same deterministic eligibility window.
        for(int i=0;i<26;i++) enqueueAt(14000+600*i,160-i);
        for(int wave=0;wave<5;wave++) {
            var hosts=new ArrayList<UUID>();
            var guests=new ArrayList<UUID>();
            for(int i=0;i<5;i++) hosts.add(enqueueAt(1500+800*i,59-i));
            for(int i=0;i<5;i++) guests.add(enqueueAt(1700+800*i,40-i));
            arena.expandQueue();
            for(int i=0;i<5;i++) {
                assertEquals(hosts.get(i),db.queryForObject(
                    "select paired_code from gaweb.games where code=?",UUID.class,guests.get(i)));
                assertEquals(2,db.queryForObject(
                    "select count(*) from gaweb.players where game=? and ready",Integer.class,hosts.get(i)));
            }
        }
        assertEquals(26,db.queryForObject("""
            select count(*) from gaweb.games where mode='RANKED' and starts is null and not cancelled
            """,Integer.class));
        assertEquals(50,db.queryForObject("""
            select count(distinct player) from gaweb.players join gaweb.games on game=code
            where mode='RANKED' and starts is not null
            """,Integer.class));
    }

    @Test
    void wideningMatchesExistingTicketsAndRecoversGuest() {
        seedCompetition(10);
        var first=player();
        var second=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        var code=arena.create(rules,first);
        db.update("update gaweb.games set entry_rating=1200 where code=?",code);
        var ticket=arena.create(rules,second);
        assertNotEquals(code,ticket);
        db.update("update gaweb.games set queued_at=now()-interval '31 seconds' where code in (?,?)",code,ticket);
        arena.expandQueue();
        assertEquals(2,db.queryForObject("select count(*) from gaweb.players where game in (?,?) and ready",Integer.class,code,ticket));
        assertTrue(arena.view(code,first).containsKey("pairedCode") || arena.view(ticket,second).containsKey("pairedCode"));
    }

    @Test
    void cancelledRankedTicketCannotBeReused() {
        seedCompetition(10);
        var user=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,20,List.of());
        var code=arena.create(rules,user);
        arena.lobby(code,"cancel",user);
        assertNotEquals(code,arena.create(rules,player()));
    }

    @Test
    void inviteMembershipAndLeave() {
        var host=player();
        var guest=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.FRIENDLY,20,List.of(4L)),host);
        String token=(String)arena.view(code,host).get("invite");
        assertTrue(token.matches("[A-F0-9]{12}"));
        assertEquals(code,arena.byInvite(token,"join",guest));
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"unready",guest);
        assertEquals(false,arena.view(code,guest).get("ready"));
        arena.lobby(code,"leave",guest);
        assertThrows(ResponseStatusException.class,()->arena.view(code,guest));
        arena.lobby(code,"leave",host);
        assertThrows(ResponseStatusException.class,()->arena.view(code,host));
    }

    @Test
    void rankedPairUsesPrivateSnapshot() {
        seedCompetition(10);
        var first=player();
        var second=player();
        var rules=new Arena.Rules(Arena.Mode.RANKED,30,List.of(4L));
        var code=arena.create(rules,first);
        assertEquals(code,arena.create(rules,second));
        assertTrue(arena.view(code,first).containsKey("countdown"));
        beginRound(code);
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
        seedCompetition(9);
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
        seedCompetition(10);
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
    void royaleWaitsForBothAndDrawsOnSimultaneousMiss() {
        var host=player();
        var guest=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.ROYALE,30,List.of(4L,4L)),host);
        arena.lobby(code,"join",guest);
        arena.lobby(code,"ready",host);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"start",host);
        beginRound(code);
        arena.answer(code,host,new Arena.Answer(0,Set.of(1)));
        assertEquals(true,arena.view(code,host).get("waiting"));
        assertEquals(0,arena.view(code,guest).get("turn"));
        arena.answer(code,guest,new Arena.Answer(0,Set.of(1)));
        for(var user:List.of(host,guest)) arena.answer(code,user,new Arena.Answer(1,Set.of(0)));
        for(var user:List.of(host,guest)) assertEquals("DRAWN",arena.view(code,user).get("outcome"));
    }

    @Test
    void exhaustedKnockoutPersistsDraw() {
        var host=player();
        var guest=player();
        var code=arena.create(new Arena.Rules(Arena.Mode.TOURNAMENT,30,Collections.nCopies(4,4L)),host);
        arena.lobby(code,"join",guest);
        arena.lobby(code,"ready",guest);
        arena.lobby(code,"ready",host);
        arena.lobby(code,"start",host);
        for(int turn=0;turn<4;turn++) {
            beginRound(code);
            assertEquals(turn,arena.view(code,host).get("turn"));
            arena.answer(code,host,new Arena.Answer(turn,Set.of(1)));
            arena.answer(code,guest,new Arena.Answer(turn,Set.of(1)));
        }
        assertEquals(true,arena.view(code,guest).get("draw"));
        assertFalse(arena.view(code,host).containsKey("champion"));
    }

    @Test
    void bracketOnlyAdvancesWinnersAndSupportsBye() {
        var host=player();
        var entrants=List.of(host,player(),player());
        var code=arena.create(new Arena.Rules(Arena.Mode.TOURNAMENT,30,Collections.nCopies(8,4L)),host);
        for(var user:entrants) {
            if(user!=host) arena.lobby(code,"join",user);
            arena.lobby(code,"ready",user);
        }
        arena.lobby(code,"start",host);
        beginRound(code);
        var bracket=(long[][])arena.view(code,host).get("bracket");
        var byId=new HashMap<Long,Principal>();
        var ordered=entrants.stream().sorted(Comparator.comparingLong(u->Long.parseLong(u.getName()))).toList();
        for(var user:ordered) byId.put((long)byId.size()+1,user);
        var first=byId.get(bracket[0][0]);
        var second=byId.get(bracket[0][1]);
        var bye=byId.get(bracket[0][2]);
        for(int turn=0;turn<6;turn++) {
            beginRound(code);
            var loser=turn<3?first:bye;
            assertFalse(arena.view(code,turn<3?bye:first).containsKey("options"));
            arena.answer(code,loser,new Arena.Answer(turn,Set.of(0)));
            arena.answer(code,second,new Arena.Answer(turn,Set.of(1)));
        }
        assertEquals(bracket[0][1],arena.view(code,host).get("champion"));
        assertEquals(3,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
    }

    @Test
    void frozenStagesRetainCheckpointAndCheckAccess() {
        var owner=player();
        var rules=new Arena.Rules(Arena.Mode.ADVENTURE,60,List.of(),null,3L,2,null,null,null);
        var code=arena.create(rules,owner);
        var route=arena.view(code,owner).get("routeId");
        assertNotNull(route);
        assertThrows(ResponseStatusException.class,()->arena.stage(code,owner,new Arena.Stage(1)));
        assertThrows(ResponseStatusException.class,()->arena.view(code,player()));
        arena.stage(code,owner,new Arena.Stage(0));
        beginRound(code);
        var first=arena.view(code,owner);
        var correct=db.queryForList("select jsonb_array_elements_text(rounds->0->'answers')::int from gaweb.games where code=?",Integer.class,code);
        arena.answer(code,owner,new Arena.Answer(0,Set.copyOf(correct)));
        db.update("update gaweb.content set title='Updated' where id in (4,5,6)");
        var next=arena.create(rules,owner);
        var state=arena.view(next,owner);
        assertEquals(route,state.get("routeId"));
        assertEquals(1,state.get("checkpoint"));
        arena.stage(next,owner,new Arena.Stage(0));
        beginRound(next);
        assertEquals(first.get("title"),arena.view(next,owner).get("title"));
        arena.answer(next,owner,new Arena.Answer(0,Set.of()));
        var resume=arena.create(rules,owner);
        assertEquals(1,arena.view(resume,owner).get("checkpoint"));
        arena.stage(resume,owner,new Arena.Stage(1));
        db.update("update gaweb.content set archived=true where id in (4,5,6)");
        assertThrows(ResponseStatusException.class,()->arena.view(resume,owner));
        assertThrows(ResponseStatusException.class,()->arena.create(rules,owner));
        db.update("update gaweb.content set archived=false where id in (4,5,6)");
        assertEquals(1,arena.view(resume,owner).get("checkpoint"));
    }

    @Test
    void privateAdventureIsOwnerOnly() {
        var owner=player();
        db.update("update gaweb.content set owner_key=?,visibility='PRIVATE',published=false,approved=false where id in (3,4,5)",owner.getName());
        var rules=new Arena.Rules(Arena.Mode.ADVENTURE,30,List.of(),null,3L,1,null,null,null);
        var code=arena.create(rules,owner);
        assertTrue(arena.view(code,owner).containsKey("routeId"));
        var outsider=player();
        assertThrows(ResponseStatusException.class,()->arena.create(rules,outsider));
        assertThrows(ResponseStatusException.class,()->arena.view(code,outsider));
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
    }
    @Test
    void largeBracketsPersistIndependentResults() {
        for(int size:List.of(4,8,16)) {
            var users=new ArrayList<Principal>();
            for(int i=0;i<size;i++) users.add(player());
            var host=users.getFirst();
            int stages=Integer.numberOfTrailingZeros(size);
            var code=arena.create(new Arena.Rules(Arena.Mode.TOURNAMENT,30,Collections.nCopies(4*stages,4L)),host);
            for(var user:users) {
                if(user!=host) arena.lobby(code,"join",user);
                arena.lobby(code,"ready",user);
            }
            arena.lobby(code,"start",host);
            var ordered=users.stream().sorted(Comparator.comparingLong(u->Long.parseLong(u.getName()))).toList();
            int turn=0;
            while(!Boolean.TRUE.equals(arena.view(code,host).get("finished"))) {
                beginRound(code);
                var tree=(long[][])arena.view(code,host).get("bracket");
                var ids=tree[tree.length-1];
                for(int i=0;i<ids.length;i++) {
                    var user=ordered.get((int)ids[i]-1);
                    if(arena.view(code,user).containsKey("options"))
                        arena.answer(code,user,new Arena.Answer(turn,Set.of(tree.length==1 && i<2?0:i%2)));
                }
                if(turn==2) assertEquals(size/2-1,db.queryForObject(
                    "select count(*) from gaweb.knockout_pairs where game=?",Integer.class,code));
                assertTrue(++turn<=4*stages);
            }
            var champion=ordered.get(((Number)arena.view(code,host).get("champion")).intValue()-1);
            assertEquals(Long.valueOf(champion.getName()),db.queryForObject(
                "select player from gaweb.results where game=? and outcome='WON' and placement=1",Long.class,code));
            assertEquals(size,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
        }
    }

    @Test
    void royaleDeadlinesOnlyFillMissingMoves() {
        var users=List.of(player(),player(),player(),player());
        var host=users.getFirst();
        var code=arena.create(new Arena.Rules(Arena.Mode.ROYALE,30,List.of(4L,4L)),host);
        for(var user:users) {
            if(user!=host) arena.lobby(code,"join",user);
            arena.lobby(code,"ready",user);
        }
        arena.lobby(code,"start",host);
        beginRound(code);
        for(var user:users) arena.answer(code,user,new Arena.Answer(0,Set.of(1)));
        arena.answer(code,host,new Arena.Answer(1,Set.of(1)));
        arena.answer(code,users.get(1),new Arena.Answer(1,Set.of(1)));
        db.update("update gaweb.games set starts=clock_timestamp()-interval '65 seconds' where code=?",code);
        sockets.cleanup();
        assertEquals(0,db.queryForObject("select count(*) from gaweb.results where game=?",Integer.class,code));
        arena.advanceRounds();
        arena.advanceRounds();
        assertEquals(8,db.queryForObject("select count(*) from gaweb.moves where game=?",Integer.class,code));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.results where game=? and outcome='DRAWN' and placement=1",Integer.class,code));
        assertEquals(2,db.queryForObject("select count(*) from gaweb.players where game=? and eliminated_round=2 and royale_outcome='ELIMINATED'",Integer.class,code));
    }
}
