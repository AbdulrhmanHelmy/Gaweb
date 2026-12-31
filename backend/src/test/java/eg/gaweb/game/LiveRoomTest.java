package eg.gaweb.game;

import java.net.*;
import java.net.http.*;
import java.security.Principal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties="gaweb.origin=http://localhost:3000")
class LiveRoomTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired Arena arena;
    @Autowired ObjectMapper mapper;

    @Test
    void frontendOriginReceivesCommittedUpdates() throws Exception {
        String email=UUID.randomUUID()+"@example.invalid";
        String password=UUID.randomUUID().toString();
        Long id=db.queryForObject("""
            insert into gaweb.accounts(email,name,password_hash,minor,verified)
            values(?,'Socket',?,false,true) returning id
            """,Long.class,email,new BCryptPasswordEncoder().encode(password));
        Principal host=id::toString;
        var cookies=new CookieManager(null,CookiePolicy.ACCEPT_ALL);
        try(var client=HttpClient.newBuilder().cookieHandler(cookies).build()) {
            var api="http://127.0.0.1:"+port+"/api/auth/";
            var csrf=client.send(HttpRequest.newBuilder(URI.create(api+"csrf")).build(),
                HttpResponse.BodyHandlers.ofString());
            var login=HttpRequest.newBuilder(URI.create(api+"login"))
                .header("Content-Type","application/json")
                .header("X-CSRF-TOKEN",mapper.readTree(csrf.body()).path("token").asString())
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(
                    Map.of("email",email,"password",password)))).build();
            assertEquals(200,client.send(login,HttpResponse.BodyHandlers.discarding()).statusCode());
            UUID code=arena.create(new Arena.Rules(Arena.Mode.ROOM,20,List.of(4L)),host);
            var event=new LinkedBlockingQueue<String>();
            var room=URI.create("ws://127.0.0.1:"+port+"/api/live/"+code);
            var stranger=db.queryForObject("""
                insert into gaweb.accounts(email,name,password_hash,minor,verified)
                values(?,'Stranger','disabled',false,true) returning id
                """,Long.class,UUID.randomUUID()+"@example.invalid");
            try {
                var other=arena.create(new Arena.Rules(Arena.Mode.ROOM,20,List.of(4L)),stranger::toString);
                var closed=new CompletableFuture<Integer>();
                var foreign=URI.create("ws://127.0.0.1:"+port+"/api/live/"+other);
                var denied=client.newWebSocketBuilder().header("Origin","http://localhost:3000")
                    .buildAsync(foreign,new WebSocket.Listener(){
                        public CompletionStage<?> onClose(WebSocket ws,int status,String reason) {
                            closed.complete(status);
                            return null;
                        }
                    }).get(5,TimeUnit.SECONDS);
                assertEquals(1008,closed.get(5,TimeUnit.SECONDS));
                denied.abort();
                arena.watch(other,host);
                assertEquals(true,arena.view(other,host).get("spectator"));
            } finally {
                db.update("delete from gaweb.accounts where id=?",stranger);
            }
            var socket=client.newWebSocketBuilder().header("Origin","http://localhost:3000")
                .buildAsync(room,new WebSocket.Listener(){
                    public CompletionStage<?> onText(WebSocket ws,CharSequence data,boolean last) {
                        event.add(data.toString());
                        ws.request(1);
                        return null;
                    }
                }).get(5,TimeUnit.SECONDS);
            try {
                assertEquals("ready",event.poll(5,TimeUnit.SECONDS));
                arena.lobby(code,"ready",host);
                assertEquals("refresh",event.poll(5,TimeUnit.SECONDS));
            } finally {
                socket.abort();
            }
        } finally {
            db.update("delete from gaweb.accounts where id=?",id);
        }
    }
}

