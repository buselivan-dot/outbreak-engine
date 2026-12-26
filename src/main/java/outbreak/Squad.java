package outbreak;

/** Police holding one spot. They shoot until they run out of ammo or people. */
public class Squad {
    static final double RANGE = 50;  // metres

    final int edge;
    final double t;
    final Point at;
    int officers = 10;
    int ammo = 400;

    Squad(int edge, double t, Point at) {
        this.edge = edge;
        this.t = t;
        this.at = at;
    }

    boolean isGone() { return officers <= 0 || ammo <= 0; }
}
