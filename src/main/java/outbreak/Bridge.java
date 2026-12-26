package outbreak;

/** The five bridges over the Danube, with their middle on the map in metres. */
public enum Bridge {
    LAFRANCONI("Lafranconi", 2010, 3820),
    SNP("Most SNP", 4195, 4180),
    STARY("Starý most", 5140, 4230),
    APOLLO("Most Apollo", 5930, 4440),
    PRISTAVNY("Prístavný most", 6750, 4750);

    final String label;
    final double x, y;

    Bridge(String label, double x, double y) {
        this.label = label;
        this.x = x;
        this.y = y;
    }

    static Bridge nearest(double x, double y) {
        Bridge best = null;
        for (Bridge b : values()) if (best == null || b.distanceTo(x, y) < best.distanceTo(x, y)) best = b;
        return best;
    }

    double distanceTo(double px, double py) { return Math.hypot(x - px, y - py); }
}
