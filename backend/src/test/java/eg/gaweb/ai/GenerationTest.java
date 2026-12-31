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
        assertThrows(IllegalArgumentException.class,()->request.validate(valid.replace("Choose","q".repeat(1001))));
        assertThrows(IllegalArgumentException.class,()->request.validate(valid.replace("\"a\"","\""+"x".repeat(501)+"\"")));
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
    @Test
    void stripsExtraBytesAndRejectsTruncatedImages() throws Exception {
        var output=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,1),"png",output);
        output.write("hidden metadata".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        var cleaned=Generation.cleanImage(output.toByteArray(),"image/png");
        assertFalse(new String(cleaned,java.nio.charset.StandardCharsets.ISO_8859_1).contains("hidden metadata"));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->Generation.cleanImage(new byte[8],"image/png"));
    }}

