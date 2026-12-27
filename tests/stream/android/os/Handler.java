package android.os;
import java.util.ArrayDeque;
import java.util.HashMap;

/** One worker at a time. Pause the worker to replay a backlog without sleeping. */
public final class Handler {
    private static final ArrayDeque<Runnable> posted = new ArrayDeque<>();
    private static boolean paused;
    private static final HashMap<Runnable,Long> pending = new HashMap<>();
    public Handler(Object loop) {}
    public boolean post(Runnable r) {
        if (paused) posted.add(r);
        else r.run();
        return true;
    }
    public static void pause() { paused=true; }
    public static void resume() {
        paused=false;
        while (!posted.isEmpty()) posted.remove().run();
    }
    public boolean postDelayed(Runnable r, long ms) { pending.put(r, SystemClock.now + ms); return true; }
    public void removeCallbacks(Runnable r) { pending.remove(r); }
    public void removeCallbacksAndMessages(Object token) { pending.clear(); posted.clear(); }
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
