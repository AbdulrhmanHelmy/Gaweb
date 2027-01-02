package eg.gaweb.game;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;
import static eg.gaweb.game.Arena.check;

@Service
class Exams {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    Exams(JdbcTemplate db,ObjectMapper mapper) {
        this.db=db;
        this.mapper=mapper;
    }

    void open(UUID code) {
        db.update("update gaweb.games set starts=clock_timestamp() where code=?",code);
        db.update("""
            insert into gaweb.exams(game,deadline)
            select code,starts+make_interval(secs=>seconds) from gaweb.games where code=?
            """,code);
        db.update("update gaweb.games set expires='infinity' where code=?",code);
    }

    boolean exists(UUID code) {
        return db.queryForObject("select exists(select from gaweb.exams where game=?)",Boolean.class,code);
    }

    void expire() {
        var due=db.queryForList("""
            select game,host from gaweb.exams join gaweb.games on code=game
            where submitted is null and deadline<=now() order by deadline limit 32 for update of exams skip locked
            """);
        for(var row:due) read((UUID)row.get("game"),(long)row.get("host"),null,true);
    }

    record Draft(Set<Integer> choices,boolean marked) {}

    Map<String,Object> read(UUID code,long player,Arena.Answer edit,boolean submit) {
        var rows=db.queryForList("""
            select rounds::text deck,drafts::text saved,submitted is not null done,deadline is not null timed,
              ceil(extract(epoch from deadline-clock_timestamp()))::int left_sec,
              greatest(0,extract(epoch from submitted-starts)::int) duration
            from gaweb.exams join gaweb.games on game=code
            where game=? and host=? and not cancelled for update of exams
            """,code,player);
        check(rows.size()==1);
        var row=rows.getFirst();
        var deck=mapper.readValue((String)row.get("deck"),Arena.Round[].class);
        var drafts=mapper.readValue((String)row.get("saved"),new tools.jackson.core.type.TypeReference<Map<Integer,Draft>>(){});
        boolean done=(boolean)row.get("done");
        int left=Objects.requireNonNullElse((Integer)row.get("left_sec"),1);
        if(edit!=null) {
            check(!done && left>0 && edit.turn()<deck.length);
            check(edit.choices().stream().allMatch(i->i>=0 && i<deck[edit.turn()].options().size()));
            drafts.put(edit.turn(),new Draft(edit.choices(),Boolean.TRUE.equals(edit.marked())));
            db.update("update gaweb.exams set drafts=?::jsonb where game=?",mapper.writeValueAsString(drafts),code);
        }
        var questions=new ArrayList<Map<String,Object>>();
        int answered=0;
        int hits=0;
        boolean finish=done || submit || left<=0;
        for(int i=0;i<deck.length;i++) {
            var q=deck[i];
            var draft=drafts.getOrDefault(i,new Draft(Set.of(),false));
            if(!draft.choices().isEmpty()) answered++;
            var item=new HashMap<String,Object>();
            item.put("title",q.title());
            item.put("options",q.options());
            item.put("image",q.image());
            item.put("math",q.math());
            item.put("choices",draft.choices());
            item.put("marked",draft.marked());
            if(finish) {
                boolean right=q.answers().equals(draft.choices());
                if(right) hits++;
                item.put("correct",right);
                item.put("solutions",q.answers().stream().sorted().map(q.options()::get).toList());
                item.put("explanation",q.explanation());
                if(!done) db.update("insert into gaweb.moves values(?,?,?,?)",code,player,i,right);
            }
            questions.add(item);
        }
        var result=new HashMap<String,Object>();
        if(finish) {
            if(!done) {
                row.put("duration",db.queryForObject("""
                    update gaweb.exams set submitted=least(clock_timestamp(),deadline)
                    from gaweb.games where game=code and game=?
                    returning greatest(0,extract(epoch from submitted-starts)::int)
                    """,Integer.class,code));
                db.update("update gaweb.players set score=?,turn=?,finished=true where game=? and player=?",hits*100,deck.length,code,player);
            }
            result.put("myScore",hits*100);
            result.put("hits",hits);
            result.put("incorrect",answered-hits);
            result.put("accuracy",100.0*hits/deck.length);
            result.put("duration",row.get("duration"));
            result.put("review",questions);
        }
        result.put("mode","EXAM");
        result.put("players",List.of(Map.of("finished",finish)));
        result.put("finished",finish);
        result.put("questions",questions);
        result.put("total",deck.length);
        result.put("answered",answered);
        result.put("unanswered",deck.length-answered);
        if((boolean)row.get("timed")) result.put("remaining",Math.max(0,left));
        return result;
    }
}
