package outbreak;

/** Someone watching the game. The game loop doesn't know or care that it is a WebSocket. */
public interface Viewer {
    /** Must return right away, because the whole game waits for it. */
    void show(Frame frame);
}
