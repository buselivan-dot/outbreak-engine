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

/** The WebSocket side: one Connection per open browser tab. Knows nothing about zombies. */
@Component
public class GameSocket extends TextWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(GameSocket.class);

    private final GameLoop loop;
    private final ObjectMapper json;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();
    private final ExecutorService senders = Executors.newCachedThreadPool();

    public GameSocket(GameLoop loop, ObjectMapper json) {
        this.loop = loop;
        this.json = json;
    }

    @Override public void afterConnectionEstablished(WebSocketSession session) {
        Connection c = new Connection(session);
        connections.put(session.getId(), c);
        loop.join(c);
    }

    @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Connection c = connections.remove(session.getId());
        if (c != null) loop.leave(c);
    }

    @Override protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            ClientMessage m = json.readValue(message.getPayload(), ClientMessage.class);
            if (m != null) loop.submit(m);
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
        private final AtomicReference<Frame> next = new AtomicReference<>();
        private final AtomicBoolean sending = new AtomicBoolean();

        Connection(WebSocketSession session) { this.session = session; }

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
                loop.leave(this);  // the tab was closed while we were sending
                return;
            } finally {
                sending.set(false);
            }
            Frame late = next.getAndSet(null);  // arrived after the loop ended, but before sending was false
            if (late != null) show(late);
        }
    }
}
