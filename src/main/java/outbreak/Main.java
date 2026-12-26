package outbreak;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Runs the world and shows it at http://localhost:8080. Temporary: Spring Boot takes over later. */
public class Main {
    static final int PORT = 8080;
    static final int POPULATION = 15_000;
    static final int FRAMES_PER_SECOND = 10;  // how often the browser gets new positions
    static final int TICKS_PER_FRAME = 3;     // 3 x 10 = 30 city seconds per real second

    // The simulation thread writes this, web threads read it. The array is never touched again
    // after it is stored here, and volatile makes sure readers always see the newest one.
    static volatile byte[] latest;

    // Clicks arrive on web threads, but only the simulation thread may change the world.
    // So clicks wait here, and the simulation runs them between two ticks.
    static final Queue<Runnable> commands = new ConcurrentLinkedQueue<>();

    public static void main(String[] args) throws IOException {
        World world = new World(new City(CityLoader.load()), POPULATION, new Random());
        latest = encode(world, 0);

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.createContext("/people", x -> send(x, "application/octet-stream", latest));
        server.createContext("/infect", x -> infect(x, world));
        Map.of("/", "/web/index.html", "/streets.json", "/streets.json", "/water.json", "/web/water.json")
           .forEach((url, file) -> server.createContext(url, x -> sendFile(x, url, file)));
        server.start();

        Executors.newSingleThreadScheduledExecutor().scheduleAtFixedRate(() -> {
            try {
                for (Runnable c; (c = commands.poll()) != null; ) c.run();
                long start = System.nanoTime();
                for (int i = 0; i < TICKS_PER_FRAME; i++) world.step();
                double msPerTick = (System.nanoTime() - start) / 1e6 / TICKS_PER_FRAME;
                latest = encode(world, msPerTick);
            } catch (RuntimeException e) {
                e.printStackTrace();  // without this the scheduler would stop silently
                throw e;
            }
        }, 0, 1000 / FRAMES_PER_SECOND, TimeUnit.MILLISECONDS);
        System.out.println("Open http://localhost:" + PORT);
    }

    /** Raw 4-byte floats: seconds, msPerTick, then x, y and look of every person. The browser reads it as a Float32Array. */
    static byte[] encode(World world, double msPerTick) {
        ByteBuffer out = ByteBuffer.allocate(4 * (2 + 3 * world.people().size())).order(ByteOrder.LITTLE_ENDIAN);
        out.putFloat(world.seconds()).putFloat((float) msPerTick);
        for (Person p : world.people()) {
            Point at = p.position(world.city());
            out.putFloat((float) at.x()).putFloat((float) at.y()).putFloat(look(p));
        }
        return out.array();
    }

    /** Which colour the browser should use. The numbers match LOOKS in index.html. */
    static int look(Person p) {
        return switch (p.state()) {
            case HEALTHY -> switch (p.reaction()) {
                case CALM -> 0;
                case HIDING -> 1;
                case FROZEN -> 2;
                case RUNNING -> 3;
            };
            case BITTEN -> 4;
            case ZOMBIE -> 5;
        };
    }

    /** POST /infect with the body "x,y" in metres. */
    static void infect(HttpExchange exchange, World world) throws IOException {
        int status = 204;
        if (!exchange.getRequestMethod().equals("POST")) {
            status = 405;
        } else {
            try {
                String[] xy = new String(exchange.getRequestBody().readNBytes(100)).split(",");
                double x = Double.parseDouble(xy[0]), y = Double.parseDouble(xy[1]);
                commands.add(() -> world.infectNearest(x, y));
            } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
                status = 400;
            }
        }
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }

    static void sendFile(HttpExchange x, String url, String file) throws IOException {
        if (!x.getRequestURI().getPath().equals(url)) {
            x.sendResponseHeaders(404, -1);
            x.close();
            return;
        }
        try (InputStream in = Main.class.getResourceAsStream(file)) {
            send(x, file.endsWith(".html") ? "text/html; charset=utf-8" : "application/json", in.readAllBytes());
        }
    }

    static void send(HttpExchange x, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type);
        x.sendResponseHeaders(200, body.length);
        x.getResponseBody().write(body);
        x.close();
    }
}
