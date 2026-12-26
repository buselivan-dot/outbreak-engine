package outbreak;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps the game running and shows it to everyone who is watching.
 * Only the scheduler thread touches the game. Everyone else leaves a message in the inbox.
 */
@Component
public class GameLoop {
    static final int POPULATION = 15_000;
    static final int MS_PER_FRAME = 100;
    static final List<Integer> SPEEDS = List.of(0, 3, 8);  // ticks per frame: pause, normal, fast

    private final ObjectMapper json;
    private final List<Street> streets;
    private final Queue<ClientMessage> inbox = new ConcurrentLinkedQueue<>();
    private final Set<Viewer> viewers = ConcurrentHashMap.newKeySet();

    // Only the scheduler thread uses these (and the constructor, before it starts).
    private Game game;
    private int ticksPerFrame;

    private volatile Frame latest;  // written by the scheduler thread, read by whoever joins

    public GameLoop(ObjectMapper json) throws IOException {
        this.json = json;
        streets = CityLoader.load();
        startGame(Difficulty.NORMAL);
        ticksPerFrame = 0;  // wait until the player presses start
        latest = picture(0);
    }

    // ---- called from web threads ----

    public void submit(ClientMessage message) { inbox.add(message); }

    public void join(Viewer viewer) {
        viewers.add(viewer);
        viewer.show(latest);  // a paused game sends nothing new, so show where we are
    }

    public void leave(Viewer viewer) { viewers.remove(viewer); }

    // ---- the scheduler thread ----

    @Scheduled(fixedRate = MS_PER_FRAME)
    void frame() throws JsonProcessingException {
        boolean changed = false;
        for (ClientMessage m; (m = inbox.poll()) != null; changed = true) handle(m);

        int ticks = viewers.isEmpty() ? 0 : ticksPerFrame;  // nobody is watching: the game waits
        if (ticks == 0 && !changed) return;

        long start = System.nanoTime();
        for (int i = 0; i < ticks; i++) game.step();
        latest = picture((System.nanoTime() - start) / 1e6 / Math.max(1, ticks));
        for (Viewer v : viewers) v.show(latest);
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
        return new Frame(GameView.people(game), json.writeValueAsString(GameView.status(game, SPEEDS.indexOf(ticksPerFrame), msPerTick)));
    }
}
