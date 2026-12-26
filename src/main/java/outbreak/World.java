package outbreak;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/** The whole simulation: the city, everyone in it, and the clock. Knows nothing about the web. */
public class World {
    static final double BITE_RADIUS = 5;            // metres
    static final double BITE_CHANCE = 0.03;         // per second, for each zombie in reach
    static final int MAX_BITERS = 5;                // more than this can't get to you at once
    static final double BREAK_IN_CHANCE = 0.0005;   // the same, but for someone hiding indoors
    static final double SMELL_RANGE = 300;          // metres along the streets
    static final int FIELD_REFRESH = 5;             // seconds between updates of who is where
    static final double DISTRACTED_RANGE = 40;      // a zombie this close to someone ignores all noise
    static final double BARRICADE_DETOUR = 250;     // zombies walk this much further to avoid a barricade
    static final int MIN_ROT = 4 * 3600, MAX_ROT = 7 * 3600;    // seconds until a zombie falls apart
    static final double EVACUATION_RADIUS = 600, OBEDIENCE = 0.8;
    static final double GUNFIRE = 450, EXPLOSION = 1500, HAMMERING = 200, CONVOY = 300;  // how loud, in metres
    static final int MIN_INCUBATION = 300, MAX_INCUBATION = 1500;  // seconds from bite to zombie

    private final City city;
    private final RandomGenerator random;
    private final List<Person> people = new ArrayList<>();
    private final ZombieGrid zombies;
    private final DistanceField toPeople, toZombies, toNoise, toExit;
    private final Infection infection = new Infection();
    private final List<Squad> squads = new ArrayList<>();
    private final List<Barricade> barricades = new ArrayList<>();
    private final List<Bridge> blownBridges = new ArrayList<>();
    private final List<Noise> noises = new ArrayList<>();
    private Consumer<String> news = message -> { };
    private long seconds;

    public World(City city, int population, RandomGenerator random) {
        this.city = city;
        this.random = random;
        this.zombies = new ZombieGrid(city);
        this.toPeople = new DistanceField(city, SMELL_RANGE);
        this.toZombies = new DistanceField(city, Person.SAFE);
        this.toNoise = new DistanceField(city, EXPLOSION);
        this.toExit = new DistanceField(city, Double.MAX_VALUE);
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
                case ZOMBIE -> p.hunt(targetOf(p), city, random, infection);
                case DEAD, ESCAPED -> { }
            }
        }
        spreadInfection();
        infection.forget();
    }

    /** Zombies walk towards noise, unless someone tasty is right next to them. */
    private DistanceField targetOf(Person zombie) {
        boolean hears = toNoise.reaches(city.street(zombie.edge()).a());
        return hears && toPeople.distanceFrom(zombie.edge(), zombie.t()) > DISTRACTED_RANGE ? toNoise : toPeople;
    }

    private double zombieDetour(int edge) {
        if (city.isOpen(edge)) return 0;
        if (city.isDestroyed(edge)) return infection.crossesRiver() ? BARRICADE_DETOUR : Double.POSITIVE_INFINITY;
        return BARRICADE_DETOUR;
    }

    private void refreshFields() {
        dropFallenBarricades();
        noises.removeIf(n -> n.until() <= seconds);
        toNoise.clear();
        for (Noise n : noises) toNoise.addTargetAt(n.junction(), EXPLOSION - n.loudness());
        if (!noises.isEmpty()) toNoise.spread(this::zombieDetour);
        if (people.stream().noneMatch(p -> p.state() == State.ZOMBIE)) return;  // nobody to run from
        toPeople.clear();
        toZombies.clear();
        for (Person p : people) {
            if (p.state() == State.ZOMBIE) toZombies.addTarget(p.edge(), p.t());
            else if (p.state() == State.HEALTHY && p.reaction() != Reaction.HIDING) toPeople.addTarget(p.edge(), p.t());
        }
        for (Squad s : squads) toPeople.addTarget(s.edge, s.t);
        toPeople.spread(this::zombieDetour);
        toZombies.spread();
    }

    private void spreadInfection() {
        // First put every zombie into the grid, then let everyone look around.
        zombies.clear();
        List<Person> hunters = new ArrayList<>();
        List<Point> spots = new ArrayList<>();
        for (Person p : people) {
            p.turnIfDue(seconds);
            p.rotIfDue(seconds);
            if (p.state() == State.ZOMBIE) {
                hunters.add(p);
                spots.add(p.position(city));
                zombies.add(spots.get(spots.size() - 1));
            }
        }
        if (hunters.isEmpty()) return;
        for (Squad s : squads) fight(s, hunters, spots);
        squads.removeIf(Squad::isGone);

        for (Person p : people) {
            if (p.state() != State.HEALTHY) continue;
            int near = Math.min(MAX_BITERS, zombies.countNear(p.position(city), BITE_RADIUS));
            double chance = p.reaction() == Reaction.HIDING ? BREAK_IN_CHANCE : BITE_CHANCE;
            if (near > 0 && random.nextDouble() < near * chance) {
                p.bite(seconds + random.nextInt(MIN_INCUBATION, MAX_INCUBATION), seconds + random.nextInt(MIN_ROT, MAX_ROT));
            }
        }
    }

    private void fight(Squad squad, List<Person> hunters, List<Point> spots) {
        List<Person> targets = new ArrayList<>();
        for (int i = 0; i < hunters.size(); i++) {
            double distance = Math.hypot(spots.get(i).x() - squad.at.x(), spots.get(i).y() - squad.at.y());
            if (distance <= Squad.RANGE && hunters.get(i).state() == State.ZOMBIE) targets.add(hunters.get(i));
        }
        if (targets.isEmpty()) return;

        int shots = Math.min(squad.ammo, (squad.officers + 1) / 2);  // each officer fires every other second
        squad.ammo -= shots;
        for (int i = 0; i < shots && !targets.isEmpty(); i++) {
            if (random.nextDouble() < infection.hitChance()) targets.remove(random.nextInt(targets.size())).die();
        }
        if (seconds % 30 == 0) makeNoise(squad.edge, GUNFIRE, 60, false);

        int close = Math.min(MAX_BITERS, zombies.countNear(squad.at, BITE_RADIUS));
        if (random.nextDouble() < close * BITE_CHANCE) squad.officers--;
        if (squad.isGone()) {
            String street = city.street(squad.edge).name();
            news.accept(squad.officers <= 0 ? "Lost contact with the police on " + street : "Police on " + street + " ran out of ammo and left");
        }
    }

    // ---- what the crisis team can do. Each one returns false if it makes no sense there. ----

    public boolean sendPolice(double x, double y) {
        int edge = city.nearestEdge(x, y);
        double t = city.length(edge) / 2;
        squads.add(new Squad(edge, t, city.pointAt(edge, t)));
        news.accept("Police deployed on " + city.street(edge).name());
        return true;
    }

    public boolean startSiren(double x, double y) {
        int edge = city.nearestEdge(x, y);
        makeNoise(edge, infection.sirenLoudness(), 900, true);
        news.accept("Siren wailing on " + city.street(edge).name());
        return true;
    }

    public boolean buildBarricade(double x, double y) {
        int[] edges = IntStream.range(0, city.edgeCount())
            .filter(e -> city.isOpen(e) && city.distanceTo(e, x, y) <= Barricade.RADIUS).toArray();
        if (edges.length == 0) return false;
        for (int e : edges) city.barricade(e, Barricade.STRENGTH);
        barricades.add(new Barricade(x, y, edges));
        streetsChanged();
        int edge = city.nearestEdge(x, y);
        makeNoise(edge, HAMMERING, 30, false);
        news.accept("Barricade up on " + city.street(edge).name());
        return true;
    }

    public boolean blowBridge(double x, double y) {
        Bridge bridge = Bridge.nearest(x, y);
        if (blownBridges.contains(bridge) || bridge.distanceTo(x, y) > 500) return false;
        blownBridges.add(bridge);
        boolean[] gone = new boolean[city.edgeCount()];
        for (int e = 0; e < gone.length; e++) {
            Point middle = city.pointAt(e, city.length(e) / 2);
            gone[e] = city.street(e).overRiver() && Bridge.nearest(middle.x(), middle.y()) == bridge;
            if (gone[e]) city.destroy(e);
        }
        int lost = 0;
        for (Person p : people) {
            if (p.state().isGone() || !gone[p.edge()]) continue;
            if (p.state() == State.HEALTHY) lost++;
            p.die();
        }
        streetsChanged();
        makeNoise(city.nearestEdge(bridge.x, bridge.y), EXPLOSION, 180, false);
        news.accept(bridge.label + " is gone" + (lost > 0 ? ", " + lost + " people were still on it" : ""));
        return true;
    }

    public boolean evacuate(double x, double y) {
        streetsChanged();
        int leaving = 0;
        for (Person p : people) {
            if (p.state() != State.HEALTHY || p.isLeaving()) continue;
            Point at = p.position(city);
            if (Math.hypot(at.x() - x, at.y() - y) > EVACUATION_RADIUS || random.nextDouble() > OBEDIENCE) continue;
            p.evacuate(toExit);
            if (p.isLeaving()) leaving++;
        }
        if (leaving == 0) return false;
        int edge = city.nearestEdge(x, y);
        makeNoise(edge, CONVOY, 300, false);
        news.accept(leaving + " people are leaving the area around " + city.street(edge).name());
        return true;
    }

    private void makeNoise(int edge, double loudness, int duration, boolean siren) {
        int junction = city.street(edge).a();
        noises.removeIf(n -> n.junction() == junction && n.siren() == siren);  // the new one replaces it
        noises.add(new Noise(junction, loudness, seconds + duration, siren));
    }

    /** The way out has to be found again. The same field object is updated, so everyone leaving sees it. */
    private void streetsChanged() {
        toExit.clear();
        for (int n = 0; n < city.nodeCount(); n++) if (city.isExit(n)) toExit.addTargetAt(n, 0);
        toExit.spread();
    }

    private void dropFallenBarricades() {
        boolean fell = barricades.removeIf(b -> {
            if (Arrays.stream(b.edges()).noneMatch(city::isOpen)) return false;
            for (int e : b.edges()) city.openAgain(e);
            news.accept("The barricade on " + city.street(b.edges()[0]).name() + " has fallen");
            return true;
        });
        if (fell) streetsChanged();
    }

    /** Patient zero: the healthy person closest to this spot turns on the next tick. Returns their street. */
    public String infectNearest(double x, double y) {
        Person closest = null;
        double best = Double.MAX_VALUE;
        for (Person p : people) {
            if (p.state() != State.HEALTHY) continue;
            Point at = p.position(city);
            double distance = Math.hypot(at.x() - x, at.y() - y);
            if (distance < best) { best = distance; closest = p; }
        }
        if (closest == null) return "";
        closest.bite(seconds, seconds + MAX_ROT);
        return city.street(closest.edge()).name();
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

    public void onNews(Consumer<String> listener) { news = listener; }

    public Infection infection() { return infection; }

    public List<Squad> squads() { return squads; }

    public List<Barricade> barricades() { return barricades; }

    public List<Bridge> blownBridges() { return blownBridges; }

    public List<Noise> noises() { return noises; }

    public City city() { return city; }

    public List<Person> people() { return Collections.unmodifiableList(people); }

    public long seconds() { return seconds; }
}
