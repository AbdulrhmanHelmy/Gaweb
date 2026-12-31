package eg.gaweb.community;

import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class CommunityTest {
    @Autowired JdbcTemplate db;
    @Autowired Community community;
    @Autowired Classrooms classrooms;

    Principal account(String role) {
        Long id = db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,public_profile,verified,role)
            values (?,'unused','Test',false,true,true,?) returning id
            """,Long.class,UUID.randomUUID()+"@example.org",role);
        return id::toString;
    }

    @Test void onlyLinkedParentCanAllowOrRevokeGroups() {
        var parent=account("PARENT");
        var stranger=account("PARENT");
        var child=account("STUDENT");
        long id=Long.parseLong(child.getName());
        db.update("update gaweb.accounts set minor=true,public_profile=false,guardian_id=? where id=?",
            Long.valueOf(parent.getName()),id);
        var group=new Classrooms.NewCircle("Private",false);
        assertThrows(ResponseStatusException.class,()->classrooms.create(child,group));
        assertTrue(classrooms.children(stranger).isEmpty());
        var controls=new Classrooms.Controls(true,true);
        assertThrows(ResponseStatusException.class,()->classrooms.controls(stranger,id,controls));
        classrooms.controls(parent,id,controls);
        assertTrue(classrooms.children(parent).getFirst().multiplayerAllowed());
        classrooms.create(child,group);
        assertEquals(1,classrooms.list(child).size());
        classrooms.controls(parent,id,new Classrooms.Controls(false,false));
        assertTrue(classrooms.list(child).isEmpty());
        assertThrows(ResponseStatusException.class,()->classrooms.join(child,
            new Classrooms.Join(classrooms.create(stranger,group))));
    }

    @Test void enrollmentLimitsReportsToTheClassAndFamily() {
        var teacher = account("TEACHER");
        var student = account("STUDENT");
        var stranger = account("TEACHER");
        var input = new Classrooms.NewCircle("Science",true);
        assertThrows(ResponseStatusException.class,()->classrooms.create(student,input));
        var invite = classrooms.create(teacher,input);
        int id = classrooms.list(teacher).getFirst().id();
        classrooms.join(student,new Classrooms.Join(invite));
        assertNull(classrooms.list(student).getFirst().invite());
        assertThrows(ResponseStatusException.class,()->classrooms.detail(stranger,id));
        assertThrows(ResponseStatusException.class,()->classrooms.assign(student,id,4));
        classrooms.assign(teacher,id,4);
        assertEquals(4,classrooms.detail(student,id).tasks().getFirst().id());
        assertThrows(ResponseStatusException.class,()->classrooms.startContest(stranger,id,new Classrooms.Contest(5)));
        classrooms.startContest(teacher,id,new Classrooms.Contest(5));
        assertNotNull(classrooms.detail(student,id).deadline());
        assertThrows(ResponseStatusException.class,()->classrooms.startContest(teacher,id,new Classrooms.Contest(5)));
        assertTrue(classrooms.family(stranger).isEmpty());
        classrooms.leave(teacher,id,Long.parseLong(student.getName()));
        assertThrows(ResponseStatusException.class,()->classrooms.detail(student,id));
    }

    @Test void reactionsAreUniqueAndBlocksPreventFriendship() {
        var first = account("CREATOR");
        var second = account("CREATOR");
        var review = new Community.Review(true,4,"🔥");
        community.review(first,4,review);
        community.review(first,4,review);
        var items = community.discover(first,"",true,false,0);
        assertEquals(1,items.size());
        assertEquals(4,items.getFirst().stars().intValue());
        var connect = new Community.Connection(true,true,false);
        long target = Long.parseLong(second.getName());
        community.connect(first,target,connect);
        community.connect(second,Long.parseLong(first.getName()),new Community.Connection(false,false,true));
        assertThrows(ResponseStatusException.class,()->community.connect(first,target,connect));
    }
}

