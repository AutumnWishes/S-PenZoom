package android.os;
public final class SystemClock {
    static long now = 1000;
    public static long uptimeMillis() { return now; }
}
