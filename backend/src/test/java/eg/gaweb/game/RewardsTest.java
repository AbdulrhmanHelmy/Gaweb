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

    @Test void filteredRankingsRespectPrivacyAndSnapshotSubject() {
        Long id = db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,public_profile,verified)
            values (?,'unused','Competitor',false,true,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.org");
        rewards.profile(new Rewards.Profile("EG",5),id::toString);
        var game = UUID.randomUUID();
        db.update("""
            insert into gaweb.games(code,host,mode,rounds,seconds)
            select ?,?,'RANKED',jsonb_build_array(payload),20 from gaweb.competition_pool where id=1
            """,game,id);
        db.update("insert into gaweb.results(game,player,mode,score) values (?,?,'RANKED',100)",game,id);
        assertTrue(rewards.mine(id::toString).containsKey("badges"));
        assertEquals(1,rewards.board(Rewards.Period.WEEK,id::toString,"EG",5,"MATH",null).size());
        assertTrue(rewards.board(Rewards.Period.WEEK,id::toString,"EG",4,"MATH",null).isEmpty());
        db.update("update gaweb.accounts set public_profile=false where id=?",id);
        assertTrue(rewards.board(Rewards.Period.WEEK,id::toString,"EG",5,"MATH",null).isEmpty());
    }
}
