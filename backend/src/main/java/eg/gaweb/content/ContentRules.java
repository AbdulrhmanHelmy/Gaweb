package eg.gaweb.content;

import java.util.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class ContentRules {
    static void require(boolean valid) {
        if (!valid) throw new ResponseStatusException(BAD_REQUEST);
    }

    static void question(Map<String,Object> data) {
        require(data.get("type") instanceof String);
        String type = (String)data.get("type");
        require(Set.of("MCQ","BOOLEAN","MULTIPLE").contains(type));
        require(data.get("options") instanceof List<?> && data.get("answers") instanceof List<?>);
        var options = (List<?>)data.get("options");
        var answers = (List<?>)data.get("answers");
        require(options.size() >= 2 && options.size() <= 12);
        require(!type.equals("BOOLEAN") || options.size() == 2);
        var unique = new HashSet<String>();
        for (Object option : options) {
            require(option instanceof String s && !s.isBlank() && s.length() <= 500
                && unique.add(s.strip().toLowerCase(Locale.ROOT)));
        }
        require(!answers.isEmpty() && answers.size() == new HashSet<>(answers).size());
        require(type.equals("MULTIPLE") || answers.size() == 1);
        for (Object answer : answers) {
            require(answer instanceof Integer index && index >= 0 && index < options.size());
        }
        for (var field : List.of("hint","explanation","math","subject","topic","difficulty")) {
            require(!data.containsKey(field) || data.get(field) instanceof String value && value.length() <= 3000);
        }
        if (data.containsKey("image")) {
            require(data.get("image") instanceof String image && (image.isEmpty()
                || image.matches("https://[a-zA-Z0-9.-]+/[^\\s]{1,2000}")));
        }
        if (data.containsKey("tags")) {
            require(data.get("tags") instanceof List<?> tags && tags.size() <= 30
                && tags.stream().allMatch(tag -> tag instanceof String s && s.length() <= 80));
        }
    }

    static List<Long> references(Map<String,Object> data) {
        require(data.get("questions") instanceof List<?> ids && !ids.isEmpty() && ids.size() <= 100);
        var refs = new LinkedHashSet<Long>();
        for (Object id : (List<?>)data.get("questions")) {
            require((id instanceof Long || id instanceof Integer) && ((Number)id).longValue() > 0
                && refs.add(((Number)id).longValue()));
        }
        return List.copyOf(refs);
    }
}
