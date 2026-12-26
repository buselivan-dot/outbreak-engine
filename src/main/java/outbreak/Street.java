package outbreak;

/**
 * One street segment between two junctions, as read from the file.
 * xs/ys are the bends of the street in metres (y grows to the south).
 * The first point is junction a, the last one is junction b.
 */
public record Street(int a, int b, String name, double[] xs, double[] ys, boolean overRiver) {
    public Street(int a, int b, String name, double[] xs, double[] ys) { this(a, b, name, xs, ys, false); }
}
