package dev.penzoom;

import java.util.Objects;
import java.util.function.Supplier;

/** One verified pen node, one candidate or active stroke at a time. Only
 * qualified taps, armed hover, and active strokes send coordinates. */
final class PenFrames {
    private final PenFilter filter;
    private final TipTracker tracker;
    private final int enabled;
    private final AppRules rules;
    private final Supplier<String> foreground;
    private final boolean filtering;
    private int triggers;
    private String app;
    // Only this tiny snapshot is shared with the output thread. A null name
    // represents an unfiltered gesture while the task name is unavailable.
    private static final class Target {
        final String name;
        Target(String name){this.name=name;}
    }
    private volatile Target target;
    boolean canBegin(Supplier<String> displayApp){
        if(!filtering)return true;
        Target expected=target;
        return expected!=null && Objects.equals(expected.name,displayApp.get()) && expected==target;
    }
    private long checkedAt;
    private boolean firstMove;
    private static final int RECHECK_MS=80;
    private boolean touching,ranged,held,waiting,active,blocked,armSent;
    private boolean rangeBroken;
    private int buttonEdges,tipEdges;
    private long firstUp,lastHeartbeat,lastReport=-1;
    private long pressedAt=-1,firstClickAt=-1,armedAt=-1;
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
        this.filter=filter;
        this.tracker=tracker;
        this.enabled=this.triggers=triggers & Gestures.ALL;
        this.rules=rules;
        this.foreground=foreground;
        filtering=rules.needed(enabled);
        ranged=filter.inRange();
        touching=blocked=filter.touching();
        // A pre-existing button hold can qualify a tap, never a click.
        held=ranged && filter.button();
    }
    boolean touching(){return active;}
    // No task lookups while idle or when every enabled gesture allows every app.
    // All app checks run off the UI thread, before a gesture can reserve a touch.
    int pollTimeout(){
        return filtering && (active || armedAt>=0 || waiting)?RECHECK_MS:active?180:750;
    }
    private boolean appChanged(long now,boolean edge,boolean wasDown){
        if(!filtering)return false;
        boolean pending=active || (waiting && now-firstUp<PenFilter.TAP_WINDOW_MS) ||
                (armedAt>=0 && now-armedAt<PenFilter.ARM_WINDOW_MS);
        if(!edge && (!pending || (!firstMove && now-checkedAt<RECHECK_MS)))return false;
        firstMove=false;
        // Check both sides of a tap, both button clicks and the first drag.
        // A lift from a simple tap still belongs to the app of its down event.
        boolean linked=pending || wasDown ||
                (pressedAt>=0 && now-pressedAt<=PenFilter.CLICK_MAX_MS) ||
                (firstClickAt>=0 && now-firstClickAt<=PenFilter.CLICK_GAP_MS);
        String next=foreground.get();
        boolean switched=!Objects.equals(app,next);
        app=next;checkedAt=now;
        triggers=rules.allowed(enabled,next);
        return switched && linked;
    }
    int heartbeat(long now) {
        if(filtering && ((waiting && now-firstUp>=PenFilter.TAP_WINDOW_MS) ||
                (armedAt>=0 && now-armedAt>=PenFilter.ARM_WINDOW_MS)))return cancel(PenFilter.EXPIRED,now);
        if(appChanged(now,false,touching))return cancel(PenFilter.LOST,now);
        if(!active || now-lastHeartbeat<160)return 0;
        lastHeartbeat=now;
        return PenFilter.TOUCHING;
    }
    private void clear(){
        target=null;
        waiting=active=armSent=firstMove=false;
        x=y=firstX=firstY=0;
        firstUp=0;
        pressedAt=firstClickAt=armedAt=-1;
    }
    private void point(int type,long now){
        x=tracker.x();y=tracker.y();time=now;kind=type;
    }
    private int begin(int type,long now){
        clear();
        if(filtering)target=new Target(app);
        active=firstMove=true;lastHeartbeat=now;
        point(type,now);
        return PenFilter.TOUCHING;
    }
    private int cancel(int state,long now){
        clear();
        blocked=filter.touching();
        tracker.frame(now,ranged,blocked,true);
        return state;
    }

    // A button transition breaks a screen gesture even if both tap modes
    // are enabled. Only complete presses during unbroken hover are clicks.
    private int buttonChange(long now,boolean wasDown,boolean wasRanged){
        // The first report after an idle timeout can itself be the next
        // button press. Do not discard click one of a fresh pair.
        boolean armed=armedAt>=0 && now-armedAt<PenFilter.ARM_WINDOW_MS;
        boolean interrupted=waiting || active || armed || touching || wasDown;
        long pressed=pressedAt,first=firstClickAt;
        cancel(0,now);
        if((triggers & Gestures.CLICKS)!=0 && wasRanged && !wasDown && !touching && !armed){
            if(held){
                pressedAt=now;
                if(first>=0 && now-first<=PenFilter.CLICK_GAP_MS)firstClickAt=first;
            }else if(pressed>=0 && now-pressed<=PenFilter.CLICK_MAX_MS){
                if(first>=0){
                    armedAt=now;
                    if(tracker.positioned()){
                        armSent=true;
                        point(PenFilter.ARM,now);
                    }
                    return 0;
                }
                firstClickAt=now;
            }
        }
        if(!held || interrupted)return PenFilter.RELEASED;
        if((triggers & Gestures.HELD)!=0)return PenFilter.PRESSED;
        return !wasRanged?PenFilter.HOVER:0;
    }
    private int armedFrame(long now){
        tracker.frame(now,true,touching,true);
        if(!armSent){
            // A stationary pen may not have reported both axes yet. Preserve
            // the release timestamp so waiting for XY never extends the arm.
            if(touching)return cancel(PenFilter.EXPIRED,now);
            if(tracker.positioned()){
                armSent=true;
                point(PenFilter.ARM,armedAt);
            }
        }else if(!tracker.positioned()){
            return cancel(PenFilter.LOST,now);
        }else if(touching){
            return begin(PenFilter.ARM_CONTACT,now);
        }else if(x!=tracker.x() || y!=tracker.y()){
            point(PenFilter.ARM_MOVE,now);
        }
        return 0;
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
        if(invalid)return cancel(PenFilter.LOST,now);
        if(triggers==0)return cancel(0,now);
        if(bounce)return cancel(PenFilter.RELEASED,now);
        if(held!=wasHeld)return buttonChange(now,wasDown,wasRanged);
        if(blocked){
            tracker.frame(now,true,touching,true);
            if(!touching)blocked=false;
            return 0;
        }
        if(touching)pressedAt=firstClickAt=-1;
        if(active){
            tracker.frame(now,true,touching,true);
            if(!touching){clear();return PenFilter.LIFT;}
            if(!tracker.positioned())return cancel(PenFilter.LOST,now);
            if(x!=tracker.x() || y!=tracker.y())point(PenFilter.DRAG,now);
            return heartbeat(now);
        }
        boolean tapEnabled=(triggers & (held?Gestures.HELD:Gestures.TIP))!=0;
        if((waiting && now-firstUp>=PenFilter.TAP_WINDOW_MS) ||
                (armedAt>=0 && now-armedAt>=PenFilter.ARM_WINDOW_MS)){
            clear();
            // A late contact can be the first tap of a fresh screen pair.
            tracker.frame(now,true,touching,!tapEnabled);
            return PenFilter.EXPIRED;
        }
        if(armedAt>=0)return armedFrame(now);
        if(waiting && !wasDown && touching){
            tracker.frame(now,true,true,true);
            if(!tracker.near(firstX,firstY))return cancel(PenFilter.EXPIRED,now);
            return begin(PenFilter.SECOND,now);
        }
        if(tracker.frame(now,true,touching,!tapEnabled)){
            waiting=true;firstUp=now;
            firstX=tracker.x();firstY=tracker.y();
            point(held?PenFilter.HELD_TAP:PenFilter.TAP,now);
        }
        return !wasRanged?PenFilter.HOVER:0;
    }
}
