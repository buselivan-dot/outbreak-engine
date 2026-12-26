package outbreak;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/** The whole simulation: the city, everyone in it, and the clock. Knows nothing about the web. */
public class World {
    static final double BITE_RADIUS = 5;            // metres
    static final double BITE_CHANCE = 0.05;         // per second, for each zombie in reach
    static final int MAX_BITERS = 5;                // more than this can't get to you at once
    static final double BREAK_IN_CHANCE = 0.0005;   // the same, but for someone hiding indoors
    static final double SMELL_RANGE = 300;          // metres along the streets
    static final int FIELD_REFRESH = 5;             // seconds between updates of who is where
    static final int MIN_INCUBATION = 90, MAX_INCUBATION = 690;  // seconds from bite to zombie

    private final City city;
    private final RandomGenerator random;
    private final List<Person> people = new ArrayList<>();
    private final ZombieGrid zombies;
    private final DistanceField toPeople, toZombies;
    private long seconds;

    public World(City city, int population, RandomGenerator random) {
        this.city = city;
        this.random = random;
        this.zombies = new ZombieGrid(city);
        this.toPeople = new DistanceField(city, SMELL_RANGE);
        this.toZombies = new DistanceField(city, Person.SAFE);
        spawn(population);
    }

    /** One tick = one second in the city. */
    public void step() {
        seconds++;
        if (seconds % FIELD_REFRESH == 0) refreshFields();
        for (Person p : people) {
            switch (p.state()) {
                case HEALTHY -> p.live(toZombies, city, random, seconds);
                case BITTEN -> p.wander(city, random);
                case ZOMBIE -> p.follow(toPeople, city, random);
            }
        }
        spreadInfection();
    }

    private void refreshFields() {
        if (people.stream().noneMatch(p -> p.state() == State.ZOMBIE)) return;  // nobody to run from
        toPeople.clear();
        toZombies.clear();
        for (Person p : people) {
            if (p.state() == State.ZOMBIE) toZombies.addTarget(p.edge(), p.t());
            else if (p.state() == State.HEALTHY && p.reaction() != Reaction.HIDING) toPeople.addTarget(p.edge(), p.t());
        }
        toPeople.spread();
        toZombies.spread();
    }

    private void spreadInfection() {
        // First put every zombie into the grid, then let everyone look around.
        zombies.clear();
        boolean any = false;
        for (Person p : people) {
            p.turnIfDue(seconds);
            if (p.state() == State.ZOMBIE) {
                zombies.add(p.position(city));
                any = true;
            }
        }
        if (!any) return;

        for (Person p : people) {
            if (p.state() != State.HEALTHY) continue;
            int near = Math.min(MAX_BITERS, zombies.countNear(p.position(city), BITE_RADIUS));
            double chance = p.reaction() == Reaction.HIDING ? BREAK_IN_CHANCE : BITE_CHANCE;
            if (near > 0 && random.nextDouble() < near * chance) {
                p.bite(seconds + random.nextInt(MIN_INCUBATION, MAX_INCUBATION));
            }
        }
    }

    /** Patient zero: the healthy person closest to this spot turns on the next tick. */
    public void infectNearest(double x, double y) {
        Person closest = null;
        double best = Double.MAX_VALUE;
        for (Person p : people) {
            if (p.state() != State.HEALTHY) continue;
            Point at = p.position(city);
            double distance = Math.hypot(at.x() - x, at.y() - y);
            if (distance < best) { best = distance; closest = p; }
        }
        if (closest != null) closest.bite(seconds);
    }

    public long count(State state) { return people.stream().filter(p -> p.state() == state).count(); }

    public long count(Reaction reaction) {
        return people.stream().filter(p -> p.state() == State.HEALTHY && p.reaction() == reaction).count();
    }

    /**
     * Spreads people evenly per metre of street, so a 200 m street gets about 20x more than a 10 m one.
     * Imagine all streets laid end to end: pick a random metre on that line, then find whose it is.
     */
    private void spawn(int population) {
        double[] endsAt = new double[city.edgeCount()];
        double total = 0;
        for (int e = 0; e < endsAt.length; e++) endsAt[e] = total += city.length(e);

        for (int i = 0; i < population; i++) {
            int edge = firstAbove(endsAt, random.nextDouble() * total);
            double t = random.nextDouble() * city.length(edge);
            int direction = random.nextBoolean() ? 1 : -1;
            double speed = 0.8 + random.nextDouble() * 0.8;  // slow walk to brisk walk, in m/s
            people.add(new Person(edge, t, direction, speed, randomNature()));
        }
    }

    private Nature randomNature() {
        double r = random.nextDouble();
        return r < 0.6 ? Nature.RUNNER : r < 0.85 ? Nature.HIDER : Nature.FREEZER;  // 60 / 25 / 15 %
    }

    /** Binary search: the first position whose value is above the target. */
    private static int firstAbove(double[] sorted, double target) {
        int low = 0, high = sorted.length - 1;
        while (low < high) {
            int middle = (low + high) / 2;
            if (sorted[middle] <= target) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    public City city() { return city; }

    public List<Person> people() { return Collections.unmodifiableList(people); }

    public long seconds() { return seconds; }
}
