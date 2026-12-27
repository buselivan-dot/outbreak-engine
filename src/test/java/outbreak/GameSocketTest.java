package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

/** Starts the real server on a free port and plays through real WebSockets. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "game.max-rooms=3")
class GameSocketTest {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired TestRestTemplate http;
    @Autowired Rooms rooms;

    final List<Player> players = new ArrayList<>();

    /** What a browser tab does: remembers every status it gets, and the size of the last positions. */
    class Player extends AbstractWebSocketHandler {
        final BlockingQueue<JsonNode> statuses = new LinkedBlockingQueue<>();
        final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
        final WebSocketSession session;
        volatile int bytes;

        Player(String code) throws Exception {
            WebSocketContainer container = ContainerProvider.getWebSocketContainer();
            container.setDefaultMaxBinaryMessageBufferSize(1_000_000);
            container.setDefaultMaxTextMessageBufferSize(1_000_000);
            session = new StandardWebSocketClient(container).execute(this, "ws://localhost:" + port + "/game?code=" + code).get(10, TimeUnit.SECONDS);
            players.add(this);
        }

        @Override protected void handleBinaryMessage(WebSocketSession s, BinaryMessage m) { bytes = m.getPayloadLength(); }

        @Override protected void handleTextMessage(WebSocketSession s, TextMessage m) throws Exception { statuses.add(json.readTree(m.getPayload())); }

        @Override public void afterConnectionClosed(WebSocketSession s, CloseStatus status) { closed.complete(status); }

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

    String newGame() { return http.postForObject("/games", Map.of("difficulty", "NORMAL"), JsonNode.class).get("code").asText(); }

    @AfterEach void everybodyLeaves() throws Exception {
        for (Player p : players) p.session.close();
        for (int i = 0; i < 100 && newestStillOpen(); i++) Thread.sleep(50);
    }

    boolean newestStillOpen() {  // the server needs a moment to notice that we left
        rooms.closeAbandoned(Instant.now().plusSeconds(1));
        return rooms.count() > 0;
    }

    @Test void aNewGameRunsRightAway() throws Exception {
        String code = newGame();
        assertTrue(code.matches("[A-Z2-9]{4}"), code);
        Player p = new Player(code);
        p.waitFor("time passes", s -> s.get("seconds").asLong() > 10 && s.get("speed").asInt() == 1);
        assertEquals(4 + 5 * Room.POPULATION, p.bytes);
    }

    @Test void clicksReachTheGame() throws Exception {
        Player p = new Player(newGame());
        p.send("{\"type\":\"use\",\"tool\":\"POLICE\",\"x\":4500,\"y\":3500}");
        JsonNode s = p.waitFor("police arrive", n -> n.get("squads").size() == 1);
        assertTrue(s.get("budget").asInt() < Game.START_BUDGET);
    }

    @Test void nonsenseIsIgnored() throws Exception {
        Player p = new Player(newGame());
        for (String bad : new String[]{"hello", "null", "{\"type\":\"nuke\"}", "{\"type\":\"use\"}", "{\"type\":\"speed\",\"index\":99}", "{\"type\":\"new\"}"}) p.send(bad);
        p.send("{\"type\":\"use\",\"tool\":\"SIREN\",\"x\":4500,\"y\":3500}");
        p.waitFor("still playing", s -> s.get("sirens").size() == 1);
    }

    @Test void friendsWithTheSameCodeShareAGameAndOthersDoNot() throws Exception {
        String code = newGame();
        Player me = new Player(code), friend = new Player(code.toLowerCase()), stranger = new Player(newGame());
        me.send("{\"type\":\"use\",\"tool\":\"SIREN\",\"x\":4500,\"y\":3500}");
        JsonNode seen = friend.waitFor("the siren", s -> s.get("sirens").size() == 1);
        assertEquals(2, seen.get("players").asInt());
        long now = stranger.waitFor("anything", s -> true).get("seconds").asLong();
        JsonNode other = stranger.waitFor("a bit later", s -> s.get("seconds").asLong() > now + 30);
        assertEquals(0, other.get("sirens").size());
        assertEquals(1, other.get("players").asInt());
    }

    @Test void losingTheConnectionDoesNotLoseTheGame() throws Exception {
        String code = newGame();
        Player before = new Player(code);
        before.send("{\"type\":\"use\",\"tool\":\"BARRICADE\",\"x\":4500,\"y\":3500}");
        before.waitFor("the barricade", s -> s.get("barricades").size() == 1);
        before.session.close();
        Thread.sleep(500);
        rooms.closeAbandoned(Instant.now().minusSeconds(60));  // it was left a moment ago, so it stays
        JsonNode s = new Player(code).waitFor("the same game", n -> true);
        assertEquals(1, s.get("barricades").size());
    }

    @Test void abandonedGamesAreDeleted() throws Exception {
        String empty = newGame(), played = newGame();
        Player p = new Player(played);
        p.waitFor("in the game", s -> true);
        rooms.closeAbandoned(Instant.now().plusSeconds(1));
        assertTrue(rooms.find(empty).isEmpty());
        assertTrue(rooms.find(played).isPresent(), "someone is still playing");
    }

    @Test void anUnknownCodeIsRefused() throws Exception {
        assertEquals(4404, new Player("NOPE").closed.get(5, TimeUnit.SECONDS).getCode());
    }

    /** What the server sees when it is online: https ends at a proxy, which passes plain http on to us. */
    @Test void worksBehindAnHttpsProxyButNotFromAnotherWebsite() throws Exception {
        String code = newGame();
        assertEquals(101, handshake(code, "https://zombies.example.com"));
        assertEquals(403, handshake(code, "https://evil.example.com"));
    }

    int handshake(String code, String origin) throws Exception {
        try (Socket s = new Socket("localhost", port)) {
            s.getOutputStream().write(("GET /game?code=" + code + " HTTP/1.1\r\nHost: zombies.example.com\r\nX-Forwarded-Proto: https\r\n"
                + "X-Forwarded-For: 203.0.113.7\r\nOrigin: " + origin + "\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n"
                + "Sec-WebSocket-Version: 13\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n").getBytes());
            return Integer.parseInt(new String(s.getInputStream().readNBytes(12)).substring(9));  // "HTTP/1.1 101"
        }
    }

    @Test void aFullServerSaysSo() {
        for (int i = 0; i < 3; i++) newGame();
        ResponseEntity<String> answer = http.postForEntity("/games", Map.of("difficulty", "HARD"), String.class);
        assertEquals(503, answer.getStatusCode().value());
        assertEquals(400, http.postForEntity("/games", Map.of("difficulty", "EASY"), String.class).getStatusCode().value());
    }
}
