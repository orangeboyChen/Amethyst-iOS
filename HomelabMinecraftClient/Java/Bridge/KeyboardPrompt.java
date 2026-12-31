// Called from a dedicated daemon thread. Never block the client or render thread.
public final class KeyboardPrompt {
    private KeyboardPrompt() {}
    public static native String read(String initial, boolean server);
}
