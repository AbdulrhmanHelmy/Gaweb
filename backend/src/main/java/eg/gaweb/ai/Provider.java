package eg.gaweb.ai;

import java.util.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

interface Provider {
    record Reply(String content, int tokens) {}
    boolean configured();
    Reply complete(String instructions, List<Map<String,Object>> input) throws Exception;
}

@Component
final class ChatProvider implements Provider {
    private final String key;
    private final String model;
    private final URI endpoint;
    private final HttpClient client;

    @org.springframework.beans.factory.annotation.Autowired
    ChatProvider(@Value("${gaweb.ai.key:}") String key,
                 @Value("${gaweb.ai.url:https://api.openai.com/v1/chat/completions}") URI endpoint,
                 @Value("${gaweb.ai.model:gpt-4o-mini}") String model) {
        this(key, endpoint, model, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    ChatProvider(String key, URI endpoint, String model, HttpClient client) {
        this.client = client;
        this.key = key;
        this.model = model;
        this.endpoint = endpoint;
    }

    public boolean configured() {
        return !key.isBlank() && !model.isBlank() && "https".equalsIgnoreCase(endpoint.getScheme())
            && endpoint.getHost()!=null && endpoint.getUserInfo()==null && endpoint.getFragment()==null;
    }

    public Reply complete(String instructions, List<Map<String,Object>> input) throws Exception {
        if (!configured()) throw new IllegalStateException("Invalid provider configuration");
        var payload = Map.of("model",model,"max_completion_tokens",6000,
            "response_format",Map.of("type","json_object"),
            "messages",List.of(Map.of("role","system","content",instructions),Map.of("role","user","content",input)));
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(45))
            .header("Authorization","Bearer " + key).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(Generation.JSON.writeValueAsString(payload))).build();
        for (int attempt=0; attempt<2; attempt++) {
            var response = client.send(request,HttpResponse.BodyHandlers.ofString());
            if (response.statusCode()==200) {
                var json = Generation.JSON.readTree(response.body());
                var tokens = json.path("usage").path("total_tokens");
                var choice = json.path("choices").path(0);
                var content = choice.path("message").path("content");
                if (!tokens.isInt() || tokens.asInt()<0 || !content.isString()
                        || !"stop".equals(choice.path("finish_reason").asString("")))
                    throw new IllegalStateException("Invalid provider response");
                return new Reply(content.asString(), tokens.asInt());
            }
            if (attempt==1 || (response.statusCode()!=429 && response.statusCode()<500)) break;
            Thread.sleep(1000);
        }
        throw new IllegalStateException("Provider request failed");
    }
}
