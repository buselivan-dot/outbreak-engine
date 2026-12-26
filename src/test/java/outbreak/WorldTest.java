package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class WorldTest {
    static final City TINY = new City(CityTest.TINY);  // streets of 10, 20 and 70 m

    @Test void longerStreetsGetMorePeople() {
        World w = new World(TINY, 10_000, new Random(1));
        int[] on = new int[3];
        for (Person p : w.people()) on[p.edge()]++;
        assertEquals(1000, on[0], 150);
        assertEquals(2000, on[1], 200);
        assertEquals(7000, on[2], 250);
    }

    @Test void sameSeedGivesTheSameCity() {
        World a = new World(TINY, 100, new Random(42)), b = new World(TINY, 100, new Random(42));
        for (int i = 0; i < 500; i++) { a.step(); b.step(); }
        assertEquals(500, a.seconds());
        for (int i = 0; i < 100; i++)
            assertEquals(a.people().get(i).position(TINY), b.people().get(i).position(TINY));
    }
}
