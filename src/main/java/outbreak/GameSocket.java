package outbreak;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

/** The WebSocket side: one Connection per open browser tab. Knows nothing about zombies. */
@Component
public class GameSocket extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(GameSocket.class);

    static final CloseStatus NO_SUCH_GAME = new CloseStatus(4404, "no such game");  // game.js knows this number

    private final Rooms rooms;
    private final ObjectMapper json;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final ExecutorService senders = Executors.newCachedThreadPool();

    public GameSocket(Rooms rooms, ObjectMapper json) {
        this.rooms = rooms;
        this.json = json;
    }

    @Override public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        String code = UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().getFirst("code");
        Room room = rooms.find(code).orElse(null);
        if (room == null) {
            session.close(NO_SUCH_GAME);
            return;
        }
        Connection c = new Connection(session, room);
        connections.put(session.getId(), c);
        if (!room.join(c)) session.close(NO_SUCH_GAME);
    }

    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Connection c = connections.remove(session.getId());
        if (c != null) c.room.leave(c);
    }

    @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Connection c = connections.get(session.getId());
        if (c == null) return;
        try {
            ClientMessage m = json.readValue(message.getPayload(), ClientMessage.class);
            if (m != null) c.room.submit(m);
        } catch (JsonProcessingException e) {
            log.warn("Ignoring a message we don't understand: {}", e.getOriginalMessage());
        }
    }

    @PreDestroy void stop() { senders.shutdownNow(); }

    /**
     * Sending can be slow when the player's internet is, and the game must not wait for that.
     * So every connection has room for one frame. Sending happens on another thread, and if a newer
     * frame arrives before the old one is sent, it replaces it: nobody wants to see old positions.
     */
    private class Connection implements Viewer {
        private final WebSocketSession session;
        private final Room room;
        private final AtomicReference<Frame> next = new AtomicReference<>();
        private final AtomicBoolean sending = new AtomicBoolean();

        Connection(WebSocketSession session, Room room) {
            this.session = session;
            this.room = room;
        }

        @Override public void show(Frame frame) {
            next.set(frame);
            if (sending.compareAndSet(false, true)) senders.execute(this::send);  // one sender at a time
        }

        private void send() {
            try {
                for (Frame f; (f = next.getAndSet(null)) != null; ) {
                    session.sendMessage(new BinaryMessage(f.people()));
                    session.sendMessage(new TextMessage(f.status()));
                }
            } catch (IOException | IllegalStateException e) {
                room.leave(this);  // the tab was closed while we were sending
                return;
            } finally {
                sending.set(false);
            }
            Frame late = next.getAndSet(null);  // arrived after the loop ended, but before sending was false
            if (late != null) show(late);
        }
    }
}
