package outbreak;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Runs one person and shows them at http://localhost:8080. Temporary: Spring Boot takes over later. */
public class Main {
    static final int PORT = 8080;
    static final int TICKS_PER_SECOND = 20;  // 20 city seconds per real second

    record Snapshot(double x, double y, String street, long seconds) {}

    // The simulation thread writes this, web threads read it. The record never changes after
    // it is created, and volatile makes sure readers always see the newest one.
    static volatile Snapshot latest;

    public static void main(String[] args) throws IOException {
        List<Street> streets = CityLoader.load();
        City city = new City(streets);
        Random random = new Random();
        Person person = new Person(startNear(streets, 4584, 3570), 0, 1, 1.4);

        long[] seconds = {0};
        Runnable tick = () -> {
            person.step(city, random);
            Point p = person.position(city);
            latest = new Snapshot(p.x(), p.y(), city.street(person.edge()).name(), ++seconds[0]);
        };
        tick.run();

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        ObjectMapper json = new ObjectMapper();
        server.createContext("/person", x -> send(x, "application/json", json.writeValueAsBytes(latest)));
        Map.of("/", "/web/index.html", "/streets.json", "/streets.json", "/water.json", "/web/water.json")
           .forEach((url, file) -> server.createContext(url, x -> sendFile(x, url, file)));
        server.start();

        Executors.newSingleThreadScheduledExecutor()
                 .scheduleAtFixedRate(tick, 0, 1000 / TICKS_PER_SECOND, TimeUnit.MILLISECONDS);
        System.out.println("Open http://localhost:" + PORT);
    }

    /** The street that starts closest to a spot on the map (in metres). */
    static int startNear(List<Street> streets, double x, double y) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int e = 0; e < streets.size(); e++) {
            Street s = streets.get(e);
            double d = Math.hypot(s.xs()[0] - x, s.ys()[0] - y);
            if (d < bestDistance) { bestDistance = d; best = e; }
        }
        return best;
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
