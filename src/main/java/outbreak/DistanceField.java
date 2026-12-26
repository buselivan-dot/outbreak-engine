package outbreak;

import java.util.Arrays;
import java.util.function.IntToDoubleFunction;

/**
 * For every junction: how far is the nearest target along the streets, and which street leads there.
 * The search starts from all targets at once, so one run answers the question for every zombie.
 */
public class DistanceField {
    private final City city;
    private final double range;
    private final double[] distance;  // infinity = nothing within range
    private final int[] next;         // the street to take from this junction
    private final int[] queue;        // used as a ring; a junction is in it at most once, so it never overflows
    private final boolean[] waiting;  // is this junction in the queue right now?

    public DistanceField(City city, double range) {
        this.city = city;
        this.range = range;
        distance = new double[city.nodeCount()];
        next = new int[city.nodeCount()];
        queue = new int[city.nodeCount()];
        waiting = new boolean[city.nodeCount()];
        clear();
    }

    public void clear() {
        Arrays.fill(distance, Double.POSITIVE_INFINITY);
        Arrays.fill(next, -1);
    }

    /** A target on a street, t metres from its junction a. Call spread() after adding all of them. */
    public void addTarget(int edge, double t) {
        improve(city.street(edge).a(), t, edge);
        improve(city.street(edge).b(), city.length(edge) - t, edge);
    }

    /** A target at a junction. Starting with some metres already on the clock makes it reach less far. */
    public void addTargetAt(int junction, double startDistance) { improve(junction, startDistance, -1); }

    /**
     * Junctions whose distance just got better wait in a queue and offer it to their neighbours.
     * Classic Dijkstra uses a PriorityQueue here. People are everywhere, so the nearest one is usually
     * a street or two away and hardly anything gets corrected twice: a plain queue gives the same
     * result and skips all the sorting.
     */
    public void spread() {
        spread(edge -> city.isOpen(edge) ? 0 : Double.POSITIVE_INFINITY);
    }

    /** extraCost says how many metres longer a street feels. Infinity means nobody gets through. */
    public void spread(IntToDoubleFunction extraCost) {
        int head = 0, size = 0;
        for (int n = 0; n < distance.length; n++) {
            if (reaches(n)) { queue[size++] = n; waiting[n] = true; }
        }
        while (size > 0) {
            int here = queue[head];
            head = (head + 1) % queue.length;
            size--;
            waiting[here] = false;
            for (int i = 0; i < city.degree(here); i++) {
                int edge = city.edgeAt(here, i);
                int neighbour = city.otherEnd(edge, here);
                if (improve(neighbour, distance[here] + city.length(edge) + extraCost.applyAsDouble(edge), edge) && !waiting[neighbour]) {
                    queue[(head + size++) % queue.length] = neighbour;
                    waiting[neighbour] = true;
                }
            }
        }
    }

    private boolean improve(int junction, double candidate, int edge) {
        if (candidate > range || candidate >= distance[junction]) return false;
        distance[junction] = candidate;
        next[junction] = edge;
        return true;
    }

    public boolean reaches(int junction) { return distance[junction] < Double.POSITIVE_INFINITY; }

    public double distance(int junction) { return distance[junction]; }

    /** -1 if the target is right here at the junction, or if there is none in range. */
    public int next(int junction) { return next[junction]; }

    /** Standing on a street, which way is the nearest target? +1 towards b, -1 towards a, 0 if there is none. */
    public int directionFrom(int edge, double t) {
        int a = city.street(edge).a(), b = city.street(edge).b();
        double toB = city.length(edge) - t;
        double left = cost(edge, a, t, b, toB), right = cost(edge, b, toB, a, t);
        if (left == Double.POSITIVE_INFINITY && right == Double.POSITIVE_INFINITY) return 0;
        return left < right ? -1 : 1;
    }

    /** Metres to the nearest target from a spot on a street, infinity if there is none in range. */
    public double distanceFrom(int edge, double t) {
        int a = city.street(edge).a(), b = city.street(edge).b();
        double toB = city.length(edge) - t;
        return Math.min(cost(edge, a, t, b, toB), cost(edge, b, toB, a, t));
    }

    /** Metres to the nearest target when walking towards this end of the street. */
    private double cost(int edge, int end, double toEnd, int other, double toOther) {
        double best = Double.POSITIVE_INFINITY;
        if (next[end] != edge) best = toEnd + distance[end];                          // it's past this end
        else if (distance[end] <= toEnd) best = toEnd - distance[end];                // it's between us and this end
        // The other end's best way comes back along our street and passes us: the target is ahead.
        if (next[other] == edge && distance[other] > toOther) best = Math.min(best, distance[other] - toOther);
        return best;
    }
}
