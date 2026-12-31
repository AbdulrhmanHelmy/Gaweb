package eg.gaweb.learning;

import eg.gaweb.content.ContentItem;
import eg.gaweb.content.ContentLibrary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/learning")
public class Learning {
    private final ContentLibrary library;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public Learning(ContentLibrary library, JdbcTemplate db, ObjectMapper json) {
        this.library = library;
        this.db = db;
        this.json = json;
    }

    record Practice(long id,String title,String language,List<?> options,String type,String hint,String image,String math) {}
    record History(long questionId,String title,String subject,String topic,boolean correct,Instant at,Instant due) {}
    record Progress(String subject,String topic,long attempts,long correct) {}
    record Overview(List<History> history,List<Progress> progress,List<Practice> practice) {}
    record Submission(@Positive long questionId,@NotEmpty @Size(max=12) List<@NotNull @PositiveOrZero Integer> answers) {}
    record Feedback(boolean correct,String explanation,List<?> answers) {}

    private static String label(ContentItem item,String field,String fallback) {
        if (item.data().get(field) instanceof String value && !value.isBlank() && value.length()<=100) {
            return value;
        }
        return fallback;
    }

    @GetMapping
    public Overview overview(Principal actor) {
        long account = Long.parseLong(actor.getName());
        var history = db.query("""
            select a.*,c.title from gaweb.attempts a join gaweb.content c on a.question_id=c.id
            where account_id=? and gaweb.visible(c.id,a.account_id::text,false) and (owner_key=? or published and (visibility='PUBLIC'
            or visibility='RESTRICTED' and exists (select 1 from gaweb.content_access g
                where g.account_id=a.account_id and g.content_id=c.id)))
            order by a.id desc limit 50
            """,(row,n)->new History(row.getLong("question_id"),row.getString("title"),row.getString("subject"),
                row.getString("topic"),row.getBoolean("correct"),row.getTimestamp("attempted_at").toInstant(),
                row.getTimestamp("due").toInstant()),account,actor.getName());
        var progress = db.query("""
            select subject,topic,count(*) as attempts,count(*) filter(where correct) as hits
            from gaweb.attempts where account_id=? group by subject,topic
            order by count(*) filter(where correct)::numeric/count(*),subject,topic limit 100
            """,(row,n)->new Progress(row.getString("subject"),row.getString("topic"),
                row.getLong("attempts"),row.getLong("hits")),account);
        var practice = db.query("""
            select c.id,c.title,c.language,c.data->'options' as options,c.data->>'type' as type,c.data->>'hint' as hint,
                c.data->>'image' as image,c.data->>'math' as math
            from gaweb.content c
            left join lateral (
                select due,correct from gaweb.attempts where account_id=? and question_id=c.id
                and question_version=c.version order by id desc limit 1
            ) last_try on true
            where c.kind='QUESTION' and gaweb.visible(c.id,?,false) and c.published and (c.owner_key=? or c.visibility='PUBLIC'
                or c.visibility='RESTRICTED' and exists (select 1 from gaweb.content_access g
                    where g.account_id=? and g.content_id=c.id))
            and (due is null or due<=now())
            order by due nulls last,c.id limit 20
            """,(row,n)->{
                return new Practice(row.getLong("id"),row.getString("title"),row.getString("language"),
                    json.readValue(row.getString("options"),List.class),row.getString("type"),row.getString("hint"),
                    row.getString("image"),row.getString("math"));
            },account,actor.getName(),actor.getName(),account);
        return new Overview(history,progress,practice);
    }

    @PostMapping
    @Transactional
    public Feedback submit(Principal actor,@Valid @RequestBody Submission submission) {
        var question = library.question(submission.questionId(),actor.getName());
        boolean correct = grade(question,submission.answers());
        String subject = label(question,"subject",question.language().equals("ar")?"عام":"General");
        String topic = label(question,"topic",subject);
        db.update("""
            insert into gaweb.attempts(account_id,question_id,question_version,subject,topic,correct,due)
            values (?,?,?,?,?,?,now()+case when ? then interval '2 days' else interval '10 minutes' end)
            """,Long.valueOf(actor.getName()),question.id(),question.version(),subject,topic,correct,correct);
        return new Feedback(correct,(String)question.data().getOrDefault("explanation",""),
            (List<?>)question.data().get("answers"));
    }

    static boolean grade(ContentItem item,List<Integer> choices) {
        var options = (List<?>)item.data().get("options");
        if (choices.size()!=new HashSet<>(choices).size()
            || choices.stream().anyMatch(i->i<0 || i>=options.size())
            || (!"MULTIPLE".equals(item.data().get("type")) && choices.size()!=1)) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        return new HashSet<>(choices).equals(new HashSet<>((List<?>)item.data().get("answers")));
    }
}
