package outbreak;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** The rules on top of the simulation: money, news, and who wins. */
public class Game {
    static final int START_BUDGET = 100, MAX_BUDGET = 200;
    static final double INCOME = 3.0 / 60;  // per second, so 3 per city minute

    static final double GOAL = 0.5;  // save at least this share of the city to win

    public enum Result { RUNNING, WON, LOST }

    public record News(long seconds, String text) {}

    private final World world;
    private final List<News> news = new ArrayList<>();
    private double budget = START_BUDGET;
    private Result result = Result.RUNNING;

    public Game(List<Street> streets, int population, Difficulty difficulty, RandomGenerator random) {
        City city = new City(streets);  // a new one every game, because games blow up bridges
        city.openExits(60);
        world = new World(city, population, random);
        world.onNews(text -> news.add(new News(world.seconds(), text)));

        String street = "";
        for (int i = 0; i < difficulty.firstCases; i++) {  // spread over the whole city, so one squad can't end it
            Point at = world.people().get(random.nextInt(population)).position(city);
            street = world.infectNearest(at.x(), at.y());
        }
        news.add(new News(0, "Attacks reported all over the city, the first one on " + street));
    }

    public void step() {
        if (result != Result.RUNNING) return;
        world.step();
        budget = Math.min(MAX_BUDGET, budget + INCOME);
        boolean noneLeft = world.count(State.HEALTHY) == 0;
        boolean outbreakOver = world.count(State.ZOMBIE) + world.count(State.BITTEN) == 0;
        if (noneLeft || outbreakOver) result = saved() >= GOAL * world.people().size() ? Result.WON : Result.LOST;
    }

    /** Uses a tool. You only pay, and the infection only learns, if it actually did something. */
    public boolean execute(Command c) {
        if (result != Result.RUNNING || budget < c.tool().cost) return false;
        boolean worked = switch (c.tool()) {
            case POLICE -> world.sendPolice(c.x(), c.y());
            case SIREN -> world.startSiren(c.x(), c.y());
            case BARRICADE -> world.buildBarricade(c.x(), c.y());
            case BLOW_BRIDGE -> world.blowBridge(c.x(), c.y());
            case EVACUATE -> world.evacuate(c.x(), c.y());
        };
        if (!worked) return false;
        budget -= c.tool().cost;
        int before = world.infection().level(c.tool().teaches);
        world.infection().learn(c.tool().teaches);
        if (world.infection().level(c.tool().teaches) > before) news.add(new News(world.seconds(), lesson(c.tool().teaches)));
        return true;
    }

    private String lesson(Trait trait) {
        return switch (trait) {
            case TOUGH -> "The infection adapts: bullets do less damage";
            case WISE -> "The infection adapts: sirens fool fewer of them";
            case STRONG -> "The infection adapts: they tear barricades down faster";
            case FAST -> "The infection adapts: they walk faster";
            case SWIMMING -> world.infection().crossesRiver()
                ? "The infection adapts: they are walking along the riverbed"
                : "The infection adapts: they are wading into the Danube";
        };
    }

    /** People who are still healthy, in the city or out of it. */
    public long saved() { return world.count(State.HEALTHY) + world.count(State.ESCAPED); }

    public World world() { return world; }

    public double budget() { return budget; }

    public Result result() { return result; }

    public List<News> news() { return news; }
}
