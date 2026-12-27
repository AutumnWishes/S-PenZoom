package dev.penzoom;

import java.util.function.Supplier;

/** One verified pen node, one candidate or active stroke at a time. Only
 * qualified screen taps and active strokes send coordinates. */
final class PenFrames {
    private final PenFilter filter;
    private final TipTracker tracker;
    private final int enabled;
    private final AppRules rules;
    private final Supplier<String> foreground;
    private final boolean filtering;
    private final boolean protectWriting;
    private int triggers;
    private String app;
    // The two workers can see different foreground samples. Keep the first
    // known name across gaps, and retire the whole target on physical lift.
    private static final class Target {
        final long id;
        final boolean needsApp;
        private String name;
        Target(long id,String name,boolean needsApp){
            this.id=id;this.name=name;this.needsApp=needsApp;
        }
        synchronized boolean matches(String next){
            if(next==null || next.isEmpty())return !needsApp;
            if(name==null)name=next;
            return name.equals(next);
        }
    }
    long sequence;
    private volatile Target target;
    boolean canBegin(long stroke,Supplier<String> displayApp){
        Target expected=target;
        return expected!=null && expected.id==stroke &&
                (!filtering || expected.matches(displayApp.get())) && expected==target;
    }
    private long checkedAt;
    private boolean firstMove;
    private static final int RECHECK_MS=80;
    private boolean touching,ranged,held,waiting,active,blocked;
    private boolean rangeBroken;
    private int buttonEdges,tipEdges;
    private long firstUp,lastHeartbeat,lastReport=-1;
    private float firstX,firstY;
    int kind;
    float x,y;
    long time;

    PenFrames(PenFilter filter,TipTracker tracker) {
        this(filter,tracker,Gestures.HELD);
    }
    PenFrames(PenFilter filter,TipTracker tracker,boolean requireButton) {
        this(filter,tracker,requireButton?Gestures.HELD:Gestures.TIP);
    }
    PenFrames(PenFilter filter,TipTracker tracker,int triggers) {
        this(filter,tracker,triggers,AppRules.EMPTY,()->null);
    }
    PenFrames(PenFilter filter,TipTracker tracker,int triggers,AppRules rules,Supplier<String> foreground) {
        this(filter,tracker,triggers,rules,foreground,true);
    }
    PenFrames(PenFilter filter,TipTracker tracker,int triggers,AppRules rules,Supplier<String> foreground,
              boolean protectWriting) {
        this.filter=filter;
        this.protectWriting=protectWriting;
        this.tracker=tracker;
        this.enabled=this.triggers=triggers & Gestures.ALL;
        this.rules=rules;
        this.foreground=foreground;
        filtering=rules.needed(enabled);
        ranged=filter.inRange();
        touching=blocked=filter.touching();
        held=ranged && filter.button();
    }
    boolean touching(){return active;}
    // No task lookups while idle or when every enabled gesture allows every app.
    // All app checks run off the UI thread, before a gesture can reserve a touch.
    int pollTimeout(){
        return filtering && (active || waiting)?RECHECK_MS:active?180:750;
    }
    private boolean appChanged(long now,boolean edge,boolean wasDown){
        if(!filtering)return false;
        boolean pending=active || (waiting && now-firstUp<PenFilter.TAP_WINDOW_MS);
        if(!edge && (!pending || (!firstMove && now-checkedAt<RECHECK_MS)))return false;
        firstMove=false;
        // A tap belongs to the app that received the original tip down.
        boolean linked=pending || wasDown;
        String next=foreground.get();
        if(next!=null && next.isEmpty())next=null;
        if(app!=null && !app.equals(next))tracker.clearWriting();
        checkedAt=now;
        triggers=rules.allowed(enabled,next);
        // A failed lookup pauses only gestures that actually have exclusions.
        // Do not erase a known package or let a blocked tap become eligible.
        int gesture=held?Gestures.HELD:Gestures.TIP;
        boolean switched=false;
        if(linked){
            if(target!=null)switched=!target.matches(next);
            else if(app==null || next==null)switched=rules.needed(gesture);
            else switched=!app.equals(next);
        }
        if(!linked || next!=null)app=next;
        return switched;
    }
    int heartbeat(long now) {
        tracker.expireWriting(now);
        if(filtering && waiting && now-firstUp>=PenFilter.TAP_WINDOW_MS)
            return cancel(PenFilter.EXPIRED,now);
        if(appChanged(now,false,touching))return cancel(PenFilter.LOST,now);
        if(!active || now-lastHeartbeat<160)return 0;
        lastHeartbeat=now;
        return PenFilter.TOUCHING;
    }
    private void clear(){
        target=null;
        waiting=active=firstMove=false;
        x=y=firstX=firstY=0;
        firstUp=0;
    }
    private void point(int type,long now){
        x=tracker.x();y=tracker.y();time=now;kind=type;
    }
    private int begin(long now){
        clear();
        target=new Target(++sequence,app,rules.needed(held?Gestures.HELD:Gestures.TIP));
        active=firstMove=true;lastHeartbeat=now;
        point(PenFilter.SECOND,now);
        return PenFilter.TOUCHING;
    }
    private int cancel(int state,long now){
        clear();
        blocked=filter.touching();
        tracker.frame(now,ranged,blocked,true);
        return state;
    }

    // The button only modifies a screen double-tap. Changing its state
    // cancels a pending pair or a running stroke, even with both modes on.
    private int buttonChange(long now,boolean wasDown,boolean wasRanged){
        boolean interrupted=waiting || active || touching || wasDown;
        cancel(0,now);
        if(!held || interrupted)return PenFilter.RELEASED;
        if((triggers & Gestures.HELD)!=0)return PenFilter.PRESSED;
        return !wasRanged?PenFilter.HOVER:0;
    }
    int event(int type,int code,int value,long now) {
        kind=0;
        if(type==3){
            if(!filter.dropping())tracker.axis(code,value);
            return 0;
        }
        // A release and re-press can share a SYN_REPORT. Reject these as
        // ambiguous transitions, without counting duplicate KEY states.
        if(type==1 && !filter.dropping() && (value==0 || value==1)){
            if(code==0x14b && filter.button()!=(value==1))buttonEdges++;
            if(code==0x14a && filter.touching()!=(value==1))tipEdges++;
            if(filter.inRange() && ((code==0x140 && value==0) || (code==0x141 && value==1)))
                rangeBroken=true;
        }
        filter.event(type,code,value);
        if(type!=0)return 0;
        if(code==3){
            tracker.reset();clear();app=null;
            touching=ranged=held=blocked=rangeBroken=false;
            buttonEdges=tipEdges=0;lastReport=-1;
            return PenFilter.LOST;
        }
        if(code!=0)return 0;
        boolean wasDown=touching,wasRanged=ranged,wasHeld=held;
        ranged=filter.inRange();
        touching=ranged && filter.touching();
        held=ranged && filter.button();
        boolean invalid=rangeBroken || tipEdges>1 || now<lastReport || now<0;
        boolean bounce=buttonEdges>1;
        buttonEdges=tipEdges=0;rangeBroken=false;lastReport=now;
        if(!ranged){app=null;return cancel(wasRanged?PenFilter.OUT:0,now);}
        if(appChanged(now,held!=wasHeld || touching!=wasDown,wasDown))
            return cancel(PenFilter.LOST,now);
        if(invalid){tracker.clearWriting();return cancel(PenFilter.LOST,now);}
        if(triggers==0)return cancel(0,now);
        if(bounce)return cancel(PenFilter.RELEASED,now);
        if(held!=wasHeld)return buttonChange(now,wasDown,wasRanged);
        if(blocked){
            tracker.frame(now,true,touching,true);
            if(!touching)blocked=false;
            return 0;
        }
        if(active){
            tracker.frame(now,true,touching,true);
            if(!touching){clear();return PenFilter.LIFT;}
            if(!tracker.positioned())return cancel(PenFilter.LOST,now);
            if(x!=tracker.x() || y!=tracker.y())point(PenFilter.DRAG,now);
            return heartbeat(now);
        }
        boolean tapEnabled=(triggers & (held?Gestures.HELD:Gestures.TIP))!=0;
        // Only observe potential first taps. A genuine zoom drag must never
        // suppress the next gesture, and held taps always use their own rules.
        boolean guard=protectWriting && !held && tapEnabled;
        boolean second=waiting && !wasDown && touching;
        boolean distant=second && !tracker.near(firstX,firstY);
        if(waiting && (now-firstUp>=PenFilter.TAP_WINDOW_MS || (guard && distant))){
            clear();
            // A late contact can start a fresh pair. Track a new stroke away
            // from a preceding tap too, e.g. writing after choosing a pen tool.
            tracker.frame(now,true,touching,!tapEnabled,guard);
            return PenFilter.EXPIRED;
        }
        if(second){
            tracker.frame(now,true,true,true);
            if(distant)return cancel(PenFilter.EXPIRED,now);
            return begin(now);
        }
        if(tracker.frame(now,true,touching,!tapEnabled,guard)){
            waiting=true;firstUp=now;
            firstX=tracker.x();firstY=tracker.y();
            point(held?PenFilter.HELD_TAP:PenFilter.TAP,now);
        }
        return !wasRanged?PenFilter.HOVER:0;
    }
}
