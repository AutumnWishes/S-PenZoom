package dev.penzoom;

/** One verified pen node, one candidate or active stroke at a time. Only
 * qualified taps, armed hover, and active strokes send coordinates. */
final class PenFrames {
    private final PenFilter filter;
    private final TipTracker tracker;
    private final int triggers;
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
        this.filter=filter;
        this.tracker=tracker;
        this.triggers=triggers & Gestures.ALL;
        ranged=filter.inRange();
        touching=blocked=filter.touching();
        // A pre-existing button hold can qualify a tap, never a click.
        held=ranged && filter.button();
    }
    boolean touching(){return active;}
    int heartbeat(long now) {
        if(!active || now-lastHeartbeat<160)return 0;
        lastHeartbeat=now;
        return PenFilter.TOUCHING;
    }
    private void clear(){
        waiting=active=armSent=false;
        x=y=firstX=firstY=0;
        firstUp=0;
        pressedAt=firstClickAt=armedAt=-1;
    }
    private void point(int type,long now){
        x=tracker.x();y=tracker.y();time=now;kind=type;
    }
    private int begin(int type,long now){
        clear();
        active=true;lastHeartbeat=now;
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
            tracker.reset();clear();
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
        if(!ranged)return cancel(wasRanged?PenFilter.OUT:0,now);
        if(triggers==0)return cancel(0,now);
        if(invalid)return cancel(PenFilter.LOST,now);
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
