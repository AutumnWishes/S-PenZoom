package dev.penzoom;
import dev.penzoom.IPenListener;
interface IPenWatcher {
    void start(IPenListener listener, int triggers, in String[] held, in String[] tip,
            boolean protectWriting, boolean longerGap) = 1;
    oneway void pinch(int phase, long sent, float cx, float cy, boolean vertical, boolean firstPositive, float radius, long stroke) = 2;
    oneway void destroy() = 16777114;
}
