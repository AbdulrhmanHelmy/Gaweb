package eg.gaweb.ai;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.zip.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChatProviderTest {
    private final HttpClient client = mock(HttpClient.class);
    private final URI endpoint = URI.create("https://provider.invalid/chat");
    private final ChatProvider provider = new ChatProvider("test", endpoint, "model", client);
    private final Generation spec = new Generation(null,"topic",1,"MCQ","EASY","en",false,false,"EXPLAIN");

    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return response;
    }

    @Test
    void rejectsUnsafeConfigurationBeforeSending() {
        for (String url : List.of("http://provider.invalid", "https://user@provider.invalid", "https:relative")) {
            var invalid = new ChatProvider("test",URI.create(url),"model",client);
            assertThrows(IllegalStateException.class, () -> invalid.complete("",List.of()));
        }
        assertFalse(new ChatProvider("",endpoint,"model",client).configured());
        assertFalse(new ChatProvider("test",endpoint," ",client).configured());
        verifyNoInteractions(client);
    }

    @Test
    void retriesRateLimitAndValidatesStructuredReply() throws Exception {
        var content = "{\"text\":\"answer\"}";
        var body = Generation.JSON.writeValueAsString(Map.of("usage",Map.of("total_tokens",19),
            "choices",List.of(Map.of("message",Map.of("content",content),"finish_reason","stop"))));
        var limited = response(429,"");
        var success = response(200,body);
        when(client.send(any(),any(HttpResponse.BodyHandler.class))).thenReturn(limited,success);
        var reply = provider.complete(spec.instructions(),spec.input());
        assertEquals(19,reply.tokens());
        assertEquals(content,spec.validate(reply.content()));
        verify(client,times(2)).send(argThat(request -> request.uri().equals(endpoint)
            && request.timeout().orElseThrow().toSeconds()==45
            && request.headers().firstValue("Authorization").orElseThrow().equals("Bearer test")),
            any(HttpResponse.BodyHandler.class));
    }

    @Test
    void boundsRetriesAndRejectsMalformedOrTimedOutResponses() throws Exception {
        var unavailable = response(503,"");
        var missing = response(200,"{}");
        var malformed = response(200,"broken");
        when(client.send(any(),any(HttpResponse.BodyHandler.class)))
            .thenReturn(unavailable,unavailable,missing,malformed)
            .thenThrow(new HttpTimeoutException("timeout"));
        assertThrows(IllegalStateException.class, () -> provider.complete("",List.of()));
        assertThrows(IllegalStateException.class, () -> provider.complete("",List.of()));
        assertThrows(tools.jackson.core.JacksonException.class, () -> provider.complete("",List.of()));
        assertThrows(HttpTimeoutException.class, () -> provider.complete("",List.of()));
        verify(client,times(5)).send(any(),any(HttpResponse.BodyHandler.class));
    }

    @Test
    void extractsAndRedactsDocumentsAndRejectsAmbiguousOutput() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write("<doc><t>photosynthesis test@example.org</t></doc>".getBytes());
        }
        var file = new MockMultipartFile("file","lesson.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",bytes.toByteArray());
        var lesson = new Generation(file,null,1,"MCQ","EASY","en",false,false,"EXPLAIN");
        var input = lesson.input().toString();
        assertTrue(input.contains("photosynthesis"));
        assertFalse(input.contains("@"));
        assertThrows(tools.jackson.core.JacksonException.class, () -> lesson.validate("{\"text\":\"x\"} {}"));
        assertThrows(tools.jackson.core.JacksonException.class, () -> lesson.validate("{\"text\":\"x\",\"text\":\"y\"}"));
    }
}
