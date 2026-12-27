package outbreak;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns a game into what the browser needs to draw it. */
final class GameView {
    private GameView() {}

    /** Raw 4-byte floats: seconds, then x, y and look of every person. The browser reads it as a Float32Array. */
    static byte[] people(Game game) {
        World world = game.world();
        ByteBuffer out = ByteBuffer.allocate(4 * (1 + 3 * world.people().size())).order(ByteOrder.LITTLE_ENDIAN);
        out.putFloat(world.seconds());
        for (Person p : world.people()) {
            Point at = p.position(world.city());
            out.putFloat((float) at.x()).putFloat((float) at.y()).putFloat(look(p));
        }
        return out.array();
    }

    /** Which colour the browser should use. The numbers match LOOKS in game.js, -1 is not drawn. */
    private static int look(Person p) {
        return switch (p.state()) {
            case HEALTHY -> switch (p.reaction()) {
                case CALM -> p.isLeaving() ? 2 : 0;
                case HIDING -> 1;
                case FROZEN -> 3;
                case RUNNING -> 4;
            };
            case BITTEN -> 5;
            case ZOMBIE -> 6;
            case DEAD, ESCAPED -> -1;
        };
    }

    /** Everything except the people. It is small, so readable JSON is fine here. */
    static Map<String, Object> status(Game game, int speed, int players, double msPerTick) {
        World world = game.world();
        Infection infection = world.infection();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("seconds", world.seconds());
        out.put("msPerTick", msPerTick);
        out.put("speed", speed);
        out.put("players", players);
        out.put("result", game.result());
        out.put("saved", game.saved());
        out.put("escaped", world.count(State.ESCAPED));
        out.put("budget", (int) game.budget());
        out.put("costs", Arrays.stream(Tool.values()).collect(LinkedHashMap::new, (m, t) -> m.put(t.name(), t.cost), Map::putAll));
        out.put("levels", Arrays.stream(Trait.values()).collect(LinkedHashMap::new, (m, t) -> m.put(t.name(), infection.level(t)), Map::putAll));
        out.put("crossesRiver", infection.crossesRiver());
        out.put("news", game.news().subList(Math.max(0, game.news().size() - 6), game.news().size()));
        out.put("squads", world.squads().stream().map(s -> Map.of("x", s.at.x(), "y", s.at.y(), "officers", s.officers, "ammo", s.ammo)).toList());
        out.put("barricades", world.barricades().stream().map(b -> new double[]{b.x(), b.y()}).toList());
        out.put("sirens", world.noises().stream().filter(Noise::siren).map(n -> junctionPosition(world, n.junction())).toList());
        List<Map<String, Object>> bridges = new ArrayList<>();
        for (Bridge b : Bridge.values()) bridges.add(Map.of("name", b.label, "x", b.x, "y", b.y, "gone", world.blownBridges().contains(b)));
        out.put("bridges", bridges);
        return out;
    }

    private static double[] junctionPosition(World world, int junction) {
        int edge = world.city().edgeAt(junction, 0);
        Point p = world.city().pointAt(edge, world.city().street(edge).a() == junction ? 0 : world.city().length(edge));
        return new double[]{p.x(), p.y()};
    }
}
