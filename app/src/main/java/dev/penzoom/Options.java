package dev.penzoom;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Local settings. Only explicitly blocked app IDs are saved. */
final class Options {
    private final SharedPreferences p;
    Options(Context c) {
        p=c.getSharedPreferences("penzoom",Context.MODE_PRIVATE);
        // Retire bit 4 and its list. Never turn on another gesture on upgrade,
        // including when this was the only selection in an earlier release.
        int old=p.getInt("gestures",0);
        if((old & 4)!=0 || p.contains("blocked.clicks")){
            var edit=p.edit().remove("blocked.clicks");
            if((old & 4)!=0)edit.putInt("gestures",old & ~4);
            edit.apply();
        }
    }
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
    private static String key(int flag) {
        return switch(flag){
            case Gestures.HELD -> "blocked.held";
            case Gestures.TIP -> "blocked.tip";
            default -> throw new IllegalArgumentException("Select one gesture.");
        };
    }
    Set<String> blocked(int flag) {
        return new HashSet<>(p.getStringSet(key(flag),Collections.emptySet()));
    }
    void setBlocked(int flag,String name,boolean isBlocked) {
        if(name==null || name.isEmpty())throw new IllegalArgumentException("Missing package name.");
        Set<String> blocked=blocked(flag);
        if(!(isBlocked?blocked.add(name):blocked.remove(name)))return;
        if(blocked.isEmpty())allowAll(flag);
        else p.edit().putStringSet(key(flag),blocked).apply();
    }
    void allowAll(int flag) {p.edit().remove(key(flag)).apply();}
    String[] blockedArray(int flag){return blocked(flag).toArray(new String[0]);}
    AppRules rules(){
        return new AppRules(blockedArray(Gestures.HELD),blockedArray(Gestures.TIP));
    }
    int triggers(String name) {return rules().allowed(triggers(),name);}
    boolean protectWriting() { return p.getBoolean("protectWriting",true); }
    void protectWriting(boolean v) { p.edit().putBoolean("protectWriting",v).apply(); }
    boolean longerGap() { return p.getBoolean("longerGap",false); }
    void longerGap(boolean v) { p.edit().putBoolean("longerGap",v).apply(); }
    boolean showPinchGuide() { return p.getBoolean("showPinchGuide",false); }
    void showPinchGuide(boolean v) { p.edit().putBoolean("showPinchGuide",v).apply(); }
    boolean reverse() { return p.getBoolean("reverse",false); }
    void reverse(boolean v) { p.edit().putBoolean("reverse",v).apply(); }
    int sense() { return Math.max(50,Math.min(200,p.getInt("sense",100))); }
    void sense(int v) { p.edit().putInt("sense",v).apply(); }
}
