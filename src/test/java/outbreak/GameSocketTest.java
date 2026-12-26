package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

/** Starts the real server on a free port and plays through a real WebSocket. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GameSocketTest {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;

    Player player;

    /** What a browser tab does: remembers every status it gets, and the size of the last positions. */
    class Player extends AbstractWebSocketHandler {
        final BlockingQueue<JsonNode> statuses = new LinkedBlockingQueue<>();
        final WebSocketSession session;
        volatile int bytes;

        Player() throws Exception {
            WebSocketContainer container = ContainerProvider.getWebSocketContainer();
            container.setDefaultMaxBinaryMessageBufferSize(1_000_000);
            container.setDefaultMaxTextMessageBufferSize(1_000_000);
            session = new StandardWebSocketClient(container).execute(this, "ws://localhost:" + port + "/game").get(10, TimeUnit.SECONDS);
        }

        @Override protected void handleBinaryMessage(WebSocketSession s, BinaryMessage m) { bytes = m.getPayloadLength(); }

        @Override protected void handleTextMessage(WebSocketSession s, TextMessage m) throws Exception { statuses.add(json.readTree(m.getPayload())); }

        void send(String message) throws Exception { session.sendMessage(new TextMessage(message)); }

        JsonNode waitFor(String what, Predicate<JsonNode> condition) throws InterruptedException {
            long end = System.currentTimeMillis() + 10_000;
            while (System.currentTimeMillis() < end) {
                JsonNode s = statuses.poll(1, TimeUnit.SECONDS);
                if (s != null && condition.test(s)) return s;
            }
            return fail("never happened: " + what);
        }
    }

    @BeforeEach void open() throws Exception { player = new Player(); }

    @AfterEach void close() throws Exception { player.session.close(); }

    @Test void showsTheCityRightAwayAndRunsAfterStart() throws Exception {
        player.waitFor("first picture", s -> true);
        assertEquals(4 * (1 + 3 * GameLoop.POPULATION), player.bytes);
        player.send("{\"type\":\"new\",\"difficulty\":\"HARD\"}");
        player.waitFor("time passes", s -> s.get("seconds").asLong() > 10 && s.get("speed").asInt() == 1);
    }

    @Test void clicksReachTheGame() throws Exception {
        player.send("{\"type\":\"new\",\"difficulty\":\"NORMAL\"}");
        player.send("{\"type\":\"use\",\"tool\":\"POLICE\",\"x\":4500,\"y\":3500}");
        JsonNode s = player.waitFor("police arrive", n -> n.get("squads").size() == 1);
        assertTrue(s.get("budget").asInt() < Game.START_BUDGET);
    }

    @Test void nonsenseIsIgnored() throws Exception {
        for (String bad : new String[]{"hello", "null", "{\"type\":\"nuke\"}", "{\"type\":\"use\"}", "{\"type\":\"speed\",\"index\":99}", "{\"type\":\"new\"}"}) player.send(bad);
        player.send("{\"type\":\"new\",\"difficulty\":\"NORMAL\"}");
        player.waitFor("still playing", s -> s.get("seconds").asLong() > 0);
    }

    @Test void twoTabsSeeTheSameGame() throws Exception {
        Player second = new Player();
        player.send("{\"type\":\"new\",\"difficulty\":\"NORMAL\"}");
        player.send("{\"type\":\"use\",\"tool\":\"SIREN\",\"x\":4500,\"y\":3500}");
        second.waitFor("the siren of the first player", s -> s.get("sirens").size() == 1);
        second.session.close();
    }
}
