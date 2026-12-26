package outbreak;

/** One picture of the game, ready to send: positions as raw bytes, everything else as JSON. Never changed once made. */
public record Frame(byte[] people, String status) {}
