package eg.gaweb.ai;

import eg.gaweb.content.ContentItem;
import eg.gaweb.content.ContentLibrary;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class JobReviewTest {
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate transaction;
    @Autowired ContentLibrary library;

    @Test
    void generationRequiresOwnerReviewBeforeSavingToBank() throws Exception {
        var provider = mock(Provider.class);
        when(provider.configured()).thenReturn(true);
        var request = new Generation(null,"fractions",1,"MCQ","EASY","en",false,false,"QUESTIONS");
        var response = """
            {"questions":[{"prompt":"One half","choices":["50%","25%"],"answers":[0]}]}
            """;
        when(provider.complete(request.instructions(),request.input())).thenReturn(new Provider.Reply(response,42));
        var service = new JobService(provider,db,transaction);
        long owner = db.queryForObject("""
            insert into gaweb.accounts(email,name,password_hash,minor,verified)
            values(?,'Author','disabled',false,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.invalid");
        String actor = Long.toString(owner);
        try {
            var id = service.start(owner,request);
            var job = service.list(owner).getFirst();
            for (int i=0; i<100 && Set.of("QUEUED","RUNNING").contains(job.get("status")); i++) {
                Thread.sleep(50);
                job = service.list(owner).getFirst();
            }
            assertEquals(id,job.get("id"));
            assertEquals("DONE",job.get("status"));
            assertEquals(42,job.get("tokens"));
            assertTrue(service.list(-1).isEmpty());
            assertEquals(0,db.queryForObject("select count(*) from gaweb.content where owner_key=?",Integer.class,actor));
            var item = Generation.JSON.valueToTree(job.get("result")).path("questions").path(0);
            var bank = library.save(new ContentItem(null,"BANK","Review",null,"en","PRIVATE",false,Map.of(),0,true),actor);
            var data = Map.<String,Object>of("type","MCQ","options",Generation.JSON.convertValue(item.path("choices"),List.class),
                "answers",Generation.JSON.convertValue(item.path("answers"),List.class));
            var edited = new ContentItem(null,"QUESTION",item.path("prompt").asString()+" as a percentage?",
                bank.id(),"en","PRIVATE",false,data,0,true);
            var saved = library.save(edited,actor);
            assertEquals(bank.id(),saved.parentId());
            assertFalse(saved.published());
            assertThrows(ResponseStatusException.class,()->library.get(saved.id(),"-1"));
        } finally {
            service.stop();
            db.update("delete from gaweb.content where owner_key=? and kind='QUESTION'",actor);
            db.update("delete from gaweb.content where owner_key=?",actor);
            db.update("delete from gaweb.accounts where id=?",owner);
        }
    }
}
