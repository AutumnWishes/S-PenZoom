package dev.penzoom;

/** Current position and first-tap recognition on the verified pen device only. */
final class TipTracker {
    private static final long MAX_TAP_MS = 210;
    private static final long WRITING_PAUSE_MS = 1200;
    private final int minX, maxX, minY, maxY;
    private final double spanX, spanY, slopSquared;
    private int rawX, rawY, startX, startY;
    private boolean haveX, haveY, down, candidate;
    private long started, last;
    // Only a short-lived endpoint is needed to keep dots and crossbars with
    // the writing app. No paths, pressure data or text leave this detector.
    private boolean writing;
    private int endX,endY;
    private long quietUntil;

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
        candidate = writing = false;
        startX = startY = 0;
        started = last = 0;
    }

    void clearWriting() {
        quietUntil=0;
        endX=endY=0;
    }

    void expireWriting(long nowMs) {
        if(quietUntil!=0 && nowMs>=quietUntil)clearWriting();
    }

    void reset() {
        forgetTap();
        clearWriting();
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
        return frame(nowMs,inRange,touching,blocked,false);
    }

    boolean frame(long nowMs, boolean inRange, boolean touching, boolean blocked, boolean protectWriting) {
        if (!inRange) {
            reset();
            down = touching; // An eraser change mid-stroke is not a new tap.
            return false;
        }
        boolean began = touching && !down;
        down = touching;
        expireWriting(nowMs);
        if (!positioned() || blocked || nowMs < 0) {
            forgetTap();
            return false;
        }
        if (began) {
            candidate = true;
            // Decide at down so a stroke that crosses the timeout cannot
            // become a first tap at lift. A distant tap is immediately usable.
            writing = protectWriting && nowMs<quietUntil &&
                    Math.hypot((double)rawX-endX,(double)rawY-endY)<=Math.min(spanX,spanY)*.20;
            if(protectWriting)clearWriting();
            startX = rawX;
            startY = rawY;
            started = last = nowMs;
            return false;
        }
        if (!candidate) return false;
        double dx = (double) rawX - startX;
        double dy = (double) rawY - startY;
        // Even a small loop can finish right at its starting point. Remember
        // motion beyond half the tap tolerance while the pen is touching.
        double distanceSquared = dx*dx + dy*dy;
        if(protectWriting && distanceSquared>slopSquared*.25)writing=true;
        if (nowMs < last || (!protectWriting &&
                (nowMs - started > MAX_TAP_MS || distanceSquared > slopSquared))) {
            forgetTap();
            return false;
        }
        last = nowMs;
        if (touching) return false;
        long duration=nowMs-started;
        boolean tapped = !writing && duration<=MAX_TAP_MS;
        // Let a long, quick scroll finish near the next intentional zoom.
        // Use displacement at lift so a loop still counts as handwriting.
        double swipe = Math.min(spanX,spanY)/3;
        if(writing && !(duration<=350 && distanceSquared>=swipe*swipe)){
            endX=rawX;
            endY=rawY;
            quietUntil=nowMs+WRITING_PAUSE_MS;
        }
        forgetTap();
        return tapped;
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
