package dev.penzoom;

/** Bit flags shared with the pen worker. Zero means no pen monitoring. */
final class Gestures {
    static final int HELD=1, TIP=2;
    static final int ALL=HELD | TIP;
    private Gestures(){}
}
