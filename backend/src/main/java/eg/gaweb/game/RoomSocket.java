package eg.gaweb.game;

import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Configuration(proxyBeanMethods=false)
@EnableWebSocket
@org.springframework.scheduling.annotation.EnableScheduling
public class RoomSocket extends TextWebSocketHandler implements WebSocketConfigurer {
    private final Map<WebSocketSession,UUID> sessions=new ConcurrentHashMap<>();
    private final JdbcTemplate db;
    private final String origin;
    public RoomSocket(JdbcTemplate db,@org.springframework.beans.factory.annotation.Value("${gaweb.origin:http://localhost:3000}") String origin) {
        this.db=db;
        this.origin=origin;
    }

    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(this,"/api/live/*").setAllowedOrigins(origin);
    }

    @Override
    public synchronized void afterConnectionEstablished(WebSocketSession session) throws IOException {
        String path=session.getUri().getPath();
        UUID code=UUID.fromString(path.substring(path.lastIndexOf('/')+1));
        if(sessions.size()>=500 || session.getPrincipal()==null || !db.queryForObject("""
            select exists(select 1 from gaweb.games g join gaweb.accounts a on a.id=?
            where g.code=? and g.expires>now() and not g.cancelled and a.verified and not a.suspended
            and (not a.minor or (a.multiplayer_allowed and a.guardian_id is not null))
            and (exists(select from gaweb.players where game=g.code and player=a.id)
            or (not a.minor and exists(select from gaweb.spectators where game=g.code and viewer=a.id)
                and not exists(select from gaweb.players join gaweb.accounts child on child.id=player
                    where game=g.code and child.minor))))
            """,Boolean.class,Long.parseLong(session.getPrincipal().getName()),code)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        synchronized(session) {
            sessions.put(session,code);
            session.sendMessage(new TextMessage("ready"));
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session,TextMessage message) throws IOException {
        session.close(CloseStatus.POLICY_VIOLATION);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay=15000)
    public void cleanup() {
        // Lock the game before touching scores, in the same order as normal submissions.
        db.update("""
            with overdue as (
                select code from gaweb.games g where mode in ('RANKED','FRIENDLY','TEAM','ROOM','ROYALE')
                and not cancelled and starts+make_interval(secs=>seconds*jsonb_array_length(rounds))<=clock_timestamp()
                and exists(select from gaweb.players where game=code and not finished)
                order by expires limit 50 for update skip locked
            )
            update gaweb.players set finished=true from overdue where game=code and not finished
            """);
        db.update("""
            delete from gaweb.games where code in (select code from gaweb.games
                where expires<now() or cancelled or (mode='RANKED' and starts is null
                and expires<now()+interval '55 minutes') limit 50 for update skip locked)
            """);
        if(sessions.isEmpty()) return;
        var snapshot=Map.copyOf(sessions);
        var valid=new HashSet<>(db.queryForList(
            "select code from gaweb.games where not cancelled and expires>now() and code=any(?)",
            UUID.class,(Object)snapshot.values().toArray(UUID[]::new)));
        snapshot.forEach((socket,room)->{
            if(!valid.contains(room)) {
                sessions.remove(socket);
                try {
                    socket.close(CloseStatus.NORMAL);
                } catch(IOException ignored) {
                    // Already disconnected.
                }
            }
        });
    }

    void changed(UUID code) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() {
                sessions.forEach((socket,room)->{
                    if(room.equals(code)) {
                        try {
                            synchronized(socket) {
                                socket.sendMessage(new TextMessage("refresh"));
                            }
                        } catch(IOException | IllegalStateException ignored) {
                            sessions.remove(socket);
                        }
                    }
                });
            }
        });
    }
}


