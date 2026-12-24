package dev.penzoom;

import android.content.Context;
import android.content.SharedPreferences;

/** Gesture choice, sensitivity and direction are the only persistent state. */
final class Options {
    private final SharedPreferences p;
    Options(Context c) { p=c.getSharedPreferences("penzoom",Context.MODE_PRIVATE); }
    // Keep the on/off setting and use the last 0.5 selection as the initial
    // mask. A saved mask of zero explicitly means no triggers.
    boolean enabled() { return p.getBoolean("doubleTip",true); }
    void enabled(boolean v) { p.edit().putBoolean("doubleTip",v).apply(); }
    int selections() {
        int previous=p.getBoolean("requireButton",true)?Gestures.HELD:Gestures.TIP;
        return p.getInt("gestures",previous)&Gestures.ALL;
    }
    boolean selected(int gesture) { return (selections()&gesture)!=0; }
    void select(int gesture,boolean on) {
        int mask=selections();
        p.edit().putInt("gestures",(on?mask|gesture:mask&~gesture)&Gestures.ALL).apply();
    }
    int triggers() { return enabled()?selections():0; }
    boolean reverse() { return p.getBoolean("reverse",false); }
    void reverse(boolean v) { p.edit().putBoolean("reverse",v).apply(); }
    int sense() { return Math.max(50,Math.min(200,p.getInt("sense",100))); }
    void sense(int v) { p.edit().putInt("sense",v).apply(); }
}
