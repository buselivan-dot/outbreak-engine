package outbreak;

import java.util.random.RandomGenerator;

/** Someone walking the streets, alive or not: on an edge, t metres from its junction a. */
public class Person {
    private int edge;
    private double t;
    private int direction;       // +1 walks from a to b, -1 walks from b to a
    private final double speed;  // metres per second, while healthy
    private State state = State.HEALTHY;
    private long turnsAt;        // the second a bitten person becomes a zombie

    public Person(int edge, double t, int direction, double speed) {
        this.edge = edge;
        this.t = t;
        this.direction = direction;
        this.speed = speed;
    }

    /** One tick = one second. */
    public void step(City city, RandomGenerator random) {
        t += direction * currentSpeed();

        // A loop, not an if: one step can cross several very short streets.
        while (t < 0 || t > city.length(edge)) {
            Street street = city.street(edge);
            int junction = t < 0 ? street.a() : street.b();
            double leftover = t < 0 ? -t : t - city.length(edge);

            edge = nextEdge(city, junction, random);

            // Enter the new street from whichever end this junction is.
            boolean fromStart = city.street(edge).a() == junction;
            direction = fromStart ? 1 : -1;
            t = fromStart ? leftover : city.length(edge) - leftover;
        }
    }

    // No default branch on purpose: add a new State and this stops compiling until you handle it.
    private double currentSpeed() {
        return switch (state) {
            case HEALTHY, BITTEN -> speed;
            case ZOMBIE -> speed * 0.6;
        };
    }

    public void bite(long turnsAt) {
        if (state != State.HEALTHY) return;
        state = State.BITTEN;
        this.turnsAt = turnsAt;
    }

    public void turnIfDue(long now) {
        if (state == State.BITTEN && now >= turnsAt) state = State.ZOMBIE;
    }

    public State state() { return state; }

    /** A random street, but never the one we came from, unless it's a dead end. */
    private int nextEdge(City city, int junction, RandomGenerator random) {
        int options = city.degree(junction) - 1;
        if (options == 0) return edge;

        int pick = random.nextInt(options);
        for (int i = 0; ; i++) {
            int candidate = city.edgeAt(junction, i);
            if (candidate == edge) continue;
            if (pick-- == 0) return candidate;
        }
    }

    public int edge() { return edge; }

    public Point position(City city) { return city.pointAt(edge, t); }
}
