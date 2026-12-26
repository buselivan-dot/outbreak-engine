package outbreak;

import java.util.function.IntUnaryOperator;
import java.util.random.RandomGenerator;

/** Someone walking the streets, alive or not: on an edge, t metres from its junction a. */
public class Person {
    static final double NOTICE = 60;      // metres along the streets: a zombie this close causes panic
    static final double SAFE = 150;       // and this far away you calm down
    static final double SPRINT = 2.5;     // times faster than walking
    static final int STAMINA = 90;        // seconds of sprinting
    static final int MIN_FREEZE = 5, MAX_FREEZE = 25;        // seconds
    static final int MIN_HIDE = 3600, MAX_HIDE = 4 * 3600;   // seconds until the food runs out

    private int edge;
    private double t;
    private int direction;       // +1 walks from a to b, -1 walks from b to a
    private final double speed;  // metres per second, while healthy
    private State state = State.HEALTHY;
    private long turnsAt;        // the second a bitten person becomes a zombie

    private final Nature nature;
    private Reaction reaction = Reaction.CALM;
    private long reactsUntil;    // when hiding or freezing ends
    private double stamina = STAMINA;
    private DistanceField wayOut;  // set once this person decided to follow an evacuation order
    private long rotsAt = Long.MAX_VALUE;  // the second a zombie falls apart

    private static final int STAY = -1;  // chooseEdge can return this instead of a street

    public Person(int edge, double t, int direction, double speed) {
        this(edge, t, direction, speed, Nature.RUNNER);
    }

    public Person(int edge, double t, int direction, double speed, Nature nature) {
        this.edge = edge;
        this.t = t;
        this.direction = direction;
        this.speed = speed;
        this.nature = nature;
    }

    /** One tick in the life of a healthy person: look around, decide, then move or stay. */
    public void live(DistanceField toZombies, City city, RandomGenerator random, long now) {
        double danger = toZombies.distanceFrom(edge, t);
        switch (reaction) {
            case CALM -> { if (danger < NOTICE) panic(random, now); }
            case RUNNING -> { if (danger > SAFE) reaction = Reaction.CALM; }
            case FROZEN -> { if (now >= reactsUntil) reaction = Reaction.RUNNING; }
            case HIDING -> { if (now >= reactsUntil) reaction = Reaction.RUNNING; }  // out of food, make a run for it
        }
        switch (reaction) {
            case CALM -> {
                stamina = Math.min(STAMINA, stamina + 0.5);
                if (wayOut == null) wander(city, random);
                else follow(wayOut, city, random);
            }
            case RUNNING -> {
                stamina = Math.max(0, stamina - 1);
                flee(toZombies, city, random);
            }
            case HIDING, FROZEN -> { }  // stays where they are
        }
    }

    private void panic(RandomGenerator random, long now) {
        switch (nature) {
            case RUNNER -> reaction = Reaction.RUNNING;
            case HIDER -> {
                reaction = Reaction.HIDING;
                reactsUntil = now + random.nextInt(MIN_HIDE, MAX_HIDE);
            }
            case FREEZER -> {
                reaction = Reaction.FROZEN;
                reactsUntil = now + random.nextInt(MIN_FREEZE, MAX_FREEZE);
            }
        }
    }

    /** The opposite of follow: turn away from the nearest zombie, and at junctions pick the safest street. */
    private void flee(DistanceField toZombies, City city, RandomGenerator random) {
        int towards = toZombies.directionFrom(edge, t);
        if (towards != 0) direction = -towards;
        walk(city, currentSpeed(), junction -> leavesAt(city, junction) ? STAY : safestEdge(toZombies, city, junction, random));
    }

    private int safestEdge(DistanceField toZombies, City city, int junction, RandomGenerator random) {
        int best = edge;  // back where we came from, only if there is nothing else
        double bestDistance = -1;
        int equallyGood = 0;
        for (int i = 0; i < city.degree(junction); i++) {
            int candidate = city.edgeAt(junction, i);
            if (candidate == toZombies.next(junction) || !city.isOpen(candidate)) continue;
            double distance = toZombies.distance(city.otherEnd(candidate, junction));
            if (distance > bestDistance) {
                best = candidate;
                bestDistance = distance;
                equallyGood = 1;
            } else if (distance == bestDistance && random.nextInt(++equallyGood) == 0) {
                best = candidate;  // several streets have no zombie in range: each gets the same chance
            }
        }
        return best;
    }

    /** One tick = one second of wandering around. */
    public void wander(City city, RandomGenerator random) {
        walk(city, currentSpeed(), junction -> randomEdge(city, junction, random));
    }

    /** One tick of walking towards the nearest target, or wandering if there is none in range. */
    public void follow(DistanceField field, City city, RandomGenerator random) {
        int towards = field.directionFrom(edge, t);
        if (towards != 0) direction = towards;
        walk(city, currentSpeed(), junction -> {
            if (leavesAt(city, junction)) return STAY;
            int next = field.next(junction);
            return next >= 0 && city.isOpen(next) ? next : randomEdge(city, junction, random);
        });
    }

    /** Healthy people who run or evacuate are safe once they reach the edge of the city. */
    private boolean leavesAt(City city, int junction) {
        if (state != State.HEALTHY || !city.isExit(junction)) return false;
        state = State.ESCAPED;
        return true;
    }

    /** One tick of a zombie: towards the target, clawing at any barricade in the way. */
    public void hunt(DistanceField target, City city, RandomGenerator random, Infection infection) {
        int towards = target.directionFrom(edge, t);
        if (towards != 0) direction = towards;
        double pace = speed * infection.speed();
        walk(city, target.reaches(city.street(edge).a()) ? pace : pace * 0.6, junction -> {
            int next = target.next(junction);
            if (next < 0) return randomEdge(city, junction, random);
            if (next == edge || city.isOpen(next)) return next;
            if (city.isDestroyed(next)) return infection.crossesRiver() ? next : randomEdge(city, junction, random);
            city.hitBarricade(next, infection.barricadeDamage());
            return STAY;
        });
    }

    /** An evacuation order. People who are hiding won't open the door. */
    public void evacuate(DistanceField wayOut) {
        if (state == State.HEALTHY && reaction != Reaction.HIDING) this.wayOut = wayOut;
    }

    public boolean isLeaving() { return wayOut != null; }

    public void die() { state = State.DEAD; }

    /** Moves along the street. At each junction, chooseEdge decides where to go next. */
    private void walk(City city, double metres, IntUnaryOperator chooseEdge) {
        t += direction * metres;

        // A loop, not an if: one step can cross several very short streets.
        while (t < 0 || t > city.length(edge)) {
            Street street = city.street(edge);
            int junction = t < 0 ? street.a() : street.b();
            double leftover = t < 0 ? -t : t - city.length(edge);

            int chosen = chooseEdge.applyAsInt(junction);
            if (chosen == STAY) {
                t = t < 0 ? 0 : city.length(edge);
                return;
            }
            edge = chosen;

            // Enter the new street from whichever end this junction is.
            boolean fromStart = city.street(edge).a() == junction;
            direction = fromStart ? 1 : -1;
            t = fromStart ? leftover : city.length(edge) - leftover;
        }
    }

    // No default branch on purpose: add a new State and this stops compiling until you handle it.
    private double currentSpeed() {
        return switch (state) {
            case HEALTHY -> reaction == Reaction.RUNNING && stamina > 0 ? speed * SPRINT : speed;
            case BITTEN, ZOMBIE -> speed;
            case DEAD, ESCAPED -> 0;
        };
    }

    public void bite(long turnsAt) { bite(turnsAt, Long.MAX_VALUE); }

    public void bite(long turnsAt, long rotsAt) {
        if (state != State.HEALTHY) return;
        this.rotsAt = rotsAt;
        state = State.BITTEN;
        reaction = Reaction.CALM;
        this.turnsAt = turnsAt;
    }

    public void turnIfDue(long now) {
        if (state == State.BITTEN && now >= turnsAt) state = State.ZOMBIE;
    }

    public void rotIfDue(long now) { if (state == State.ZOMBIE && now >= rotsAt) die(); }

    public State state() { return state; }

    public Reaction reaction() { return reaction; }

    /** A random open street, but never the one we came from, unless there is no other. */
    private int randomEdge(City city, int junction, RandomGenerator random) {
        int picked = edge, options = 0;
        for (int i = 0; i < city.degree(junction); i++) {
            int candidate = city.edgeAt(junction, i);
            if (candidate == edge || !city.isOpen(candidate)) continue;
            // Keep the 2nd option with chance 1/2, the 3rd with 1/3...: in the end all are equally likely.
            if (random.nextInt(++options) == 0) picked = candidate;
        }
        return picked;
    }

    public int edge() { return edge; }

    public double t() { return t; }

    public Point position(City city) { return city.pointAt(edge, t); }
}
