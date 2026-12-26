package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class InfectionTest {
    static final City TINY = new City(CityTest.TINY);

    @Test void healthyThenBittenThenZombie() {
        Person p = new Person(0, 5, 1, 1);
        assertEquals(State.HEALTHY, p.state());
        p.bite(100);
        assertEquals(State.BITTEN, p.state());
        p.turnIfDue(99);
        assertEquals(State.BITTEN, p.state());
        p.turnIfDue(100);
        assertEquals(State.ZOMBIE, p.state());
        p.bite(500);
        assertEquals(State.ZOMBIE, p.state(), "biting a zombie does nothing");
    }

    @Test void gridAgreesWithCheckingEveryone() {
        ZombieGrid grid = new ZombieGrid(TINY);  // the tiny city covers x -20..10, y -20..20
        Random random = new Random(3);
        for (int round = 0; round < 50; round++) {
            grid.clear();
            List<Point> all = new ArrayList<>();
            for (int i = 0; i < 40; i++) { all.add(anywhere(random)); grid.add(all.get(i)); }
            Point me = anywhere(random);
            long expected = all.stream().filter(z -> Math.hypot(z.x() - me.x(), z.y() - me.y()) <= 5).count();
            assertEquals(expected, grid.countNear(me, 5));
        }
    }

    static Point anywhere(Random r) { return new Point(-20 + r.nextDouble() * 30, -20 + r.nextDouble() * 40); }

    @Test void nobodyGetsSickWithoutAZombie() {
        World w = new World(TINY, 50, new Random(1));
        for (int i = 0; i < 2000; i++) w.step();
        assertEquals(50, w.count(State.HEALTHY));
    }

    @Test void oneZombieSpreadsAndNobodyDisappears() {
        World w = new World(TINY, 50, new Random(1));
        w.infectNearest(0, 0);
        w.step();
        assertEquals(1, w.count(State.ZOMBIE));
        for (int i = 0; i < 5000; i++) w.step();
        assertTrue(w.count(State.ZOMBIE) > 25, "only " + w.count(State.ZOMBIE) + " zombies");
        assertEquals(50, w.count(State.HEALTHY) + w.count(State.BITTEN) + w.count(State.ZOMBIE));
    }
}
