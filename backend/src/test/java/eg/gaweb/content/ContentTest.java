package eg.gaweb.content;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ContentTest {
    @Autowired ContentLibrary library;

    @Test void draftsStayPrivateAndUpdatesAreVersioned() {
        var seed = library.question(4,"1");
        var draft = library.copy(seed.id(),"1");
        assertFalse(draft.published());
        assertThrows(ResponseStatusException.class,()->library.get(draft.id(),"2"));
        var edited = library.save(draft,"1");
        assertEquals(2,edited.version());
        assertEquals(List.of(edited,draft),library.history(draft.id(),"1",0));
        assertThrows(ResponseStatusException.class,()->library.save(draft,"1"));
    }

    @Test void rejectsInvalidAnswersAndReferences() {
        for (var answers : List.of(List.of(),List.of(-1),List.of(2),List.of(0,0),List.of(1.5))) {
            assertThrows(ResponseStatusException.class,()->ContentRules.question(
                Map.of("type","MULTIPLE","options",List.of("a","b"),"answers",answers)));
        }
        assertThrows(ResponseStatusException.class,()->ContentRules.references(Map.of("questions",List.of(1,1))));
        assertEquals(List.of(4L,5L),ContentRules.references(Map.of("questions",List.of(4,5))));
    }

    @Test void browsingAndQuizValidation() {
        assertEquals(3,library.search("1","QUESTION","",0).stream().filter(i->i.id()<=6).count());
        assertEquals(1,library.search("1","CURRICULUM","العد لحد عشرة",0).size());
        var quiz = new ContentItem(null,"QUIZ","Demo",null,"ar","PUBLIC",true,Map.of("questions",List.of(4,5)),0,false);
        assertFalse(library.get(library.save(quiz,"1").id(),"2").editable());
    }
    @Test void importRekeysNestedDraftsAndQuizReferences() {
        var bank=new ContentItem(31L,"BANK","Practice",null,"en","PUBLIC",true,Map.of(),1,true);
        var quiz=new ContentItem(32L,"QUIZ","Revision",31L,"en","PUBLIC",true,Map.of("questions",List.of(4)),1,true);
        var imported=library.importDrafts(List.of(quiz,library.question(4,"1"),bank),"1");
        var saved=imported.stream().filter(row->row.kind().equals("QUIZ")).findFirst().orElseThrow();
        assertTrue(imported.stream().allMatch(row->!row.published() && row.visibility().equals("PRIVATE")));
        assertEquals("Practice",library.get(saved.parentId(),"1").title());
        var question=ContentRules.references(saved.data()).getFirst();
        assertNotEquals(4L,question);
        assertEquals("QUESTION",library.get(question,"1").kind());
    }}
