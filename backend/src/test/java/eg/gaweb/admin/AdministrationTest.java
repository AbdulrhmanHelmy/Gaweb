package eg.gaweb.admin;

import java.security.Principal;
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
