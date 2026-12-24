package android.os;
import java.util.HashMap;

/** One worker at a time. Immediate posts run synchronously, delayed work uses a manual clock. */
public final class Handler {
    private static final HashMap<Runnable,Long> pending = new HashMap<>();
    public Handler(Object loop) {}
    public boolean post(Runnable r) { r.run(); return true; }
    public boolean postDelayed(Runnable r, long ms) { pending.put(r, SystemClock.now + ms); return true; }
    public void removeCallbacks(Runnable r) { pending.remove(r); }
    public void removeCallbacksAndMessages(Object token) { pending.clear(); }
    public static void advance(long ms) {
        SystemClock.now += ms;
        for (Runnable r : pending.keySet().toArray(Runnable[]::new)) {
            if (pending.getOrDefault(r, Long.MAX_VALUE) <= SystemClock.now) {
                pending.remove(r);
                r.run();
            }
        }
    }
}
