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
            select exists(select 1 from gaweb.players join gaweb.games on code=game
            where game=? and player=? and expires>now() and not cancelled)
            """,Boolean.class,code,Long.parseLong(session.getPrincipal().getName()))) {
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


