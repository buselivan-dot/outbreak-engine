package outbreak;

/** Closes every street around one spot. If zombies break one of them, the whole thing falls. */
public record Barricade(double x, double y, int[] edges) {
    static final double RADIUS = 40;     // metres
    static final double STRENGTH = 900;  // hits per street
}
