package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PersonTest {
    static final City TINY = new City(CityTest.TINY);

    @Test void carriesLeftoverMetresIntoTheNextStreet() {
        Person p = new Person(0, 8, 1, 5);  // 2 m before the end, takes a 5 m step
        p.wander(TINY, new Random(1));
        assertEquals(1, p.edge());
        CityTest.assertPoint(10, 3, p.position(TINY));
    }

    @Test void turnsAroundAtADeadEnd() {
        Person p = new Person(0, 2, -1, 5);  // junction 0 is a dead end
        p.wander(TINY, new Random(1));
        assertEquals(0, p.edge());
        CityTest.assertPoint(3, 0, p.position(TINY));
    }

    @Test void neverTurnsBackAtAJunctionWithOtherStreets() {
        City star = new City(List.of(
            new Street(0, 1, "A", new double[]{0, 10}, new double[]{0, 0}),
            new Street(1, 2, "B", new double[]{10, 20}, new double[]{0, 0}),
            new Street(1, 3, "C", new double[]{10, 10}, new double[]{0, 10})));
        Random random = new Random(1);
        int[] taken = new int[3];
        for (int i = 0; i < 1000; i++) {
            Person p = new Person(0, 9, 1, 2);
            p.wander(star, random);
            taken[p.edge()]++;
        }
        assertEquals(0, taken[0]);
        assertTrue(taken[1] > 400 && taken[2] > 400, "both streets are about equally likely");
    }

    @Test void neverJumpsWhileWalkingAcrossBratislava() throws Exception {
        City city = new City(CityLoader.load());
        Person p = new Person(100, 0, 1, 1.4);
        Random random = new Random(7);
        Point before = p.position(city);
        for (int i = 0; i < 200_000; i++) {
            p.wander(city, random);
            Point now = p.position(city);
            double moved = Math.hypot(now.x() - before.x(), now.y() - before.y());
            assertTrue(moved <= 1.4 + 1e-6, "tick " + i + " jumped " + moved + " m");
            before = now;
        }
    }
}
