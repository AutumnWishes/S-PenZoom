package android.os;
public final class SystemClock {
    static long now = 1000;
    public static void sleep(long ms) { assert ms>0; Handler.advance(ms); }
    public static long uptimeMillis() { return now; }
}
