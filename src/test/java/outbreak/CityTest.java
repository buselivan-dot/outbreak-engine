package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class CityTest {
    /*  0 ---- 1      edge 0: 0-1, straight, 10 m
     *         |      edge 1: 1-2, straight, 20 m
     *  3 -.   |      edge 2: 2-3, one bend, 30 m west then 40 m north
     *     '-- 2                                                        */
    static final List<Street> TINY = List.of(
        new Street(0, 1, "A", new double[]{0, 10}, new double[]{0, 0}),
        new Street(1, 2, "B", new double[]{10, 10}, new double[]{0, 20}),
        new Street(2, 3, "C", new double[]{10, -20, -20}, new double[]{20, 20, -20}));

    static Set<Integer> edges(City c, int node) {
        Set<Integer> out = new TreeSet<>();
        for (int i = 0; i < c.degree(node); i++) out.add(c.edgeAt(node, i));
        return out;
    }

    @Test void todo1_edgesAtEachJunction() {
        City c = new City(TINY);
        assertEquals(4, c.nodeCount());
        assertEquals(3, c.edgeCount());
        assertEquals(Set.of(0), edges(c, 0));
        assertEquals(Set.of(0, 1), edges(c, 1));
        assertEquals(Set.of(1, 2), edges(c, 2));
        assertEquals(Set.of(2), edges(c, 3));
    }

    @Test void todo2_otherEnd() {
        City c = new City(TINY);
        assertEquals(1, c.otherEnd(0, 0));
        assertEquals(0, c.otherEnd(0, 1));
    }

    @Test void todo3_lengthFollowsBends() {
        City c = new City(TINY);
        assertEquals(10, c.length(0), 1e-6);
        assertEquals(70, c.length(2), 1e-6);
    }

    @Test void todo4_pointAt() {
        City c = new City(TINY);
        assertPoint(4, 0, c.pointAt(0, 4));
        assertPoint(-5, 20, c.pointAt(2, 15));   // before the bend
        assertPoint(-20, 10, c.pointAt(2, 40));  // after the bend
        assertPoint(10, 20, c.pointAt(2, -3));   // clamped
        assertPoint(-20, -20, c.pointAt(2, 999));
    }

    @Test void wholeBratislava() throws Exception {
        List<Street> streets = CityLoader.load();
        City c = new City(streets);
        assertEquals(43_582, c.nodeCount());
        assertEquals(64_439, c.edgeCount());
        long sum = 0;
        for (int n = 0; n < c.nodeCount(); n++) {
            sum += c.degree(n);
            for (int i = 0; i < c.degree(n); i++) {
                int e = c.edgeAt(n, i);
                assertEquals(n, c.otherEnd(e, c.otherEnd(e, n)));
            }
        }
        assertEquals(2L * c.edgeCount(), sum, "every edge has two ends");
    }

    static void assertPoint(double x, double y, Point p) {
        assertEquals(x, p.x(), 1e-6);
        assertEquals(y, p.y(), 1e-6);
    }
}
