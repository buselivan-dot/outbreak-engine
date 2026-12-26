package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DistanceFieldTest {
    static final City TINY = new City(CityTest.TINY);  // one line: 0 -10m- 1 -20m- 2 -70m- 3

    static DistanceField field(City city, double range, int edge, double t) {
        DistanceField f = new DistanceField(city, range);
        f.addTarget(edge, t);
        f.spread();
        return f;
    }

    @Test void distancesFollowTheStreets() {
        DistanceField f = field(TINY, 1000, 2, 30);
        assertEquals(60, f.distance(0), 1e-6);
        assertEquals(50, f.distance(1), 1e-6);
        assertEquals(30, f.distance(2), 1e-6);
        assertEquals(40, f.distance(3), 1e-6);
        assertEquals(0, f.next(0));
        assertEquals(1, f.next(1));
    }

    @Test void nothingBeyondTheRange() {
        DistanceField f = field(TINY, 45, 2, 30);
        assertTrue(f.reaches(2));
        assertFalse(f.reaches(1));
        assertEquals(0, f.directionFrom(0, 5));
    }

    @Test void looksTheRightWayOnTheSameStreet() {
        DistanceField f = field(TINY, 1000, 2, 30);
        assertEquals(1, f.directionFrom(2, 10));   // target is ahead
        assertEquals(-1, f.directionFrom(2, 60));  // target is behind
        assertEquals(1, f.directionFrom(0, 5));    // target is on another street
    }

    @Test void takesTheShorterWayAroundABlock() {
        City block = new City(List.of(
            new Street(0, 1, "short", new double[]{0, 10}, new double[]{0, 0}),
            new Street(0, 2, "long", new double[]{0, 0}, new double[]{0, 50}),
            new Street(1, 2, "side", new double[]{10, 0}, new double[]{0, 50}),
            new Street(1, 3, "end", new double[]{10, 40}, new double[]{0, 0})));
        assertEquals(0, field(block, 1000, 3, 20).next(0));
    }

    @Test void everyZombieInBratislavaReachesItsTarget() throws Exception {
        City city = new City(CityLoader.load());
        Random random = new Random(4);
        for (int round = 0; round < 20; round++) {
            Person target = new Person(random.nextInt(city.edgeCount()), 1, 1, 1);
            DistanceField f = field(city, 300, target.edge(), target.t());
            for (int tries = 0, tested = 0; tries < 200_000 && tested < 20; tries++) {
                int edge = random.nextInt(city.edgeCount());
                if (!f.reaches(city.street(edge).a())) continue;
                tested++;
                Person hunter = new Person(edge, 0, 1, 1);
                double metres = f.distance(city.street(edge).a());
                for (int i = 0; i < metres + 2; i++) hunter.follow(f, city, random);
                Point a = hunter.position(city), b = target.position(city);
                assertTrue(Math.hypot(a.x() - b.x(), a.y() - b.y()) <= 2.01, "missed the target " + metres + " m away");
            }
        }
    }
}
