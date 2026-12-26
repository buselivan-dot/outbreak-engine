package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GameTest {
    static List<Street> bratislava;

    @BeforeAll static void load() throws Exception { bratislava = CityLoader.load(); }

    static Game newGame() { return new Game(bratislava, 2000, Difficulty.NORMAL, new Random(1)); }

    @Test void infectionAdaptsToRepeatedTricksAndForgets() {
        Infection i = new Infection();
        double before = i.hitChance();
        i.learn(Trait.TOUGH);
        assertEquals(0, i.level(Trait.TOUGH), "the first time is free");
        i.learn(Trait.TOUGH);
        assertEquals(1, i.level(Trait.TOUGH));
        assertTrue(i.hitChance() < before);
        for (int s = 0; s < 2 * Infection.FORGET_SECONDS + 10; s++) i.forget();
        assertEquals(0, i.level(Trait.TOUGH));
        assertEquals(before, i.hitChance());
    }

    @Test void toolsCostMoneyAndTeachTheInfection() {
        Game g = newGame();
        assertTrue(g.execute(new Command(Tool.POLICE, 4500, 3500)));
        assertEquals(Game.START_BUDGET - Tool.POLICE.cost, g.budget(), 1e-9);
        assertEquals(1, g.world().infection().lessons(Trait.TOUGH), 1e-9);
        assertTrue(g.execute(new Command(Tool.POLICE, 4500, 3500)));
        assertFalse(g.execute(new Command(Tool.POLICE, 4500, 3500)), "no money left");
        assertEquals(2, g.world().squads().size());
    }

    @Test void aToolThatDoesNothingIsFree() {
        Game g = newGame();
        assertFalse(g.execute(new Command(Tool.BLOW_BRIDGE, 500, 500)), "there is no bridge there");
        assertEquals(Game.START_BUDGET, g.budget());
        assertEquals(0, g.world().infection().lessons(Trait.SWIMMING));
    }

    @Test void withoutBridgesPetrzalkaIsCutOff() {
        World w = newGame().world();
        assertTrue(reachesPetrzalka(w.city()));
        for (Bridge b : Bridge.values()) assertTrue(w.blowBridge(b.x, b.y));
        assertFalse(reachesPetrzalka(w.city()));
    }

    static boolean reachesPetrzalka(City city) {
        DistanceField f = new DistanceField(city, 1e9);
        f.addTargetAt(city.street(city.nearestEdge(4584, 3570)).a(), 0);  // the Old Town
        f.spread();
        return f.reaches(city.street(city.nearestEdge(4500, 6500)).a());
    }

    @Test void policeKillZombiesAndMakeNoise() {
        World w = new World(new City(bratislava), 300, new Random(2));
        Point p = w.people().get(0).position(w.city());
        w.infectNearest(p.x(), p.y());
        w.step();
        Person zombie = w.people().stream().filter(q -> q.state() == State.ZOMBIE).findFirst().orElseThrow();
        Point z = zombie.position(w.city());
        w.sendPolice(z.x(), z.y());
        for (int i = 0; i < 60 && zombie.state() == State.ZOMBIE; i++) w.step();
        assertEquals(State.DEAD, zombie.state());
    }

    @Test void barricadeStopsPeopleAndFallsWhenZombiesHitItEnough() {
        City c = new City(CityTest.TINY);
        c.barricade(1, 3);
        Person p = new Person(0, 9, 1, 2);
        p.wander(c, new Random(1));
        assertEquals(0, p.edge(), "the only way on is closed");
        DistanceField smell = new DistanceField(c, 1000);
        smell.addTarget(2, 5);
        smell.spread(e -> 0);
        Person zombie = new Person(0, 10, 1, 1);
        for (int i = 0; i < 10; i++) zombie.hunt(smell, c, new Random(1), new Infection());
        assertTrue(c.isOpen(1));
        assertEquals(1, zombie.edge());
    }

    @Test void evacuatedPeopleLeaveTheCity() {
        Game g = newGame();
        assertTrue(g.execute(new Command(Tool.EVACUATE, 700, 3000)));  // close to the western edge
        for (int i = 0; i < 2400; i++) g.step();
        assertTrue(g.world().count(State.ESCAPED) > 0);
        assertEquals(2000, java.util.Arrays.stream(State.values()).mapToLong(g.world()::count).sum(), "nobody disappears");
    }
}
