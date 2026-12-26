package outbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ReactionTest {
    static final City TINY = new City(CityTest.TINY);  // one line: 0 -10m- 1 -20m- 2 -70m- 3
    static final DistanceField ZOMBIE = DistanceFieldTest.field(TINY, Person.SAFE, 2, 10);  // 10 m into the long street
    static final DistanceField NO_ZOMBIES = new DistanceField(TINY, Person.SAFE);

    static Person personNearIt(Nature nature) { return new Person(2, 20, -1, 1, nature); }

    static void live(Person p, DistanceField field, long now) { p.live(field, TINY, new Random(1), now); }

    @Test void runnerTurnsAwayAndSprints() {
        Person p = personNearIt(Nature.RUNNER);  // walking straight at the zombie
        live(p, ZOMBIE, 0);
        assertEquals(Reaction.RUNNING, p.reaction());
        assertEquals(20 + Person.SPRINT, p.t(), 1e-6);
    }

    @Test void runnerGetsTired() throws Exception {
        City city = new City(CityLoader.load());
        DistanceField everywhere = new DistanceField(city, Person.SAFE);
        for (int e = 0; e < city.edgeCount(); e++) everywhere.addTarget(e, 0);
        everywhere.spread();
        Person p = new Person(100, 1, 1, 1);
        for (int i = 0; i < Person.STAMINA + 5; i++) p.live(everywhere, city, new Random(1), i);
        assertEquals(Reaction.RUNNING, p.reaction());
        Point before = p.position(city);
        p.live(everywhere, city, new Random(1), 100);
        Point after = p.position(city);
        assertTrue(Math.hypot(after.x() - before.x(), after.y() - before.y()) <= 1 + 1e-6);
    }

    @Test void runnerPicksTheStreetWithoutTheZombie() {
        Person p = new Person(1, 19, 1, 1);  // 1 m before junction 2, the zombie is 10 m past it
        live(p, ZOMBIE, 0);
        assertEquals(1, p.edge());
        assertTrue(p.t() < 19);
    }

    @Test void hiderStaysPutUntilTheFoodRunsOut() {
        Person p = personNearIt(Nature.HIDER);
        for (int now = 0; now < Person.MIN_HIDE; now++) live(p, ZOMBIE, now);
        assertEquals(Reaction.HIDING, p.reaction());
        assertEquals(20, p.t());
        live(p, ZOMBIE, Person.MAX_HIDE);
        assertEquals(Reaction.RUNNING, p.reaction());
    }

    @Test void freezerFreezesFirstAndThenRuns() {
        Person p = personNearIt(Nature.FREEZER);
        live(p, ZOMBIE, 0);
        assertEquals(Reaction.FROZEN, p.reaction());
        assertEquals(20, p.t());
        live(p, ZOMBIE, Person.MAX_FREEZE);
        assertEquals(Reaction.RUNNING, p.reaction());
    }

    @Test void doesNotGetStuckOnAZeroLengthStreet() {
        City city = new City(List.of(
            new Street(0, 1, "A", new double[]{0, 50}, new double[]{0, 0}),
            new Street(1, 2, "zero", new double[]{50, 50}, new double[]{0, 0})));
        DistanceField zombie = DistanceFieldTest.field(city, Person.SAFE, 0, 30);
        Person p = new Person(0, 49, 1, 1.6);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int now = 0; now < 100; now++) p.live(zombie, city, new Random(1), now);
        });
    }

    @Test void calmsDownWhenItIsSafe() {
        Person p = personNearIt(Nature.RUNNER);
        live(p, ZOMBIE, 0);
        live(p, NO_ZOMBIES, 1);
        assertEquals(Reaction.CALM, p.reaction());
    }
}
