package eg.gaweb.game;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class RewardsTest {
    @Autowired JdbcTemplate db;
    @Autowired Rewards rewards;

    @Test void seasonAndStreakFollowCalendarBoundaries() {
        Long id=db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,verified)
            values (?,'unused','Competitor',false,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.org");
        rewards.zone(new Rewards.Zone("Pacific/Kiritimati"),id::toString);
        db.update("""
            insert into gaweb.seasons(en,ar,starts,ends)
            select 'Now','Now',today,today from (select (now() at time zone 'UTC')::date today) d
            """);
        db.update("""
            insert into gaweb.results(game,player,mode,score,rating_delta,played)
            select gen_random_uuid(),?,'RANKED',100,16,now()-n*interval '24 hours'
            from (values(0),(0),(1),(3)) v(n)
            """,id);
        var stats=rewards.mine(id::toString);
        assertEquals(2L,stats.get("streak"));
        assertEquals(1032L,stats.get("seasonRating"));
        assertEquals(1064L,stats.get("rating"));
        assertEquals("GOLD",Rewards.league(1100));
        assertEquals("SILVER",Rewards.league(1099));
        assertEquals("BRONZE",Rewards.league(999));
        assertEquals("DIAMOND",Rewards.league(1300));
    }

    @Test void filteredRankingsRespectPrivacyAndSnapshotSubject() {
        Long id = db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,public_profile,verified)
            values (?,'unused','Competitor',false,true,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.org");
        rewards.profile(new Rewards.Profile("EG",5),id::toString);
        var game = UUID.randomUUID();
        db.update("""
            insert into gaweb.games(code,host,mode,rounds,seconds)
            values (?,?,'RANKED','[{"subject":"MATH"}]'::jsonb,20)
            """,game,id);
        db.update("insert into gaweb.results(game,player,mode,score) values (?,?,'RANKED',100)",game,id);
        assertTrue(rewards.mine(id::toString).containsKey("badges"));
        assertEquals(1,rewards.board(Rewards.Period.WEEK,id::toString,"EG",5,"MATH",null,false).size());
        assertTrue(rewards.board(Rewards.Period.WEEK,id::toString,"EG",4,"MATH",null,false).isEmpty());
        Long viewer=db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,public_profile,verified)
            values (?,'unused','Viewer',false,true,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.org");
        db.update("insert into gaweb.connections(person,target,requested) values(?,?,true)",viewer,id);
        assertTrue(rewards.board(Rewards.Period.WEEK,viewer::toString,"EG",5,"MATH",null,true).isEmpty());
        db.update("insert into gaweb.connections(person,target,requested) values(?,?,true)",id,viewer);
        assertEquals(1,rewards.board(Rewards.Period.WEEK,viewer::toString,"EG",5,"MATH",null,true).size());
        db.update("update gaweb.connections set blocked=true where person=?",id);
        assertTrue(rewards.board(Rewards.Period.WEEK,viewer::toString,"EG",5,"MATH",null,true).isEmpty());
        db.update("update gaweb.accounts set public_profile=false where id=?",id);
        assertTrue(rewards.board(Rewards.Period.WEEK,id::toString,"EG",5,"MATH",null,false).isEmpty());
    }
}
