package eg.gaweb.learning;

import java.util.*;
import java.security.Principal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class LearningTest {
    @Autowired Learning learning;
    @Autowired JdbcTemplate db;

    @Test void practiceTracksMistakesAndDueDates() {
        long id = db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor)
            values (?,'unused','Practice',false) returning id
            """,Long.class,UUID.randomUUID()+"@example.org");
        Principal learner = ()->String.valueOf(id);
        db.update("""
            update gaweb.content set data=data||'{"image":"https://example.org/test.png","math":"2+2"}'::jsonb
            where id=6
            """);
        var item=learning.overview(learner).practice().stream().filter(q->q.id()==6).findFirst().orElseThrow();
        assertEquals("https://example.org/test.png",item.image());
        assertEquals("2+2",item.math());
        assertFalse(learning.submit(learner,new Learning.Submission(6,List.of(0))).correct());
        var overview = learning.overview(learner);
        assertTrue(overview.practice().stream().noneMatch(q->q.id()==6));
        assertEquals(0,overview.progress().getFirst().correct());
        assertEquals(600,java.time.Duration.between(overview.history().getFirst().at(),overview.history().getFirst().due()).toSeconds());
        db.update("update gaweb.attempts set due=now() where account_id=?",id);
        assertEquals(6,learning.overview(learner).practice().getFirst().id());
        assertTrue(learning.submit(learner,new Learning.Submission(6,List.of(2,0))).correct());
        assertThrows(ResponseStatusException.class,()->learning.submit(learner,new Learning.Submission(6,List.of(0,0))));
    }
}
