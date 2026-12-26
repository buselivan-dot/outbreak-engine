package outbreak;

public enum State {
    HEALTHY, BITTEN, ZOMBIE, DEAD, ESCAPED;

    /** Dead or out of the city: the simulation is done with them. */
    public boolean isGone() { return this == DEAD || this == ESCAPED; }
}
