package eg.gaweb.content;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/topics")
@Transactional
public class Topics {
    enum Scope { MINE,PUBLIC,SHARED,SAVED,CURRICULUM }
    enum Visibility { PRIVATE,PUBLIC,UNLISTED,RESTRICTED }
    enum Kind { MCQ,BOOLEAN,MULTIPLE }
    enum Difficulty { EASY,MEDIUM,HARD }

    record Input(@NotBlank @Size(max=200) String title,@Size(max=3000) String description,
        @NotNull @Pattern(regexp="ar|en") String language,Visibility visibility,
        @Positive Long curriculumId,@Positive Long parentTopicId,@Size(max=100) String category,
        @Size(max=30) List<@NotBlank @Size(max=80) String> tags,Boolean reusable,
        @Size(max=100) List<@NotNull @Valid QuestionInput> questions) {}
    record Patch(@Positive int version,@Pattern(regexp="(?s).*\\S.*") @Size(max=200) String title,@Size(max=3000) String description,
        @Pattern(regexp="ar|en") String language,Visibility visibility,@Positive Long curriculumId,
        @Positive Long parentTopicId,@Size(max=100) String category,
        @Size(max=30) List<@NotBlank @Size(max=80) String> tags,Boolean reusable,Boolean published,
        Boolean detach) {}
    record QuestionInput(@NotNull Kind type,@NotBlank @Size(max=1000) String text,
        @NotNull @Size(min=2,max=12) List<@NotBlank @Size(max=500) String> options,
        @NotEmpty @Size(max=12) List<@NotNull @Min(0) @Max(11) Integer> correctAnswers,Difficulty difficulty,
        @Size(max=3000) String explanation,@Size(max=3000) String hint,@Size(max=2008) String image,
        @Size(max=3000) String math,@Size(max=30) List<@NotBlank @Size(max=80) String> tags,
        @Pattern(regexp="ar|en") String language,@PositiveOrZero Integer displayOrder,
        Boolean published,Integer version) {}
    record Question(long id,String type,String text,List<String> options,List<Integer> correctAnswers,String difficulty,
        String explanation,String hint,String image,String math,List<String> tags,String language,
        int displayOrder,boolean published,int version) {}
    public record Topic(long id,String owner,String title,String description,String language,
        Long curriculumId,Long parentTopicId,String category,List<String> tags,Visibility visibility,
        boolean published,String moderation,long questionCount,Instant createdAt,Instant updatedAt,
        int version,boolean reusable) {}
    record Batch(@NotEmpty @Size(max=100) List<@NotNull @Valid QuestionInput> questions) {}
    record Access(@NotNull @Size(max=100) List<@NotBlank @Email String> emails) {}
    record Transfer(@Positive long destinationId,@Positive int version,Boolean copy) {}

    private final ContentLibrary library;
    private final JdbcTemplate db;
    private final tools.jackson.databind.ObjectMapper json;

    public Topics(ContentLibrary library,JdbcTemplate db,tools.jackson.databind.ObjectMapper json) {
        this.library=library;
        this.db=db;
        this.json=json;
    }

    private static List<String> list(Map<String,Object> data,String key) {
        return data.get(key) instanceof List<?> items?items.stream().filter(String.class::isInstance).map(String.class::cast).toList():List.of();
    }

    private static String string(Map<String,Object> data,String key) {
        return data.get(key) instanceof String value?value:null;
    }

    private static void put(Map<String,Object> data,String key,Object value) {
        if (value!=null) data.put(key,value);
    }

    @GetMapping
    List<Topic> browse(Principal actor,@RequestParam(defaultValue="MINE") Scope scope,
            @RequestParam(defaultValue="") @Size(max=100) String q,
            @RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue="updated") @Pattern(regexp="updated|title|recent") String sort,
            @RequestParam(defaultValue="") @Pattern(regexp="|ar|en") String language) {
        return find(actor.getName(),scope,q,page,size,sort,language,null);
    }

    public List<Topic> owned(String user) { return find(user,Scope.MINE,"",0,10,"updated","",null); }
    public List<Topic> recent(String user) { return find(user,null,"",0,10,"recent","",null); }

    private List<Topic> find(String user,Scope scope,String q,int page,int size,String sort,String language,Long id) {
        String filter=id!=null?"c.id=?":scope==null?"activity.last_use is not null":switch(scope) {
            case MINE -> "c.owner_key=viewer";
            case PUBLIC -> "gaweb.visible(c.id,null,false)";
            case SHARED -> "c.owner_key is distinct from viewer and exists(select from gaweb.content_access a where a.content_id=c.id and a.account_id=viewer::bigint)";
            case SAVED -> "exists(select from gaweb.reactions r where r.item=c.id and r.person=viewer::bigint and saved)";
            case CURRICULUM -> "p.kind='CURRICULUM'";
        };
        String order=switch(sort) {
            case "title" -> "lower(c.title)";
            case "recent" -> "activity.last_use desc nulls last";
            default -> "c.updated_at desc nulls last";
        };
        String activity=id==null && (scope==null || "recent".equals(sort))?"""
            left join (
                select x.parent_id, max(a.attempted_at) last_use from gaweb.attempts a
                join gaweb.content x on x.id=a.question_id
                where a.account_id=? and gaweb.visible(x.id,?,true) group by x.parent_id
            ) activity on activity.parent_id=c.id
            """:"";
        var args=new ArrayList<Object>();
        args.add(user);
        if (!activity.isEmpty()) {
            args.add(Long.valueOf(user));
            args.add(user);
        }
        args.addAll(List.of(id!=null,q,q,language,language));
        if (id!=null) args.add(id);
        args.add(size);
        args.add(page*(long)size);
        return db.query("""
            select c.*,p.kind parent_kind,
             (select count(*) from gaweb.content x where x.parent_id=c.id and x.kind='QUESTION'
               and gaweb.visible(x.id,viewer,true)) total
            from gaweb.content c cross join (select ?::text viewer) v
            left join gaweb.content p on p.id=c.parent_id
            """+activity+"""
            where c.kind='BANK' and gaweb.visible(c.id,viewer,?)
              and (?='' or strpos(lower(c.title),lower(?))>0) and (?='' or ?=c.language)
            and
            """+filter+" order by "+order+",c.id limit ? offset ?",(r,n)->{
                Map<String,Object> data=json.readValue(r.getString("data"),Map.class);
                var parent=r.getObject("parent_id",Long.class);
                boolean curriculum="CURRICULUM".equals(r.getString("parent_kind"));
                String visibility=r.getString("visibility");
                return new Topic(r.getLong("id"),r.getString("owner_key"),r.getString("title"),
                    string(data,"description"),r.getString("language"),curriculum?parent:null,
                    curriculum?null:parent,string(data,"category"),list(data,"tags"),
                    Visibility.valueOf(visibility),
                    r.getBoolean("published"),r.getBoolean("approved")?"APPROVED":"UNREVIEWED",
                    r.getLong("total"),r.getObject("created_at",java.time.OffsetDateTime.class)==null?null:
                    r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at")==null?null:
                    r.getTimestamp("updated_at").toInstant(),r.getInt("version"),Boolean.TRUE.equals(data.get("reusable")));
            },args.toArray());
    }

    @GetMapping("/{id}")
    Topic topic(Principal actor,@PathVariable long id) {
        return find(actor.getName(),null,"",0,1,"updated","",id).stream().findFirst()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND,"TOPIC_NOT_FOUND"));
    }

    private ContentItem checked(long id,String user,String kind,boolean edit) {
        ContentItem item;
        try { item=library.get(id,user); }
        catch(ResponseStatusException ex) { throw new ResponseStatusException(NOT_FOUND,kind.equals("BANK")?"TOPIC_NOT_FOUND":"QUESTION_NOT_FOUND"); }
        if (!kind.equals(item.kind())) throw new ResponseStatusException(NOT_FOUND,
            kind.equals("BANK")?"TOPIC_NOT_FOUND":"QUESTION_NOT_FOUND");
        if (edit && !item.editable()) throw new ResponseStatusException(FORBIDDEN,"INSUFFICIENT_PERMISSIONS");
        return item;
    }

    private Long parent(String user,Long curriculum,Long topic) {
        if (topic!=null && curriculum!=null) throw new ResponseStatusException(BAD_REQUEST,"INVALID_CONTENT_HIERARCHY");
        if (topic!=null) checked(topic,user,"BANK",true);
        if (curriculum!=null && !db.queryForObject("""
            select exists(select from gaweb.content where id=? and kind='CURRICULUM' and published and gaweb.visible(id,?,true))
            """,Boolean.class,curriculum,user)) throw new ResponseStatusException(BAD_REQUEST,"INVALID_CURRICULUM_SELECTION");
        return topic==null?curriculum:topic;
    }

    @PostMapping
    Topic create(Principal actor,@Valid @RequestBody Input input) {
        var data=new HashMap<String,Object>();
        put(data,"category",input.category());
        put(data,"description",input.description());
        put(data,"tags",input.tags());
        data.put("reusable",Boolean.TRUE.equals(input.reusable()));
        var bank=library.save(new ContentItem(null,"BANK",input.title(),
            parent(actor.getName(),input.curriculumId(),input.parentTopicId()),input.language(),
            Objects.requireNonNullElse(input.visibility(),Visibility.PRIVATE).name(),false,data,0,true),actor.getName());
        if (input.questions()!=null) {
            for (var q:input.questions()) write(bank,null,q,actor.getName());
        }
        return topic(actor,bank.id());
    }

    @PatchMapping("/{id}")
    Topic patch(Principal actor,@PathVariable long id,@Valid @RequestBody Patch input) {
        var old=checked(id,actor.getName(),"BANK",true);
        var data=new HashMap<>(old.data());
        put(data,"description",input.description());
        put(data,"category",input.category());
        put(data,"tags",input.tags());
        put(data,"reusable",input.reusable());
        Long parent=parent(actor.getName(),input.curriculumId(),input.parentTopicId());
        boolean publish=Objects.requireNonNullElse(input.published(),old.published());
        if (publish && db.queryForObject("select minor from gaweb.accounts where id=?",Boolean.class,Long.valueOf(actor.getName())))
            throw new ResponseStatusException(FORBIDDEN,"PUBLICATION_NOT_PERMITTED");
        library.save(new ContentItem(id,"BANK",Objects.requireNonNullElse(input.title(),old.title()),
            parent==null && !Boolean.TRUE.equals(input.detach())?old.parentId():parent,Objects.requireNonNullElse(input.language(),old.language()),
            input.visibility()==null?old.visibility():input.visibility().name(),publish,data,input.version(),true),actor.getName());
        return topic(actor,id);
    }

    record Publication(@Positive int version,
        @NotEmpty @Size(max=100) Set<@Positive @NotNull Long> questions) {}

    @PostMapping("/{id}/publish")
    Topic publish(Principal actor,@PathVariable long id,@Valid @RequestBody Publication input) {
        String user=actor.getName();
        db.queryForList("select pg_advisory_xact_lock(3003)");
        var bank=checked(id,user,"BANK",true);
        if (bank.version()!=input.version()) throw new ResponseStatusException(CONFLICT,"VERSION_CONFLICT");
        var selected=input.questions().stream().sorted().map(key->checked(key,user,"QUESTION",true)).toList();
        for (var item:selected) {
            if (!Objects.equals(item.parentId(),id)) throw new ResponseStatusException(BAD_REQUEST,"INVALID_SELECTION");
        }
        for (var item:selected) {
            library.save(new ContentItem(item.id(),"QUESTION",item.title(),id,item.language(),
                "PUBLIC",true,item.data(),item.version(),true),user);
        }
        library.save(new ContentItem(id,"BANK",bank.title(),bank.parentId(),bank.language(),
            "PUBLIC",true,bank.data(),bank.version(),true),user);
        return topic(actor,id);
    }

    @PutMapping("/{id}/access")
    void access(Principal actor,@PathVariable long id,@Valid @RequestBody Access input) {
        checked(id,actor.getName(),"BANK",true);
        library.grant(id,actor.getName(),input.emails());
    }

    @DeleteMapping("/{id}")
    void archive(Principal actor,@PathVariable long id,@RequestParam int version) {
        archiveItem(id,actor.getName(),"BANK",version);
    }

    void archiveItem(long id,String user,String kind,int version) {
        checked(id,user,kind,true);
        if (db.update("""
            update gaweb.content set archived=true,published=false,approved=false,updated_at=now(),version=version+1
            where id=? and version=? and owner_key=? and not archived
            """,id,version,user)!=1) throw new ResponseStatusException(CONFLICT,"VERSION_CONFLICT");
    }

    @GetMapping("/{id}/questions")
    List<Question> questions(Principal actor,@PathVariable long id,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="") @Size(max=100) String q) {
        var bank=checked(id,actor.getName(),"BANK",false);
        return db.query("""
            select * from gaweb.content where parent_id=? and kind='QUESTION' and gaweb.visible(id,?,true)
              and (?='' or strpos(lower(title),lower(?))>0)
            order by case when data->>'displayOrder' ~ '^[0-9]{1,9}$' then (data->>'displayOrder')::int end,id
            limit 50 offset ?
            """,(r,n)->question(new ContentItem(r.getLong("id"),"QUESTION",r.getString("title"),id,
                r.getString("language"),r.getString("visibility"),r.getBoolean("published"),
                json.readValue(r.getString("data"),Map.class),r.getInt("version"),bank.editable() &&
                actor.getName().equals(r.getString("owner_key")))),id,actor.getName(),q,q,page*50L);
    }

    private static List<Integer> answers(Map<String,Object> data) {
        if (!(data.get("answers") instanceof List<?> list)) return List.of();
        return list.stream().filter(Integer.class::isInstance).map(Integer.class::cast).toList();
    }

    private Question question(ContentItem item) {
        var data=item.data();
        String type=switch(String.valueOf(data.get("type"))) {
            case "BOOLEAN" -> "BOOLEAN";
            case "MULTIPLE" -> "MULTIPLE";
            default -> "MCQ";
        };
        return new Question(item.id(),type,item.title(),list(data,"options"),item.editable()?answers(data):null,
            string(data,"difficulty"),item.editable()?string(data,"explanation"):null,string(data,"hint"),
            string(data,"image"),string(data,"math"),list(data,"tags"),item.language(),
            data.get("displayOrder") instanceof Number order?order.intValue():0,item.published(),item.version());
    }

    @PostMapping("/{id}/questions")
    Question add(Principal actor,@PathVariable long id,@Valid @RequestBody QuestionInput input) {
        return question(write(checked(id,actor.getName(),"BANK",true),null,input,actor.getName()));
    }

    @PostMapping("/{id}/questions/bulk")
    List<Question> bulk(Principal actor,@PathVariable long id,@Valid @RequestBody Batch batch) {
        var bank=checked(id,actor.getName(),"BANK",true);
        return batch.questions().stream().map(q->question(write(bank,null,q,actor.getName()))).toList();
    }

    private ContentItem write(ContentItem bank,ContentItem previous,QuestionInput q,String user) {
        if (previous!=null && (q.version()==null || q.version()!=previous.version()))
            throw new ResponseStatusException(CONFLICT,"VERSION_CONFLICT");
        var data=previous==null?new HashMap<String,Object>():new HashMap<>(previous.data());
        for (String key:List.of("difficulty","image","hint","math","tags","explanation","displayOrder"))
            data.remove(key);
        data.put("type",q.type().name());
        data.put("options",q.options());
        data.put("answers",q.correctAnswers());
        if (q.type()==Kind.BOOLEAN && !(q.options().equals(List.of("True","False")) ||
                q.options().equals(List.of("صح","خطأ"))) || q.type()==Kind.MULTIPLE && q.correctAnswers().size()<2)
            throw new ResponseStatusException(BAD_REQUEST,"INVALID_QUESTION");
        if (new HashSet<>(q.correctAnswers()).size()!=q.correctAnswers().size())
            throw new ResponseStatusException(BAD_REQUEST,"DUPLICATE_ANSWER");
        ContentRules.question(data);
        put(data,"difficulty",q.difficulty()==null?null:q.difficulty().name());
        if (q.image()!=null && !q.image().isBlank() &&
                !q.image().matches("https://[a-zA-Z0-9.-]+/[^\\s]{1,2000}"))
            throw new ResponseStatusException(BAD_REQUEST,"INVALID_QUESTION");
        put(data,"image",q.image());
        put(data,"hint",q.hint());
        put(data,"math",q.math());
        put(data,"tags",q.tags());
        put(data,"explanation",q.explanation());
        put(data,"displayOrder",q.displayOrder());
        boolean published=Objects.requireNonNullElse(q.published(),previous!=null && previous.published());
        if (published && db.queryForObject("select minor from gaweb.accounts where id=?",Boolean.class,Long.valueOf(user)))
            throw new ResponseStatusException(FORBIDDEN,"PUBLICATION_NOT_PERMITTED");
        return store(bank,previous==null?null:previous.id(),q.text(),q.language(),data,previous == null ? bank.visibility() : previous.visibility(),published,
            Objects.requireNonNullElse(q.version(),0),user);
    }

    private ContentItem store(ContentItem bank,Long id,String title,String language,Map<String,Object> data,
            String visibility,boolean published,int version,String user) {
        db.queryForList("select pg_advisory_xact_lock(3003)");
        if (id!=null && version<=0) throw new ResponseStatusException(CONFLICT,"VERSION_CONFLICT");
        if (db.queryForObject("""
            select exists(select from gaweb.content where parent_id=? and not archived and kind='QUESTION'
              and lower(btrim(title))=lower(btrim(?)) and id is distinct from ?)
            """,Boolean.class,bank.id(),title.strip(),id))
            throw new ResponseStatusException(CONFLICT,"DUPLICATE_QUESTION");
        return library.save(new ContentItem(id,"QUESTION",title.strip(),bank.id(),
            Objects.requireNonNullElse(language,bank.language()),visibility,published,data,version,true),user);
    }

    @PostMapping("/{id}/duplicate")
    Topic duplicate(Principal actor,@PathVariable long id) {
        var source=checked(id,actor.getName(),"BANK",false);
        if (!source.editable() && !Boolean.TRUE.equals(source.data().get("reusable")))
            throw new ResponseStatusException(FORBIDDEN);
        var copy=library.copy(id,actor.getName());
        var children=db.queryForList("""
            select id from gaweb.content where parent_id=? and kind='QUESTION' and gaweb.visible(id,?,true) limit 101
            """,Long.class,id,actor.getName());
        if (children.size()>100) throw new ResponseStatusException(BAD_REQUEST,"COPY_LIMIT");
        for (long child:children) transfer(actor,child,copy.id(),null,true);
        return topic(actor,copy.id());
    }

    Question edit(Principal actor,long id,QuestionInput input) {
        var old=checked(id,actor.getName(),"QUESTION",true);
        if (old.parentId()==null) throw new ResponseStatusException(BAD_REQUEST,"INVALID_CONTENT_HIERARCHY");
        return question(write(checked(old.parentId(),actor.getName(),"BANK",true),old,input,actor.getName()));
    }

    Question transfer(Principal actor,long id,long destination,Integer version,boolean copy) {
        var source=checked(id,actor.getName(),"QUESTION",!copy);
        if (version!=null && version!=source.version()) throw new ResponseStatusException(CONFLICT,"VERSION_CONFLICT");
        if (!source.editable() && !Boolean.TRUE.equals(source.data().get("reusable"))
                && (source.parentId()==null || !Boolean.TRUE.equals(checked(source.parentId(),actor.getName(),"BANK",false).data().get("reusable"))))
            throw new ResponseStatusException(FORBIDDEN);
        var bank=checked(destination,actor.getName(),"BANK",true);
        return question(store(bank,copy?null:id,source.title(),source.language(),source.data(),source.visibility(),
            !copy && source.published(),version==null?0:version,actor.getName()));
    }
}
