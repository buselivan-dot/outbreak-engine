package outbreak;

/** One click by the player: a tool used at a spot on the map. Knows nothing about how it got here. */
public record Command(Tool tool, double x, double y) {}
