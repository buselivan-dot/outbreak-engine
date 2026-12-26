package outbreak;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Runs the game and shows it at http://localhost:8080. Temporary: Spring Boot takes over later.
 * Everything here is about threads, bytes and URLs. The rules live in Game and World.
 */
public class Main {
    static final int PORT = 8080;
    static final int POPULATION = 15_000;
    static final int FRAMES_PER_SECOND = 10;           // how often the browser gets new positions
    static final List<Integer> SPEEDS = List.of(0, 3, 8);  // ticks per frame: pause, normal, fast

    // The simulation thread writes these, web threads read them. Neither array is touched again
    // after it is stored here, and volatile makes sure readers always see the newest one.
    static volatile byte[] people, status;

    // Clicks arrive on web threads, but only the simulation thread may change the game.
    // So clicks wait here, and the simulation runs them between two ticks.
    static final Queue<Runnable> clicks = new ConcurrentLinkedQueue<>();

    static final ObjectMapper JSON = new ObjectMapper();

    // Only the simulation thread uses these.
    static List<Street> streets;
    static Game game;
    static int ticksPerFrame = SPEEDS.get(1);

    public static void main(String[] args) throws IOException {
        streets = CityLoader.load();
        newGame(Difficulty.NORMAL);
        ticksPerFrame = 0;  // wait until the player presses start
        publish(0);

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.createContext("/people", x -> send(x, "application/octet-stream", people));
        server.createContext("/status", x -> send(x, "application/json", status));
        onPost(server, "/command", body -> {
            Command c = JSON.readValue(body, Command.class);
            if (c.tool() == null) throw new IOException("no tool");
            return () -> game.execute(c);
        });
        onPost(server, "/speed", body -> {
            int index = JSON.readValue(body, Integer.class);
            if (index < 0 || index >= SPEEDS.size()) throw new IOException("no such speed");
            return () -> ticksPerFrame = SPEEDS.get(index);
        });
        onPost(server, "/new", body -> {
            Difficulty d = JSON.readValue(body, Difficulty.class);
            if (d == null) throw new IOException("no difficulty");
            return () -> newGame(d);
        });
        Map.of("/", "/web/index.html", "/style.css", "/web/style.css", "/art.js", "/web/art.js", "/game.js", "/web/game.js",
               "/streets.json", "/streets.json", "/water.json", "/web/water.json")
           .forEach((url, file) -> server.createContext(url, x -> sendFile(x, url, file)));
        server.start();

        Executors.newSingleThreadScheduledExecutor()
                 .scheduleAtFixedRate(Main::frame, 0, 1000 / FRAMES_PER_SECOND, TimeUnit.MILLISECONDS);
        System.out.println("Open http://localhost:" + PORT);
    }

    static void newGame(Difficulty difficulty) {
        game = new Game(streets, POPULATION, difficulty, new Random());
        ticksPerFrame = SPEEDS.get(1);
    }

    static void frame() {
        try {
            for (Runnable c; (c = clicks.poll()) != null; ) c.run();
            long start = System.nanoTime();
            for (int i = 0; i < ticksPerFrame; i++) game.step();
            publish((System.nanoTime() - start) / 1e6 / Math.max(1, ticksPerFrame));
        } catch (Exception e) {
            e.printStackTrace();  // an exception that escapes would stop the scheduler silently
        }
    }

    static void publish(double msPerTick) throws IOException {
        people = encodePeople();
        status = JSON.writeValueAsBytes(describeGame(msPerTick));
    }

    /** Raw 4-byte floats: seconds, then x, y and look of every person. The browser reads it as a Float32Array. */
    static byte[] encodePeople() {
        World world = game.world();
        ByteBuffer out = ByteBuffer.allocate(4 * (1 + 3 * world.people().size())).order(ByteOrder.LITTLE_ENDIAN);
        out.putFloat(world.seconds());
        for (Person p : world.people()) {
            Point at = p.position(world.city());
            out.putFloat((float) at.x()).putFloat((float) at.y()).putFloat(look(p));
        }
        return out.array();
    }

    /** Which colour the browser should use. The numbers match LOOKS in index.html, -1 is not drawn. */
    static int look(Person p) {
        return switch (p.state()) {
            case HEALTHY -> switch (p.reaction()) {
                case CALM -> p.isLeaving() ? 2 : 0;
                case HIDING -> 1;
                case FROZEN -> 3;
                case RUNNING -> 4;
            };
            case BITTEN -> 5;
            case ZOMBIE -> 6;
            case DEAD, ESCAPED -> -1;
        };
    }

    /** Everything except the people. It is small, so readable JSON is fine here. */
    static Map<String, Object> describeGame(double msPerTick) {
        World world = game.world();
        Infection infection = world.infection();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seconds", world.seconds());
        out.put("msPerTick", msPerTick);
        out.put("speed", SPEEDS.indexOf(ticksPerFrame));
        out.put("result", game.result());
        out.put("saved", game.saved());
        out.put("escaped", world.count(State.ESCAPED));
        out.put("budget", (int) game.budget());
        out.put("costs", Arrays.stream(Tool.values()).collect(LinkedHashMap::new, (m, t) -> m.put(t.name(), t.cost), Map::putAll));
        out.put("levels", Arrays.stream(Trait.values()).collect(LinkedHashMap::new, (m, t) -> m.put(t.name(), infection.level(t)), Map::putAll));
        out.put("crossesRiver", infection.crossesRiver());
        out.put("news", game.news().subList(Math.max(0, game.news().size() - 6), game.news().size()));
        out.put("squads", world.squads().stream().map(s -> Map.of("x", s.at.x(), "y", s.at.y(), "officers", s.officers, "ammo", s.ammo)).toList());
        out.put("barricades", world.barricades().stream().map(b -> new double[]{b.x(), b.y()}).toList());
        out.put("sirens", world.noises().stream().filter(Noise::siren).map(n -> junctionPosition(world, n.junction())).toList());
        List<Map<String, Object>> bridges = new ArrayList<>();
        for (Bridge b : Bridge.values()) bridges.add(Map.of("name", b.label, "x", b.x, "y", b.y, "gone", world.blownBridges().contains(b)));
        out.put("bridges", bridges);
        return out;
    }

    static double[] junctionPosition(World world, int junction) {
        int edge = world.city().edgeAt(junction, 0);
        Point p = world.city().pointAt(edge, world.city().street(edge).a() == junction ? 0 : world.city().length(edge));
        return new double[]{p.x(), p.y()};
    }

    /** Turns the body of a request into something the simulation thread can run later. */
    interface Reader { Runnable read(byte[] body) throws IOException; }

    static void onPost(HttpServer server, String url, Reader reader) {
        server.createContext(url, x -> {
            int code = 204;
            if (!x.getRequestMethod().equals("POST")) {
                code = 405;
            } else {
                try {
                    clicks.add(reader.read(x.getRequestBody().readNBytes(1000)));
                } catch (IOException e) {
                    code = 400;  // not something we understand
                }
            }
            x.sendResponseHeaders(code, -1);
            x.close();
        });
    }

    static void sendFile(HttpExchange x, String url, String file) throws IOException {
        if (!x.getRequestURI().getPath().equals(url)) {
            x.sendResponseHeaders(404, -1);
            x.close();
            return;
        }
        try (InputStream in = Main.class.getResourceAsStream(file)) {
            String type = switch (file.substring(file.lastIndexOf('.'))) {
                case ".html" -> "text/html; charset=utf-8";
                case ".css" -> "text/css; charset=utf-8";
                case ".js" -> "text/javascript; charset=utf-8";
                default -> "application/json";
            };
            send(x, type, in.readAllBytes());
        }
    }

    static void send(HttpExchange x, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.sendResponseHeaders(200, body.length);
        x.getResponseBody().write(body);
        x.close();
    }
}
