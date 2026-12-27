package dev.penzoom;

import java.util.HashMap;
import java.util.Map;

/** Immutable snapshot for one pen session. Default is to allow each enabled
 * gesture. Package matching is exact, including the case of the app ID. */
final class AppRules {
    static final AppRules EMPTY=new AppRules(new String[0],new String[0],new String[0]);
    private final Map<String,Integer> exclusions=new HashMap<>();
    private final int filtered;

    AppRules(String[] held,String[] tip,String[] clicks) {
        filtered=add(held,Gestures.HELD) | add(tip,Gestures.TIP) | add(clicks,Gestures.CLICKS);
    }
    private int add(String[] packages,int flag) {
        for(String name:packages)exclusions.merge(name,flag,(a,b)->a|b);
        return packages.length==0?0:flag;
    }
    boolean needed(int enabled){return (enabled & filtered)!=0;}
    int allowed(int enabled,String name) {
        // During a task transition we cannot assume the new app is allowed.
        // Gestures with no exclusions always remain available.
        int deny=name==null || name.isEmpty()?filtered:exclusions.getOrDefault(name,0);
        return enabled & Gestures.ALL & ~deny;
    }
}
