package eg.gaweb.admin;

import java.security.Principal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static eg.gaweb.admin.Administration.*;

@SpringBootTest
@Transactional
class AdministrationTest {
    @Autowired Administration admin;
    @Autowired JdbcTemplate db;

    @Test
    void managesSeasonsAndAchievements() {
        var id = insert("ADMIN");
        Principal actor = () -> Long.toString(id);
        var start = LocalDate.of(2038,1,1);
        admin.save(new Rule(Category.SEASON,null,"Winter","الشّتا",start,start.plusDays(30),null,null),actor);
        var season = db.queryForObject("select id from gaweb.seasons where starts=?",Integer.class,start);
        admin.save(new Rule(Category.SEASON,season,"Short season","موسم قصير",start,start.plusDays(6),null,null),actor);
        assertEquals(start.plusDays(6),db.queryForObject("select ends from gaweb.seasons where id=?",LocalDate.class,season));
        admin.save(new Rule(Category.ACHIEVEMENT,null,"Practice","تدريب",null,null,Metric.MATCHES,5),actor);
        var badge = db.queryForObject("select max(id) from gaweb.achievements",Integer.class);
        admin.save(new Rule(Category.ACHIEVEMENT,badge,"Practice","تدريب",null,null,Metric.DAYS,7),actor);
        assertEquals(7,db.queryForObject("select goal from gaweb.achievements where id=?",Integer.class,badge));
        admin.delete(Category.ACHIEVEMENT,badge,actor);
        admin.delete(Category.SEASON,season,actor);
        assertEquals(6,db.queryForObject("select count(*) from gaweb.audit_log where actor=?",Integer.class,id));
    }

    @Test
    void rejectsOverlappingSeasonsAndNonAdminEdits() {
        var id = insert("ADMIN");
        var moderator = insert("MODERATOR");
        Principal actor = () -> Long.toString(id);
        var day = LocalDate.of(2037,1,1);
        var rule = new Rule(Category.SEASON,null,"Season","موسم",day,day,null,null);
        admin.save(rule,actor);
        assertThrows(ResponseStatusException.class,()->admin.save(rule,actor));
        assertThrows(ResponseStatusException.class,()->admin.save(rule,()->Long.toString(moderator)));
    }

    private long insert(String role) {
        return db.queryForObject("""
            insert into gaweb.accounts(email,name,password_hash,minor,verified,role)
            values (gen_random_uuid()::text || '@example.invalid','User','disabled',false,true,?) returning id
            """,Long.class,role);
    }

    @Test
    void restrictsRoleChangesAndLogsUpdates() {
        long student = insert("STUDENT");
        long manager = insert("ADMIN");
        Principal actor = () -> Long.toString(manager);
        Principal member = () -> Long.toString(student);
        assertTrue((Boolean)admin.dashboard(actor,0).get("admin"));
        var promotion = new Change(Operation.ROLE,student,0,"TEACHER",null);
        admin.change(promotion,actor);
        assertEquals("TEACHER",db.queryForObject("select role from gaweb.accounts where id=?",String.class,student));
        assertEquals(1,db.queryForObject("select count(*) from gaweb.audit_log where actor=?",Integer.class,manager));
        assertThrows(ResponseStatusException.class, () -> admin.change(new Change(Operation.ROLE,student,0,"ADMIN",null),member));
        assertThrows(ResponseStatusException.class, () -> admin.dashboard(member,0));
    }

    @Test
    void moderatorsCannotReadEmailsOrSetProviderLimits() {
        long moderator = insert("MODERATOR");
        Principal actor = () -> Long.toString(moderator);
        assertFalse(admin.dashboard(actor,0).containsKey("users"));
        assertThrows(ResponseStatusException.class, () -> admin.change(new Change(Operation.LIMIT,100,0,null,null),actor));
    }
}
