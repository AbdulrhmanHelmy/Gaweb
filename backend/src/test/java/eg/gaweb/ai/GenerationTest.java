package eg.gaweb.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GenerationTest {
    private final Generation request = new Generation(null,"fractions",1,"MCQ","EASY","en",false,false,"QUESTIONS");

    @Test
    void checksAnswerIndicesAndRejectsDuplicatePrompts() {
        String item = """
            {"prompt":"Choose","choices":["a","b"],"answers":[0]}
            """.trim();
        String valid = "{\"questions\":[" + item + "]}";
        assertEquals(valid,request.validate(valid));
        for (String invalid : new String[]{"[2]","[0,0]","[]","[0.2]","[\"1\"]"}) {
            assertThrows(IllegalArgumentException.class, () -> request.validate(valid.replace("[0]",invalid)));
        }
        var two = new Generation(null,"topic",2,"MCQ","EASY","en",false,false,"QUESTIONS");
        assertThrows(IllegalArgumentException.class, () -> two.validate("{\"questions\":["+item+","+item+"]}"));
    }

    @Test
    void redactsContactInformation() throws Exception {
        var source = new Generation(null,"a@example.org 01000000000",1,"MCQ","EASY","en",true,true,"EXPLAIN");
        assertFalse(source.input().toString().contains("@"));
        assertFalse(source.input().toString().contains("01000000000"));
    }
}
