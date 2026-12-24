package dev.penzoom;

/** Current position and first-tap recognition on the verified pen device only. */
final class TipTracker {
    private static final long MAX_TAP_MS = 210;
    private final int minX, maxX, minY, maxY;
    private final double spanX, spanY, slopSquared;
    private int rawX, rawY, startX, startY;
    private boolean haveX, haveY, down, candidate;
    private long started, last;

    TipTracker(int minX, int maxX, int minY, int maxY) {
        this.minX = minX;
        this.maxX = maxX;
        this.minY = minY;
        this.maxY = maxY;
        spanX = (double) maxX - minX;
        spanY = (double) maxY - minY;
        // Both digitizer axes use the same units. Use one radial tolerance
        // (roughly 8-9 dp on an S26 Ultra), including on diagonal strokes.
        double slop = Math.min(spanX, spanY) * 0.022;
        slopSquared = slop * slop;
    }

    boolean valid() { return spanX > 0 && spanY > 0; }
    boolean positioned() { return haveX && haveY; }
    float x() { return haveX ? (float) (((double) rawX - minX) / spanX) : 0f; }
    float y() { return haveY ? (float) (((double) rawY - minY) / spanY) : 0f; }

    boolean near(float firstX,float firstY){
        // Match the 29 dp landing area on a roughly 400 dp-wide phone.
        return positioned() && Math.hypot((x()-firstX)*spanX,(y()-firstY)*spanY)
                <= Math.min(spanX,spanY)*.075;
    }

    private void forgetTap() {
        candidate = false;
        startX = startY = 0;
        started = last = 0;
    }

    void reset() {
        forgetTap();
        down = haveX = haveY = false;
        rawX = rawY = 0;
    }

    /** evdev omits unchanged axes. Preserve those values only within proximity. */
    void axis(int code, int value) {
        if (code == 0) {
            haveX = valid() && value >= minX && value <= maxX;
            rawX = haveX ? value : 0;
            if (!haveX) forgetTap();
        } else if (code == 1) {
            haveY = valid() && value >= minY && value <= maxY;
            rawY = haveY ? value : 0;
            if (!haveY) forgetTap();
        }
    }

    /** Call once per complete SYN_REPORT, including hover and proximity loss. */
    boolean frame(long nowMs, boolean inRange, boolean touching, boolean blocked) {
        if (!inRange) {
            reset();
            down = touching; // An eraser change mid-stroke is not a new tap.
            return false;
        }
        boolean began = touching && !down;
        down = touching;
        if (!positioned() || blocked || nowMs < 0) {
            forgetTap();
            return false;
        }
        if (began) {
            candidate = true;
            startX = rawX;
            startY = rawY;
            started = last = nowMs;
            return false;
        }
        if (!candidate) return false;
        double dx = (double) rawX - startX;
        double dy = (double) rawY - startY;
        if (nowMs < last || nowMs - started > MAX_TAP_MS || dx*dx + dy*dy > slopSquared) {
            forgetTap();
            return false;
        }
        last = nowMs;
        if (touching) return false;
        forgetTap();
        return true;
    }

    // Physical to logical display coordinates, matching Android RotationUtils.rotatePointF.
    static float screenX(float x, float y, int rotation) {
        return switch (rotation) {
            case 0 -> x;
            case 1 -> y;
            case 2 -> 1f - x;
            case 3 -> 1f - y;
            default -> throw new IllegalArgumentException("Invalid display rotation");
        };
    }

    static float screenY(float x, float y, int rotation) {
        return switch (rotation) {
            case 0 -> y;
            case 1 -> 1f - x;
            case 2 -> 1f - y;
            case 3 -> x;
            default -> throw new IllegalArgumentException("Invalid display rotation");
        };
    }
}
