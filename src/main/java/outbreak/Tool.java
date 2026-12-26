package outbreak;

/** What the crisis team can do, what it costs, and what the infection learns from it. */
public enum Tool {
    POLICE(40, Trait.TOUGH),
    SIREN(15, Trait.WISE),
    BARRICADE(10, Trait.STRONG),
    BLOW_BRIDGE(50, Trait.SWIMMING),
    EVACUATE(30, Trait.FAST);

    final int cost;
    final Trait teaches;

    Tool(int cost, Trait teaches) {
        this.cost = cost;
        this.teaches = teaches;
    }
}
