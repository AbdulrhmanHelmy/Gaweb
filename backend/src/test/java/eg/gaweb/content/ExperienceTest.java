package eg.gaweb.content;

import eg.gaweb.accounts.Presence;
import java.security.Principal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class ExperienceTest {
    @Autowired Topics topics;
    @Autowired Selection selection;
    @Autowired ContentLibrary library;
    @Autowired Curriculum curriculum;
    @Autowired JdbcTemplate db;
    @Autowired Presence presence;
    @Autowired WebApplicationContext context;
    @Autowired org.springframework.security.web.FilterChainProxy security;

    private Principal account(boolean minor) {
        long id=db.queryForObject("""
            insert into gaweb.accounts(email,password_hash,name,minor,verified)
            values (?,'test','User',?,true) returning id
            """,Long.class,UUID.randomUUID()+"@example.invalid",minor);
        return ()->Long.toString(id);
    }

    private Topics.QuestionInput sample(String title,List<Integer> answers,Integer version) {
        return new Topics.QuestionInput(Topics.Kind.MCQ,title,List.of("A","B"),answers,
            Topics.Difficulty.EASY,null,null,null,null,null,"en",1,false,version);
    }

    private Topics.Input input(List<Topics.QuestionInput> questions) {
        return new Topics.Input("Practice",null,"en",Topics.Visibility.PRIVATE,
            203L,null,null,List.of("test"),false,questions);
    }

    @Autowired eg.gaweb.game.Arena arena;

    @Test void ownerCanPlayDraftWithoutSharingIt() {
        var actor=account(false);
        var topic=topics.create(actor,input(List.of(sample("Private round",List.of(0),null))));
        var code=arena.create(new eg.gaweb.game.Arena.Rules(eg.gaweb.game.Arena.Mode.CLASSIC,30,List.of(),null,topic.id()),actor);
        db.update("update gaweb.games set starts=clock_timestamp()-interval '1 second' where code=?",code);
        assertEquals("Private round",arena.view(code,actor).get("title"));
        assertThrows(ResponseStatusException.class,()->arena.create(
            new eg.gaweb.game.Arena.Rules(eg.gaweb.game.Arena.Mode.CLASSIC,30,List.of(),null,topic.id()),account(false)));
    }

    @Test void publishingOnlyPromotesSelectedDrafts() {
        var owner=account(false);
        var bank=topics.create(owner,input(List.of(sample("First",List.of(0),null),sample("Second",List.of(1),null))));
        var items=topics.questions(owner,bank.id(),0,"");
        var chosen=items.getFirst();
        var draft=items.getLast();
        var published=topics.publish(owner,bank.id(),new Topics.Publication(bank.version(),Set.of(chosen.id())));
        assertTrue(published.published());
        assertEquals("UNREVIEWED",published.moderation());
        assertTrue(library.get(chosen.id(),owner.getName()).published());
        assertEquals("PRIVATE",library.get(draft.id(),owner.getName()).visibility());
        assertFalse(library.get(draft.id(),owner.getName()).published());
    }

    @Test void topicLifecycle() {
        var actor=account(false);
        var other=account(false);
        var topic=topics.create(actor,input(List.of(sample("First",List.of(0),null))));
        assertEquals(1,topic.questionCount());
        var question=topics.questions(actor,topic.id(),0,"").getFirst();
        assertThrows(ResponseStatusException.class,()->library.get(question.id(),other.getName()));
        assertThrows(ResponseStatusException.class,()->topics.topic(other,topic.id()));
        var changed=topics.edit(actor,question.id(),sample("Edited",List.of(1),1));
        assertEquals(2,changed.version());
        topics.archiveItem(question.id(),actor.getName(),"QUESTION",2);
        assertEquals(0,topics.topic(actor,topic.id()).questionCount());
        assertEquals(2,db.queryForObject("select count(*) from gaweb.content_history where content_id=?",Integer.class,question.id()));
    }

    @Test void emptyAndBulk() {
        var actor=account(true);
        var bank=topics.create(actor,input(null));
        assertEquals(0,bank.questionCount());
        topics.add(actor,bank.id(),sample("One",List.of(1),null));
        assertEquals(2,topics.bulk(actor,bank.id(),new Topics.Batch(List.of(
            sample("Two",List.of(0),null),sample("Three",List.of(0),null)))).size());
        assertEquals(3,topics.topic(actor,bank.id()).questionCount());
    }

    @Test void invalidPublicationAndPrivateDrafts() {
        var minor=account(true);
        var bank=topics.create(minor,input(null));
        assertThrows(ResponseStatusException.class,()->topics.patch(minor,bank.id(),new Topics.Patch(
            1,null,null,null,Topics.Visibility.PUBLIC,null,null,null,null,null,true,false)));
    }

    @Test void catalogRequiresAuthentication() throws Exception {
        var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        mvc.perform(get("/api/presence/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/games/catalog")).andExpect(status().isUnauthorized());
        var session=login(account(false));
        mvc.perform(get("/api/games/catalog").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(15)).andExpect(jsonPath("$[1].rated").value(true));
        mvc.perform(get("/api/topics").param("scope","SAVED").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/curriculum/nodes/203").session(session)).andExpect(status().isOk());
        session.invalidate();
    }

    @Test void invalidAnswers() {
        var actor=account(false);
        assertThrows(ResponseStatusException.class,()->topics.create(actor,input(List.of(sample("Bad",List.of(2),null)))));
    }

    @Test void duplicateTitle() {
        var actor=account(false);
        var q=sample("Same",List.of(0),null);
        assertThrows(ResponseStatusException.class,()->topics.create(actor,input(List.of(q,q))));
    }

    @Test void curriculum() {
        var actor=account(false);
        assertEquals(12,curriculum.browse(actor,"grades",null,0).size());
        assertEquals(6,curriculum.browse(actor,"grades",101L,0).size());
        assertEquals(1,curriculum.browse(actor,"topics",202L,0).size());
        assertEquals(203L,curriculum.children(actor,202L,0).getFirst().id());
        assertEquals(200L,curriculum.children(actor,103L,0).getFirst().id());
        assertThrows(ResponseStatusException.class,()->curriculum.children(actor,3L,0));
        assertEquals(12,curriculum.grades(actor.getName(),12).getFirst().displayOrder());
        assertEquals(5,curriculum.browse(actor,"branches",null,0).size());
    }

    @Test void restrictedSharingAndParentPrivacy() {
        var owner=account(false);
        var viewer=account(false);
        var bank=topics.create(owner,input(null));
        var child=library.save(new ContentItem(null,"QUESTION","Hidden",bank.id(),"en","PUBLIC",true,
            Map.of("type","MCQ","options",List.of("A","B"),"answers",List.of(1)),0,true),owner.getName());
        assertThrows(ResponseStatusException.class,()->library.get(child.id(),viewer.getName()));
        assertTrue(library.search(viewer.getName(),"QUESTION","Hidden",0).isEmpty());
        assertFalse(db.queryForObject("select exists(select from gaweb.discoverable where id=?)",Boolean.class,child.id()));
        var old=library.get(bank.id(),owner.getName());
        library.save(new ContentItem(bank.id(),"BANK",old.title(),old.parentId(),"en","RESTRICTED",
            true,old.data(),old.version(),true),owner.getName());
        db.update("insert into gaweb.content_access values (?,?)",bank.id(),Long.valueOf(viewer.getName()));
        assertEquals(List.of(child.id()),selection.practice(viewer.getName(),bank.id()));
        assertEquals(1,topics.questions(viewer,bank.id(),0,"").size());
        assertNull(topics.questions(viewer,bank.id(),0,"").getFirst().correctAnswers());
        assertEquals(1,topics.browse(viewer,Topics.Scope.SHARED,"",0,10,"title","").size());
        assertThrows(ResponseStatusException.class,()->topics.add(viewer,bank.id(),sample("No",List.of(0),null)));
        db.update("delete from gaweb.content_access where content_id=?",bank.id());
        assertTrue(selection.practice(viewer.getName(),bank.id()).isEmpty());
        assertThrows(ResponseStatusException.class,()->library.get(child.id(),viewer.getName()));
    }

    @Test void authenticatedTopicPayload() throws Exception {
        var actor=account(false);
        var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        var session=login(actor);
        var csrf=mvc.perform(get("/api/auth/csrf").session(session)).andReturn().getResponse().getContentAsString();
        var token=new tools.jackson.databind.ObjectMapper().readTree(csrf).path("token").asText();
        mvc.perform(post("/api/topics").session(session).header("X-CSRF-TOKEN",token)
            .contentType("application/json").content("""
                {"title":"Java","language":"en","questions":[{"type":"MCQ","text":"Keyword?",
                 "options":["extends","implements"],"correctAnswers":[0],"difficulty":"EASY"}]}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.questionCount").value(1));
        mvc.perform(post("/api/presence/heartbeat").session(session).header("X-CSRF-TOKEN",token))
            .andExpect(status().isOk());
        mvc.perform(post("/api/presence/heartbeat").session(session).header("X-CSRF-TOKEN",token))
            .andExpect(status().isTooManyRequests());
        session.invalidate();
    }

    @Test void dashboardAndPresence() throws Exception {
        var actor=account(false);
        long id=Long.parseLong(actor.getName());
        db.update("insert into gaweb.results(game,player,mode,score) values (?,?,'RANKED',500)",UUID.randomUUID(),id);
        var code=UUID.randomUUID();
        db.update("insert into gaweb.games(code,host,mode,rounds,seconds,starts) values (?,?,'CLASSIC','[{}]',10,now())",code,id);
        db.update("insert into gaweb.players(game,player) values (?,?)",code,id);
        var mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        mvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
        var session=login(actor);
        verifyHome(mvc,session,id);
    }

    private MockHttpSession login(Principal actor) {
        var session=new MockHttpSession();
        var auth=new UsernamePasswordAuthenticationToken(actor.getName(),null,List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
        auth.setDetails(0L);
        var login=SecurityContextHolder.createEmptyContext();
        login.setAuthentication(auth);
        session.setAttribute("SPRING_SECURITY_CONTEXT",login);
        return session;
    }

    private void verifyHome(org.springframework.test.web.servlet.MockMvc mvc,MockHttpSession session,long id) throws Exception {
        mvc.perform(get("/api/dashboard").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.platform.onlineUsers").value(1))
            .andExpect(jsonPath("$.statistics.rankedMatches").value(1))
            .andExpect(jsonPath("$.user.xp").value(500))
            .andExpect(jsonPath("$.games.length()").value(15));
        assertEquals(1,presence.summary().onlineUsers());
        var second=login(()->Long.toString(id));
        mvc.perform(get("/api/dashboard").session(second)).andExpect(status().isOk());
        assertEquals(1,presence.summary().onlineUsers());
        second.invalidate();
        assertEquals(1,presence.summary().onlineUsers());
        long before=presence.summary().activeMatches();
        db.update("update gaweb.players set finished=true where player=?",id);
        assertEquals(before-1,presence.summary().activeMatches());
        db.update("update gaweb.accounts set session_version=1 where id=?",id);
        assertEquals(0,presence.summary().onlineUsers());
        db.update("update gaweb.accounts set session_version=0 where id=?",id);
        db.update("update gaweb.accounts set suspended=true where id=?",id);
        assertEquals(0,presence.summary().onlineUsers());
        session.invalidate();
    }
}
