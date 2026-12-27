package outbreak;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** All the games on this server: opens them, finds them by code, keeps them running and cleans up. */
@Component
public class Rooms {
    static final int MS_PER_FRAME = 100;
    static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";  // no 0/O and 1/I, people mix them up
    static final int CODE_LENGTH = 4;
    private static final Logger log = LoggerFactory.getLogger(Rooms.class);

    private final ObjectMapper json;
    private final List<Street> streets = CityLoader.load();  // never changes, so all games share it
    private final int maxRooms;
    private final Duration keepEmpty;
    private final Map<String, Room> rooms = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    // Games run in parallel, one thread per CPU core. A single game never runs on two threads at once.
    private final ScheduledExecutorService threads = Executors.newScheduledThreadPool(Runtime.getRuntime().availableProcessors());

    public Rooms(ObjectMapper json, @Value("${game.max-rooms}") int maxRooms, @Value("${game.keep-empty}") Duration keepEmpty) throws IOException {
        this.json = json;
        this.maxRooms = maxRooms;
        this.keepEmpty = keepEmpty;
    }

    /** Empty if the server is full. */
    public synchronized Optional<Room> open(Difficulty difficulty) throws IOException {
        if (rooms.size() >= maxRooms) return Optional.empty();
        String code;
        do code = randomCode(); while (rooms.containsKey(code));
        Room room = new Room(code, streets, difficulty, json);
        rooms.put(code, room);
        threads.execute(() -> run(room));
        log.info("Opened game {}, {} running", code, rooms.size());
        return Optional.of(room);
    }

    /**
     * One frame, then plans the next one. If the server is too busy, a late game doesn't try to catch up,
     * it goes to the back of the line. So all games get a bit slower instead of a few freezing completely.
     */
    private void run(Room room) {
        long start = System.nanoTime();
        room.frame();
        if (!rooms.containsKey(room.code())) return;  // closed
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        threads.schedule(() -> run(room), Math.max(0, MS_PER_FRAME - took), TimeUnit.MILLISECONDS);
    }

    public Optional<Room> find(String code) {
        if (code == null) return Optional.empty();
        return Optional.ofNullable(rooms.get(code.trim().toUpperCase(Locale.ROOT)));
    }

    int count() { return rooms.size(); }

    @Scheduled(fixedRate = 60_000)
    void closeAbandoned() { closeAbandoned(Instant.now().minus(keepEmpty)); }

    void closeAbandoned(Instant limit) {
        rooms.values().removeIf(room -> {
            if (!room.closeIfAbandoned(limit)) return false;
            log.info("Closed game {}, nobody came back", room.code());
            return true;
        });
    }

    private String randomCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) code.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        return code.toString();
    }

    @PreDestroy void stop() { threads.shutdownNow(); }
}
