package outbreak;

/**
 * The enemy's memory. Every tool you use teaches the infection the matching trait, and it slowly
 * forgets what you stop doing. So the same trick twice in a row gets weaker, and variety pays off.
 */
public class Infection {
    static final int MAX_LEVEL = 4;
    static final double FORGET_SECONDS = 2400;  // one lesson is forgotten in 40 minutes

    private final double[] lessons = new double[Trait.values().length];

    public void learn(Trait trait) {
        lessons[trait.ordinal()] = Math.min(MAX_LEVEL + 1, lessons[trait.ordinal()] + 1);
    }

    /** One second passes. */
    public void forget() {
        for (int i = 0; i < lessons.length; i++) lessons[i] = Math.max(0, lessons[i] - 1 / FORGET_SECONDS);
    }

    public double lessons(Trait trait) { return lessons[trait.ordinal()]; }

    /** The first use is free, the zombies have to see a trick twice to adapt. */
    public int level(Trait trait) { return Math.max(0, (int) Math.ceil(lessons(trait) - 1e-9) - 1); }

    public double hitChance() { return 0.35 * Math.pow(0.75, level(Trait.TOUGH)); }

    public double sirenLoudness() { return 1200 * Math.pow(0.7, level(Trait.WISE)); }

    public double barricadeDamage() { return 1 + level(Trait.STRONG); }

    /** Compared to how fast they walked when they were alive. */
    public double speed() { return 0.6 + 0.12 * level(Trait.FAST); }

    /** From level 2 on they walk along the riverbed where a bridge used to be. */
    public boolean crossesRiver() { return level(Trait.SWIMMING) >= 2; }
}
