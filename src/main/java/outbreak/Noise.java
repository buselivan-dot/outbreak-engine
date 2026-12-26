package outbreak;

/** A sound at a junction. Zombies within `loudness` metres (along the streets) come to look, until it stops. */
public record Noise(int junction, double loudness, long until, boolean siren) {}
