package outbreak;

import java.util.Arrays;
import java.util.List;

/**
 * The city as a graph. An edge is identified by its index in the list of streets.
 *
 * The lookup "junction -> its edges" is two plain arrays. All the edge lists are glued
 * together in one array, and firstEdge says where each junction's part begins:
 *
 *   edges of junction n = edges[firstEdge[n]] ... edges[firstEdge[n + 1] - 1]
 */
public class City {
    // The map data has a few streets that are 0 m long. Crossing one would use up none of the step,
    // so someone running back and forth over it would never finish their tick.
    private static final double SHORTEST = 1;

    private final List<Street> streets;
    private final int nodeCount;
    private final int[] firstEdge;   // one entry per junction, plus one at the end
    private final int[] edges;       // every edge is in here twice, once per end
    private final double[] barrier;  // hits left on the barricade, 0 = open, infinity = the bridge is gone
    private final boolean[] exits;   // junctions that lead out of the city
    private final double[] lengths;  // computed once, because walking asks for it every tick

    public City(List<Street> streets) {
        this.streets = streets;

        int highest = -1;
        for (Street s : streets) highest = Math.max(highest, Math.max(s.a(), s.b()));
        nodeCount = highest + 1;

        // Pass 1: count the edges of junction n, stored one place to the right (n + 1).
        firstEdge = new int[nodeCount + 1];
        for (Street s : streets) {
            firstEdge[s.a() + 1]++;
            firstEdge[s.b() + 1]++;
        }
        // Running total: the counts become starting positions.
        for (int n = 0; n < nodeCount; n++) firstEdge[n + 1] += firstEdge[n];

        // Pass 2: put every edge into the next free place of both its junctions.
        edges = new int[2 * streets.size()];
        int[] nextFree = firstEdge.clone();
        for (int e = 0; e < streets.size(); e++) {
            Street s = streets.get(e);
            edges[nextFree[s.a()]++] = e;
            edges[nextFree[s.b()]++] = e;
        }

        barrier = new double[streets.size()];
        exits = new boolean[nodeCount];
        lengths = new double[streets.size()];
        for (int e = 0; e < lengths.length; e++) lengths[e] = Math.max(SHORTEST, measure(e));
    }

    public int nodeCount() {
        return nodeCount;
    }

    public int edgeCount() {
        return streets.size();
    }

    /** How many edges touch this junction. */
    public int degree(int node) {
        return firstEdge[node + 1] - firstEdge[node];
    }

    /** The i-th edge at this junction, 0 <= i < degree(node). Any order is fine. */
    public int edgeAt(int node, int i) {
        return edges[firstEdge[node] + i];
    }

    /** Standing at one end of the edge, which junction is at the other end? */
    public int otherEnd(int edge, int node) {
        if(streets.get(edge).a() == node) return streets.get(edge).b();
        return streets.get(edge).a();
    }

    // ---- things that change during the game ----

    public boolean isOpen(int edge) { return barrier[edge] == 0; }

    public boolean isDestroyed(int edge) { return barrier[edge] == Double.POSITIVE_INFINITY; }

    public void barricade(int edge, double hits) { if (isOpen(edge)) barrier[edge] = hits; }

    public void hitBarricade(int edge, double damage) { barrier[edge] = Math.max(0, barrier[edge] - damage); }

    public void openAgain(int edge) { if (!isDestroyed(edge)) barrier[edge] = 0; }

    public void destroy(int edge) { barrier[edge] = Double.POSITIVE_INFINITY; }

    public boolean isExit(int node) { return exits[node]; }

    /** Every junction this close to the edge of the map leads out of the city. */
    public void openExits(double margin) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Street s : streets) {
            minX = Math.min(minX, Arrays.stream(s.xs()).min().orElseThrow());
            maxX = Math.max(maxX, Arrays.stream(s.xs()).max().orElseThrow());
            minY = Math.min(minY, Arrays.stream(s.ys()).min().orElseThrow());
            maxY = Math.max(maxY, Arrays.stream(s.ys()).max().orElseThrow());
        }
        for (Street s : streets) {
            int last = s.xs().length - 1;
            for (int[] end : new int[][]{{s.a(), 0}, {s.b(), last}}) {
                double x = s.xs()[end[1]], y = s.ys()[end[1]];
                exits[end[0]] = x < minX + margin || x > maxX - margin || y < minY + margin || y > maxY - margin;
            }
        }
    }

    /** The street closest to a spot on the map. */
    public int nearestEdge(double x, double y) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int e = 0; e < edgeCount(); e++) {
            double d = distanceTo(e, x, y);
            if (d < bestDistance) { bestDistance = d; best = e; }
        }
        return best;
    }

    /** Metres in a straight line from a spot to the closest point of a street. */
    public double distanceTo(int edge, double x, double y) {
        double[] xs = streets.get(edge).xs(), ys = streets.get(edge).ys();
        double best = Double.MAX_VALUE;
        for (int i = 1; i < xs.length; i++) {
            double dx = xs[i] - xs[i - 1], dy = ys[i] - ys[i - 1], square = dx * dx + dy * dy;
            double f = square == 0 ? 0 : ((x - xs[i - 1]) * dx + (y - ys[i - 1]) * dy) / square;
            f = Math.max(0, Math.min(1, f));
            best = Math.min(best, Math.hypot(xs[i - 1] + f * dx - x, ys[i - 1] + f * dy - y));
        }
        return best;
    }

    public Street street(int edge) {
        return streets.get(edge);
    }

    /** Length in metres, following the bends. */
    public double length(int edge) {
        return lengths[edge];
    }

    private double measure(int edge) {
        Street street = streets.get(edge);
        double result = 0;
        for(int i = 1; i < street.xs().length; i++){
            double dx = street.xs()[i] - street.xs()[i-1];
            double dy = street.ys()[i] - street.ys()[i-1];
            result += Math.hypot(dx,dy);
        }
        return result;
    }

    /** The point t metres along the edge, measured from junction a. Clamp t to [0, length]. */
    public Point pointAt(int edge, double t) {
        Street street = streets.get(edge);
        double[] xs = street.xs();
        double[] ys = street.ys();

        t = Math.max(0, Math.min(length(edge), t));   // clamp to [0, length]

        for (int i = 1; i < xs.length; i++) {
            double dx = xs[i] - xs[i - 1];
            double dy = ys[i] - ys[i - 1];
            double piece = Math.hypot(dx, dy);

            if (piece > 0 && t <= piece) {            // we stop on this piece
                double fraction = t / piece;
                return new Point(xs[i - 1] + fraction * dx, ys[i - 1] + fraction * dy);
            }
            t -= piece;                               // walked past it, go on
        }

        int last = xs.length - 1;
        return new Point(xs[last], ys[last]);         // end of the street
    }
}
