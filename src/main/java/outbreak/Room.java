package outbreak;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One game and everyone who has it open. The code is how people find it.
 * Rooms calls frame() 10 times a second, and never twice at once for the same room. Only that call
 * touches the game, everyone else leaves a message in the inbox.
 */
public class Room {
    static final int POPULATION = 15_000;
    static final List<Integer> SPEEDS = List.of(0, 3, 8);  // ticks per frame: pause, normal, fast
    private static final Logger log = LoggerFactory.getLogger(Room.class);

    private final String code;
    private final List<Street> streets;
    private final ObjectMapper json;
    private final Queue<ClientMessage> inbox = new ArrayBlockingQueue<>(20);
    private final Set<Viewer> viewers = ConcurrentHashMap.newKeySet();

    // Only frame() uses these (and the constructor, before the first frame).
    private Game game;
    private int ticksPerFrame;
    private int viewersShown;

    private volatile Frame latest;  // written by frame(), read by whoever joins

    // join, leave and closeIfAbandoned are synchronized, so nobody can enter a room while it is being closed.
    private Instant emptySince = Instant.now();
    private boolean closed;

    Room(String code, List<Street> streets, Difficulty difficulty, ObjectMapper json) throws JsonProcessingException {
        this.code = code;
        this.streets = streets;
        this.json = json;
        startGame(difficulty);
        latest = picture(0);
    }

    public String code() { return code; }

    // ---- called from web threads ----

    /** Nobody clicks 20 times in a tenth of a second, so when the inbox is full the rest is dropped. */
    public void submit(ClientMessage message) { inbox.offer(message); }

    /** False if the room was closed a moment ago. */
    public synchronized boolean join(Viewer viewer) {
        if (closed) return false;
        viewers.add(viewer);
        viewer.show(latest);  // a paused game sends nothing new, so show where we are
        return true;
    }

    public synchronized void leave(Viewer viewer) {
        if (viewers.remove(viewer) && viewers.isEmpty()) emptySince = Instant.now();
    }

    /** Closes the room if nobody has had it open since the given moment. */
    synchronized boolean closeIfAbandoned(Instant limit) {
        if (viewers.isEmpty() && emptySince.isBefore(limit)) closed = true;
        return closed;
    }

    // ---- the game ----

    void frame() {
        try {
            boolean changed = viewers.size() != viewersShown;
            for (ClientMessage m; (m = inbox.poll()) != null; changed = true) handle(m);

            int ticks = viewers.isEmpty() ? 0 : ticksPerFrame;  // nobody is watching: the game waits for you
            if (ticks == 0 && !changed) return;

            long start = System.nanoTime();
            for (int i = 0; i < ticks; i++) game.step();
            latest = picture((System.nanoTime() - start) / 1e6 / Math.max(1, ticks));
            for (Viewer v : viewers) v.show(latest);
        } catch (Exception e) {
            log.error("Game {} failed in this frame", code, e);  // an exception that escapes would stop this room forever
        }
    }

    private void handle(ClientMessage message) {
        if (message instanceof ClientMessage.Use u) {
            if (u.tool() != null) game.execute(new Command(u.tool(), u.x(), u.y()));
        } else if (message instanceof ClientMessage.Speed s) {
            if (s.index() >= 0 && s.index() < SPEEDS.size()) ticksPerFrame = SPEEDS.get(s.index());
        } else if (message instanceof ClientMessage.NewGame n) {
            if (n.difficulty() != null) startGame(n.difficulty());
        }
    }

    private void startGame(Difficulty difficulty) {
        game = new Game(streets, POPULATION, difficulty, new Random());
        ticksPerFrame = SPEEDS.get(1);
    }

    private Frame picture(double msPerTick) throws JsonProcessingException {
        viewersShown = viewers.size();
        return new Frame(GameView.people(game),
            json.writeValueAsString(GameView.status(game, SPEEDS.indexOf(ticksPerFrame), viewersShown, msPerTick)));
    }
}
