package dev.penzoom;

/** Replay SYN_REPORT state and the axis changes preceding each report. */
public final class TipTrackerTest {
    private static int checks;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("TipTracker check " + (checks + 1));
        checks++;
    }
    private static void near(float want, float got) {
        check(Math.abs(want - got) < 0.000001f);
    }
    private static TipTracker galaxy() {
        return new TipTracker(0, 7330, 0, 15881);
    }
    private static void position(TipTracker t, int x, int y) {
        t.axis(0, x);
        t.axis(1, y);
    }
    private static TipTracker contact() {
        TipTracker t = galaxy();
        position(t, 3000, 6000);
        check(!t.frame(100, true, true, false));
        return t;
    }

    private static void coordinates() {
        TipTracker t = galaxy();
        check(t.valid() && !t.positioned());
        t.axis(24, 3500); // pressure
        t.axis(0, 3665);
        check(!t.positioned());
        t.axis(1, 15881);
        check(t.positioned());
        near(.5f, t.x());
        near(1, t.y());
        t.axis(1, 0);
        near(.5f, t.x());
        near(0, t.y());
        t.axis(0, 7331);
        check(!t.positioned());
        t.axis(0, 7330);
        check(t.positioned());
        near(1, t.x());
        t.axis(1, -1);
        check(!t.positioned());
        t = new TipTracker(-40, 60, 10, 210);
        position(t, -20, 70);
        float[] xs = {.2f, .3f, .8f, .7f};
        float[] ys = {.3f, .8f, .7f, .2f};
        for (int r = 0; r < 4; r++) {
            float x = TipTracker.screenX(t.x(), t.y(), r);
            float y = TipTracker.screenY(t.x(), t.y(), r);
            near(xs[r], x);
            near(ys[r], y);
            near(t.x(), TipTracker.screenX(x, y, (4-r)%4));
            near(t.y(), TipTracker.screenY(x, y, (4-r)%4));
        }
        for (TipTracker bad : new TipTracker[]{
                new TipTracker(0, 0, 0, 10), new TipTracker(0, 2, 10, 9)}) {
            position(bad, 0, 1);
            check(!bad.valid() && !bad.positioned());
            check(!bad.frame(10, true, true, false));
            check(!bad.frame(40, true, false, false));
        }
    }

    private static void taps() {
        TipTracker t = galaxy();
        position(t, 2000, 3000);
        check(!t.frame(0, true, false, false)); // hover
        check(!t.frame(10, true, true, false)); // no axis changes
        t.axis(1, 3010);
        check(!t.frame(90, true, true, false));
        check(t.frame(160, true, false, false));
        near(3010 / 15881f, t.y());
        check(!t.frame(161, true, false, false));
        check(!t.frame(200, true, true, false));
        check(t.frame(250, true, false, false));
        check(contact().frame(310, true, false, false));
        check(!contact().frame(311, true, false, false));
        check(!contact().frame(99, true, false, false));
        t = contact();
        check(!t.frame(130, true, true, false));
        check(!t.frame(125, true, false, false));
        t = contact();
        position(t, 3100, 6100);
        check(t.frame(160, true, false, false));
        t = contact();
        position(t, 3120, 6120);
        check(!t.frame(160, true, false, false)); // diagonal moved too far
        t = contact();
        t.axis(0, 3500);
        check(!t.frame(120, true, true, false));
        t.axis(0, 3000);
        check(!t.frame(180, true, false, false)); // returned to start
        for (int b = 0; b < 3; b++) {
            t = galaxy();
            position(t, 3000, 6000);
            check(!t.frame(100, true, true, b == 0));
            check(!t.frame(130, true, true, b == 1));
            check(!t.frame(150, true, false, b == 2));
            check(!t.frame(180, true, false, false));
        }
    }

    private static void writing(){
        // A small amount of natural jitter is still a tap with the guard on.
        TipTracker t=galaxy();
        position(t,2000,6000);
        check(!t.frame(10,true,true,false,true));
        position(t,2030,6030);
        check(t.frame(70,true,false,false,true));
        // A slow mark can start after the ordinary tap timeout and return to
        // its origin before lift. Hover alone must not extend the quiet period.
        check(!t.frame(100,true,true,false,true));
        check(!t.frame(400,true,true,false,true));
        position(t,2130,6030);
        check(!t.frame(420,true,true,false,true));
        position(t,2030,6030);
        check(!t.frame(450,true,false,false,true));
        check(!t.frame(1500,true,false,false,true));
        check(!t.frame(1649,true,true,false,true));
        check(!t.frame(1690,true,false,false,true)); // down before expiry, up after
        check(!t.frame(2800,true,false,false,true));
        check(!t.frame(2890,true,true,false,true));
        check(t.frame(2920,true,false,false,true));
        // A long press without movement is not handwriting.
        check(!t.frame(3000,true,true,false,true));
        check(!t.frame(3350,true,false,false,true));
        check(!t.frame(3410,true,true,false,true));
        check(t.frame(3500,true,false,false,true));
        // A long flick followed by a tap near its endpoint is a common
        // scroll-then-zoom action. It must not arm writing protection.
        check(!t.frame(3700,true,true,false,true));
        position(t,2030,9950);
        check(!t.frame(3900,true,false,false,true));
        check(!t.frame(3950,true,true,false,true));
        check(t.frame(4000,true,false,false,true));
    }

    private static void losses() {
        TipTracker t = galaxy();
        t.axis(0, 2000);
        check(!t.frame(10, true, true, false));
        t.axis(1, 3000);
        check(!t.frame(40, true, true, false));
        check(!t.frame(50, true, false, false)); // no complete XY at down
        check(!t.frame(65, true, true, false));
        t.reset(); // SYN_DROPPED or disconnected
        check(!t.positioned());
        position(t, 2000, 3000);
        check(!t.frame(85, true, false, false));
        t = contact();
        check(!t.frame(120, false, false, false));
        check(!t.positioned());
        t.axis(1, 6000);
        check(!t.positioned());
        t = contact();
        check(!t.frame(110, false, true, false)); // eraser
        position(t, 3000, 6000);
        check(!t.frame(120, true, true, false));
        check(!t.frame(140, true, false, false));
        t = contact();
        t.axis(1, 20000);
        check(!t.frame(110, true, true, false));
        t.axis(1, 6000);
        check(!t.frame(120, true, false, false));
    }

    public static void main(String[] args) {
        coordinates();
        taps();
        writing();
        losses();
        System.out.println("TipTracker passed " + checks + " checks.");
    }
}
