package dev.penzoom;

import android.graphics.Insets;
import android.os.Handler;
import android.app.KeyguardManager;
import android.view.*;
import static dev.penzoom.PenBridge.*;
import static dev.penzoom.Pinch.*;

/** Replay physical S Pen events with no activity running. Use the production
 * service and a manual monotonic clock. Reject any full-screen window. */
public final class ServiceTest {
    static final int TIP=0x14a, BUTTON=0x14b, PEN=0x140;
    static ZoomService service;
    static Options opt;
    static PenFrames frames;
    static int checks;
    static long time(){return Handler.now;}
    static void advance(long ms){Handler.advance(ms);}
    static void check(boolean ok){
        if(!ok)throw new AssertionError("Service check "+(checks+1)+" phases="+phases+" last="+(service==null?"setup":service.last));
        ++checks;
    }
    static void deliver(int code){
        if(code!=0)events.event(code,"");
        if(frames.kind!=0)points.point(frames.kind,frames.x,frames.y,frames.time);
    }
    static void frame(int... data){
        for(int i=0;i<data.length;i+=3)frames.event(data[i],data[i+1],data[i+2],time());
        deliver(frames.event(0,0,0,time()));
    }
    static void boot(){boot(true);}
    static void boot(boolean button){boot(button?Gestures.HELD:Gestures.TIP);}
    static void boot(int mask){
        if(service!=null)service.onDestroy();
        Handler.clear();KeyguardManager.locked=false;phases.clear();radii.clear();ready=true;
        service=new ZoomService();opt=new Options(service);
        check(opt.triggers()==Gestures.HELD && opt.enabled());
        opt.select(Gestures.ALL,false);opt.select(mask,true);
        service.onServiceConnected();advance(20);off();
        check(PenBridge.triggers==mask && new Options(service).triggers()==mask);
        frames=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),PenBridge.triggers);
        frame(1,PEN,1,3,0,3665,3,1,7940);
    }
    static void off(){
        check(WindowManager.current==null && WindowManager.pad==null && WindowManager.guide==null && !service.strokeActive());
        check(service.getServiceInfo().getMotionEventSources()==0);
        check(service.launches==0);
    }
    static void click(){frame(1,BUTTON,1);advance(85);frame(1,BUTTON,0);}
    static void tap(){frame(1,TIP,1);advance(70);frame(1,TIP,0);}
    static void hold(){frame(1,BUTTON,1);advance(260);off();}
    static void first(){
        if(opt.selected(Gestures.HELD))hold();
        tap();advance(90);check(WindowManager.current==null);
        check(service.getServiceInfo().getMotionEventSources()==0);
        check(WindowManager.pad!=null && WindowManager.pad.surface.accepts);
        WindowManager.LayoutParams lp=WindowManager.landing;
        check(lp.width<250 && lp.height<250 && lp.width>0 && lp.height>0);
        android.graphics.Rect bounds=new WindowMetrics().getBounds();
        int x=bounds.width()/2,y=bounds.height()/2;
        check(lp.x<x && lp.x+lp.width>x && lp.y<y && lp.y+lp.height>y);
        check((lp.flags&WindowManager.LayoutParams.FLAG_SPLIT_TOUCH)!=0);
        check((lp.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)!=0);
        check((lp.flags&WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)==0);
    }
    static void silent(){
        check(WindowManager.current==null && WindowManager.guide==null && service.strokeActive());
        check(service.getServiceInfo().getMotionEventSources()==0);
        check(WindowManager.type==WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
        check(WindowManager.pad!=null && !WindowManager.pad.surface.accepts);
        check(WindowManager.width>0 && WindowManager.width<250 &&
              WindowManager.height>0 && WindowManager.height<250);
        check((WindowManager.flags&WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)!=0);
        check(service.launches==0);
    }
    static void begin(){
        first();check(WindowManager.pad.onTouchEvent(new MotionEvent(MotionEvent.TOOL_TYPE_STYLUS)));
        frame(1,TIP,1);advance(35);
        check(!WindowManager.pad.surface.accepts);
        check(phases.isEmpty());silent();
    }
    static void handoff(){
        // A view callback alone can never trigger the simulated fingers.
        boot();first();View receiver=WindowManager.pad;
        check(receiver.onTouchEvent(new MotionEvent(MotionEvent.TOOL_TYPE_STYLUS)));
        check(!service.strokeActive() && phases.isEmpty());
        advance(350);off();
        // Android may deliver the physical down after Shizuku's raw callback.
        boot();first();frame(1,TIP,1);
        advance(6);check(WindowManager.pad.onTouchEvent(new MotionEvent(MotionEvent.TOOL_TYPE_STYLUS)));
        move(6850);check(phases.isEmpty() && !WindowManager.pad.surface.accepts);
        advance(29);check(phases.isEmpty());advance(1);
        check(count(BEGIN)==1 && count(MOVE)>0 && zoom()>1);
        check(service.last.contains("Waiting for Android"));
        events.event(18,"");check(service.last.contains("accepted"));
        move(6300);check(service.last.contains("accepted"));
        frame(1,TIP,0);off();check(service.last.contains("accepted"));
        // Missing standard callbacks must still work on a valid raw stroke.
        boot();first();frame(1,TIP,1);move(6850);advance(48);
        check(count(BEGIN)==1 && count(MOVE)>0);silent();
        events.event(9,"Touch output rejected.");off();
        check(service.last.equals("Touch output rejected.") && count(CANCEL)==1);
        // No delayed output if either the tip or the button is released.
        for(int key:new int[]{TIP,BUTTON}){
            boot();first();frame(1,TIP,1);move(6500);frame(1,key,0);
            advance(100);off();check(phases.isEmpty());
        }
        boot();first();check(!WindowManager.pad.onTouchEvent(new MotionEvent(MotionEvent.TOOL_TYPE_FINGER)));
        frame(1,TIP,1);move(6500);advance(60);off();check(phases.isEmpty());
        boot();first();WindowManager.pad.surface=null;frame(1,TIP,1);move(6500);
        advance(60);off();check(phases.isEmpty() && service.last.contains("separate"));
    }
    static void move(int y){advance(12);frame(3,1,y);}
    // Compare both rendered centers with the most recent input sent to the
    // worker. Several concentric paint layers still count as a single marker.
    private static float checkGuide(){
        WindowManager.LayoutParams lp=WindowManager.guideLayout;
        check(WindowManager.guide!=null && lp!=null && !WindowManager.pad.surface.accepts);
        int passive=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        check((lp.flags&passive)==passive && Math.min(lp.width,lp.height)<100);
        var centers=WindowManager.guide.drawFrame().centers;
        check(centers.size()==2 && centers.values().stream().allMatch(color->color==0xff8542df));
        float radius=radii.get(radii.size()-1);
        for(int sign:new int[]{-1,1}){
            float x=cx+(vertical?0:sign*radius),y=cy+(vertical?sign*radius:0);
            check(centers.keySet().stream().anyMatch(p->Math.abs(lp.x+p.x()-x)<1 && Math.abs(lp.y+p.y()-y)<1));
        }
        return radius;
    }
    // Physical digitizer positions for offsets to the right and up on screen.
    private static void dragFromCenter(boolean verticalDrag,int along,int across){
        int right=verticalDrag?across:along,up=verticalDrag?along:across;
        switch(Display.rotation){
            case 0 -> moveTo(3665+right,7940-up);
            case 1 -> moveTo(3665+up,7940+right);
            case 2 -> moveTo(3665-right,7940+up);
            case 3 -> moveTo(3665-up,7940-right);
        }
    }
    private static void guideAxes(){
        for(int rotation=0;rotation<4;rotation++)for(boolean reverse:new boolean[]{false,true}){
            Display.rotation=rotation;
            boot(false);opt.showPinchGuide(true);opt.reverse(reverse);
            // Two drags at the same anchor, with only a lift between axes.
            for(boolean up:new boolean[]{false,true}){
                phases.clear();radii.clear();moveTo(3665,7940);begin();
                dragFromCenter(up,400,0);
                float first=checkGuide();
                check(vertical==up);
                check(reverse?zoom()<1:zoom()>1);
                int before=phases.size();
                dragFromCenter(up,400,1800);
                check(phases.size()==before && checkGuide()==first);
                dragFromCenter(up,800,1800);
                float next=checkGuide();
                check(vertical==up && (reverse?next<first:next>first));
                dragFromCenter(up,400,1800);
                check(vertical==up && Math.abs(checkGuide()-first)<.01f);
                frame(1,TIP,0);off();
            }
        }
        Display.rotation=0;
    }
    // Starting a zoom-out near a system gesture strip can trigger Back
    // before the app receives a pinch. Check the first pair and each restart.
    private static void gestureEdges(){
        Insets saved=WindowInsets.gestures;
        int rotation=Display.rotation;
        try{
            for(boolean up:new boolean[]{false,true}){
                Display.rotation=up?1:0;
                WindowInsets.gestures=up?new Insets(0,210,0,180):new Insets(210,0,180,0);
                boot(false);opt.reverse(true);opt.showPinchGuide(true);begin();
                dragFromCenter(up,400,0);
                check(vertical==up && zoom()<1);checkGuide();
                dragFromCenter(up,2800,0);
                check(count(BEGIN)>1 && zoom()<1);checkGuide();
                dragFromCenter(up,-1800,0);
                check(zoom()>1);checkGuide();
                frame(1,TIP,0);off();
                float center=up?cy:cx;
                float pad=12*3.5f;
                for(float radius:radii){
                    check(center-radius>=210+pad-.01f);
                    check(center+radius<=1440-180-pad+.01f);
                }
            }
        }finally{
            WindowInsets.gestures=saved;
            Display.rotation=rotation;
        }
    }
    private static void pinchCircles(){
        boot();check(!opt.showPinchGuide());begin();move(6550);silent();frame(1,TIP,0);off();
        for(int rotation:new int[]{0,1}){
            Display.rotation=rotation;
            boot(Gestures.ALL);setAllowed(GAME,Gestures.HELD);applyFilters(GAME);
            opt.showPinchGuide(true);opt.reverse(rotation==1);
            check(new Options(service).showPinchGuide());
            // A blocked plain double tap never starts the guide.
            tap();advance(60);tap();off();check(phases.isEmpty());
            begin();move(6900);
            check(vertical==(rotation==0));
            float initial=checkGuide();
            View guide=WindowManager.guide;
            move(6760);check(checkGuide()>initial && count(BEGIN)==1);
            // At the next sample the closer pair has already restarted.
            // The radius resets, but the app must keep zooming in.
            double before=zoom();
            move(6200);check(count(BEGIN)>1 && zoom()>before);checkGuide();
            move(7300);check(checkGuide()<initial && guide==WindowManager.guide);
            move(3100);check(count(BEGIN)>1 && guide==WindowManager.guide);checkGuide();
            if(rotation==0)frame(1,TIP,0);
            else service.onInterrupt();
            off();
        }
        Display.rotation=0;
        // A rejected visual window must leave the ongoing pinch operational.
        boot(false);opt.showPinchGuide(true);begin();
        WindowManager.rejectGuide=true;
        try{
            move(6900);double before=zoom();move(6200);
            check(before>1 && zoom()>before && WindowManager.guide==null);
            frame(1,TIP,0);off();
        }finally{WindowManager.rejectGuide=false;}
        opt.showPinchGuide(false);check(!new Options(service).showPinchGuide());
        phases.clear();radii.clear();moveTo(3665,7940);begin();move(6900);silent();frame(1,TIP,0);off();
    }
    static long count(int phase){return phases.stream().filter(x->x==phase).count();}
    static double zoom(){
        double level=1;float previous=-1;
        for(int i=0;i<phases.size();i++){
            int phase=phases.get(i);
            if(phase==MOVE){check(previous>0);level*=radii.get(i)/previous;}
            previous=phase==BEGIN||phase==MOVE?radii.get(i):-1;
        }
        return level;
    }
    static void longDrag(boolean reverse){
        boot();opt.reverse(reverse);begin();
        for(int i=1;i<=50;i++)move(7940-132*i);
        check(count(BEGIN)>=2);check(reverse?zoom()<.16:zoom()>6);
        silent();
        int saved=phases.size();
        for(int i=0;i<360;i++){
            advance(180);int beat=frames.heartbeat(time());
            if(beat!=0)events.event(beat,"");
            check(phases.size()==saved);
        }
        silent();
        double before=zoom();move(1500);check(reverse?zoom()>before:zoom()<before);
        silent();
        for(int i=1;i<=49;i++)move(1500+130*i);
        move(7940);
        check(Math.abs(zoom()-1)<1e-5);
        frame(1,TIP,0);check(count(BEGIN)==count(END) && count(CANCEL)==0);
        saved=phases.size();advance(1000);check(phases.size()==saved);off();
        // Holding through a lift never permits a new single stroke.
        frame(1,TIP,1);move(6500);off();check(phases.size()==saved);frame(1,TIP,0);frame(1,BUTTON,0);
    }
    static void moveTo(int x,int y){advance(12);frame(3,0,x,3,1,y);}
    static void axisLock(boolean button,boolean reverse){
        boot(button);opt.reverse(reverse);begin();
        moveTo(3700,7910);check(phases.isEmpty());
        moveTo(4600,7940);
        check(reverse?zoom()<1:zoom()>1);
        int saved=phases.size();
        moveTo(4600,2300);moveTo(4600,11800);
        check(saved==phases.size());silent();
        double before=zoom();
        moveTo(3950,11800);check(reverse?zoom()>before:zoom()<before);
        frame(1,TIP,0);off();
        if(button)frame(1,BUTTON,0);
        phases.clear();radii.clear();
        // A fresh gesture on the same device may choose the other axis.
        moveTo(3665,7940);begin();
        moveTo(3665,9000);check(reverse?zoom()>1:zoom()<1);
        saved=phases.size();
        moveTo(6800,9000);moveTo(800,9000);check(phases.size()==saved);silent();
        moveTo(800,7940);check(Math.abs(zoom()-1)<.0001);
        frame(1,TIP,0);off();
    }
    private static void writeLoop(){
        // A small loop travels beyond the tap tolerance and returns to the
        // starting point before the tip lifts.
        frame(1,TIP,1);moveTo(3865,7940);moveTo(3865,8140);
        moveTo(3665,8140);moveTo(3665,7940);frame(1,TIP,0);
        off();check(phases.isEmpty());
    }
    private static void writingGuard(){
        boot(false);check(opt.protectWriting());writeLoop();
        // Dots and a following stroke stay with the writing app. Even a
        // temporary pad after a dot would intercept the next pen contact.
        advance(40);tap();off();advance(45);tap();off();
        advance(45);frame(1,TIP,1);advance(55);move(7000);off();
        move(7940);frame(1,TIP,0);off();
        check(service.detectedCount==0 && phases.isEmpty());
        // Each protected lift extends the quiet period. Keep the pen in
        // range and resume plain zoom after a full pause without reconnecting.
        advance(900);tap();off();advance(500);tap();off();
        advance(1200);begin();move(6900);check(zoom()>1);frame(1,TIP,0);off();

        // A tap on a toolbar followed by a stroke elsewhere should not cost
        // us the first letter, even if it lands inside the double-tap window.
        boot(false);moveTo(1500,7940);tap();check(WindowManager.pad!=null);
        advance(55);moveTo(3665,7940);writeLoop();advance(45);tap();off();
        // Another area stays immediately usable. A real zoom also must not
        // be classified as a writing stroke on the following plain double tap.
        moveTo(6000,7940);tap();check(WindowManager.pad!=null);
        frame(1,TIP,1);advance(55);move(6900);check(zoom()>1);
        frame(1,TIP,0);off();advance(50);tap();check(WindowManager.pad!=null);
        advance(340);off();

        // An intentional button-held zoom remains available during writing
        // and still respects its own per-app block list.
        boot(Gestures.ALL);writeLoop();begin();move(6900);
        check(zoom()>1);frame(1,TIP,0);frame(1,BUTTON,0);off();
        boot(Gestures.ALL);setAllowed(PHOTO,Gestures.TIP);applyFilters(PHOTO);
        writeLoop();hold();tap();off();advance(60);
        frame(1,TIP,1);advance(55);move(6900);off();frame(1,TIP,0);frame(1,BUTTON,0);off();
        check(service.detectedCount==0 && phases.isEmpty());

        // The opt-out restores immediate plain zoom after the same loop.
        boot(false);opt.protectWriting(false);applyFilters(PHOTO);
        check(!new Options(service).protectWriting());
        writeLoop();begin();move(6900);check(zoom()>1);frame(1,TIP,0);off();
    }
    static void screenOnly(){
        boot(false);tap();advance(331);off();
        boot(false);begin();move(6500);frame(1,BUTTON,1);off();check(count(BEGIN)==2 && count(END)==2);
        boot(false);hold();tap();advance(70);frame(1,TIP,1);move(6000);off();check(phases.isEmpty());
        boot(false);begin();move(6500);
        opt.select(Gestures.HELD,true);service.reconnect();off();
        check(count(CANCEL)==1 && PenBridge.triggers==(Gestures.HELD|Gestures.TIP) && opt.enabled());
        int n=phases.size();advance(900);check(phases.size()==n);
        boot();first();opt.select(Gestures.TIP,true);opt.select(Gestures.HELD,false);service.reconnect();off();
        check(PenBridge.triggers==Gestures.TIP && new Options(service).enabled());
    }
    static void doubleClick(){click();advance(70);click();}
    static void settings(){
        android.content.Context c=new android.content.Context();
        android.content.SharedPreferences prefs=c.getSharedPreferences("penzoom",0);
        prefs.edit().putBoolean("requireButton",false).putBoolean("doubleTip",false)
             .putInt("sense",145).putBoolean("reverse",true).apply();
        Options migrated=new Options(c);
        check(migrated.triggers()==0 && migrated.selections()==Gestures.TIP);
        migrated.enabled(true);check(migrated.triggers()==Gestures.TIP);
        migrated.select(Gestures.HELD,true);
        migrated.enabled(false);
        check(new Options(c).triggers()==0 && migrated.selections()==Gestures.ALL);
        migrated.enabled(true);check(migrated.triggers()==Gestures.ALL);
        migrated.select(Gestures.TIP,false);
        migrated.select(Gestures.HELD,false);
        check(new Options(c).triggers()==0 && migrated.reverse() && migrated.sense()==145);
    }
    static void legacySettings(){
        // In 0.7.0 bit 4 was the button-only shortcut. Discard it without
        // selecting a replacement or applying its exclusions to other modes.
        check(Gestures.ALL==3);
        for(int previous=0;previous<8;previous++){
            android.content.Context c=new android.content.Context();
            android.content.SharedPreferences prefs=c.getSharedPreferences("penzoom",0);
            prefs.edit().putInt("gestures",previous)
                .putStringSet("blocked.held",java.util.Set.of(PHOTO))
                .putStringSet("blocked.tip",java.util.Set.of(OTHER))
                .putStringSet("blocked.clicks",java.util.Set.of("example.old"))
                .putInt("sense",130).putBoolean("reverse",true).apply();
            Options upgraded=new Options(c);
            int remaining=previous&3;
            check(prefs.getInt("gestures",-1)==remaining && !prefs.contains("blocked.clicks"));
            check(upgraded.selections()==remaining && upgraded.triggers()==remaining);
            check(upgraded.triggers(PHOTO)==(remaining&Gestures.TIP));
            check(upgraded.triggers(OTHER)==(remaining&Gestures.HELD));
            check(upgraded.triggers("example.old")==remaining);
            check(upgraded.blocked(Gestures.TIP).equals(java.util.Set.of(OTHER)));
            check(upgraded.blocked(Gestures.HELD).equals(java.util.Set.of(PHOTO)));
            check(upgraded.sense()==130 && upgraded.reverse());
            upgraded.enabled(false);check(new Options(c).triggers()==0);
            upgraded.enabled(true);check(new Options(c).triggers()==remaining);
        }
        // 0.6.0 stored a selection before app filters existed.
        android.content.Context c=new android.content.Context();
        c.getSharedPreferences("penzoom",0).edit().putInt("gestures",4).apply();
        Options onlyRemoved=new Options(c);
        check(onlyRemoved.enabled() && onlyRemoved.triggers()==0);
        check(new Options(c).triggers()==0);
    }
    static void buttonAlone(){
        for(int mask=0;mask<=Gestures.ALL;mask++){
            boot(mask);check(service.watching==(mask!=0));
            doubleClick();off();
            moveTo(5200,8500);off();
            frame(1,TIP,1);advance(65);move(6000);advance(50);off();
            frame(1,TIP,0);off();check(phases.isEmpty());
            // Two clicks cannot consume the first tap of a valid double tap.
            boot(mask);doubleClick();advance(35);off();tap();
            check((WindowManager.pad!=null)==((mask&Gestures.TIP)!=0));
            frame(1,TIP,1);advance(55);move(6200);
            if((mask&Gestures.TIP)!=0){silent();check(zoom()>1);}
            else {off();check(phases.isEmpty());}
            frame(1,TIP,0);off();
        }
        boot(Gestures.ALL);tap();check(WindowManager.pad!=null);
        opt.select(Gestures.ALL,false);service.reconnect();
        off();check(!service.watching && !service.online());
        frame(1,TIP,1);move(5800);advance(100);off();check(phases.isEmpty());
        boot(Gestures.ALL);tap();android.content.Context.screen.onReceive(service,null);off();
        for(boolean held:new boolean[]{false,true}){
            boot(held);begin();move(6500);check(count(BEGIN)>0);
            opt.select(Gestures.ALL,false);service.reconnect();off();
            check(!service.watching && count(CANCEL)==1);
        }
    }
    private static final String PHOTO="example.photo", OTHER="example.photo.editor";
    private static final String GAME="com.supercell.clashofclans";
    private static final int[] SHORTCUTS={Gestures.HELD,Gestures.TIP};
    private static String foreground;
    private static void setAllowed(String pkg,int mask){
        for(int flag:SHORTCUTS)opt.setBlocked(flag,pkg,(mask&flag)==0);
    }
    private static void applyFilters(String pkg){
        foreground=pkg;
        service.filtersChanged();
        advance(20);off();
        frames=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),PenBridge.triggers,
                opt.rules(),()->foreground,opt.protectWriting());
        frame(1,PEN,1,3,0,3665,3,1,7940);
    }
    private static void appSettings(){
        boot(Gestures.ALL);
        for(int flag:SHORTCUTS)check(opt.blocked(flag).isEmpty());
        check(opt.triggers(PHOTO)==Gestures.ALL && opt.triggers(null)==Gestures.ALL);
        // The filter switch directly represents membership in the saved
        // block list. Switching it off keeps other gestures independent.
        opt.setBlocked(Gestures.TIP,GAME,true);
        Options reopened=new Options(service);
        check(reopened.blocked(Gestures.TIP).contains(GAME));
        check(!reopened.blocked(Gestures.HELD).contains(GAME));
        check(reopened.triggers(GAME)==Gestures.HELD);
        check(reopened.triggers("example.new")==Gestures.ALL);
        reopened.setBlocked(Gestures.TIP,GAME,false);
        check(opt.blocked(Gestures.TIP).isEmpty() && opt.triggers(GAME)==Gestures.ALL);
        setAllowed(PHOTO,Gestures.HELD);
        setAllowed(OTHER,0);
        Options restored=new Options(service);
        check(restored.triggers(PHOTO)==Gestures.HELD && restored.triggers(OTHER)==0);
        check(restored.triggers("example.new")==Gestures.ALL && restored.triggers(null)==0);
        check(restored.blocked(Gestures.TIP).size()==2);
        AppRules saved=opt.rules();
        restored.blocked(Gestures.TIP).clear();
        check(opt.blocked(Gestures.TIP).size()==2);
        opt.setBlocked(Gestures.TIP,PHOTO,false);
        opt.setBlocked(Gestures.TIP,PHOTO,false);
        check(restored.blocked(Gestures.TIP).equals(java.util.Set.of(OTHER)));
        check(saved.allowed(Gestures.ALL,PHOTO)==Gestures.HELD);
        opt.allowAll(Gestures.HELD);
        check(restored.triggers(PHOTO)==Gestures.ALL && restored.triggers(OTHER)==Gestures.HELD);
        check(restored.triggers(null)==Gestures.HELD);
        opt.enabled(false);
        check(restored.triggers(PHOTO)==0 && restored.triggers(OTHER)==0);
        opt.enabled(true);opt.select(Gestures.HELD,false);
        check(restored.triggers(OTHER)==0 && restored.triggers(PHOTO)==Gestures.TIP);
        opt.select(Gestures.HELD,true);
        check(new Options(service).triggers(OTHER)==Gestures.HELD);
        for(int flag:SHORTCUTS)opt.allowAll(flag);
        check(restored.triggers(OTHER)==Gestures.ALL && restored.triggers(null)==Gestures.ALL);
        // With no active exceptions, the default path needs no foreground lookup.
        boot(Gestures.TIP);opt.setBlocked(Gestures.HELD,PHOTO,true);
        frames=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),PenBridge.triggers,
                opt.rules(),()->{throw new AssertionError("unnecessary app lookup");});
        frame(1,PEN,1,3,0,3665,3,1,7940);
        begin();move(6200);check(zoom()>1);frame(1,TIP,0);off();
    }
    /** Every global/app combination must be enforced before a temporary
     * input window is created, including a completely blocked package. */
    private static void appCombinations(){
        for(int global=0;global<=Gestures.ALL;global++){
            for(int allowed=0;allowed<=Gestures.ALL;allowed++){
                for(int flag:SHORTCUTS){
                    boot(global);setAllowed(PHOTO,allowed);
                    check(opt.triggers(PHOTO)==(global&allowed) && opt.triggers(OTHER)==global);
                    applyFilters(PHOTO);
                    boolean expect=(global&allowed&flag)!=0;
                    if(flag==Gestures.HELD)hold();
                    tap();
                    advance(45);
                    check((WindowManager.pad!=null)==expect);
                    frame(1,TIP,1);advance(55);move(6200);
                    if(expect){silent();check(zoom()>1);}
                    else {off();check(phases.isEmpty());}
                    frame(1,TIP,0);off();
                }
            }
        }
        // Side clicks must also be ignored when app filters are active.
        boot(Gestures.ALL);setAllowed(PHOTO,Gestures.TIP);applyFilters(PHOTO);
        doubleClick();advance(50);off();tap();advance(50);
        check(WindowManager.pad!=null && !service.strokeActive());
        frame(1,TIP,1);advance(55);move(6200);silent();check(zoom()>1);
        frame(1,TIP,0);off();
        // Missing foreground information must not bypass a block list.
        boot(Gestures.ALL);setAllowed(PHOTO,Gestures.HELD);applyFilters(null);
        tap();off();hold();tap();check(WindowManager.pad!=null);
        frame(1,TIP,1);advance(55);move(6200);silent();check(zoom()>1);
        frame(1,TIP,0);off();
    }
    // One game, reader and service for the whole run. No relaunch or
    // preference refresh is allowed to reset state between attempts.
    private static void repeatFilteredGestures(){
        boot(Gestures.ALL);setAllowed(GAME,Gestures.HELD);applyFilters(GAME);
        Display.rotation=1;
        for(int i=0;i<12;i++){
            moveTo(3665,7940);
            if(i%4!=1){
                // A blocked screen-only attempt must not reserve contact or
                // prevent the next held gesture from starting.
                int saved=phases.size();
                tap();advance(60);off();
                frame(1,TIP,1);advance(60);move(6200);frame(1,TIP,0);
                off();check(phases.size()==saved);
                moveTo(3665,7940);frame(1,BUTTON,1);advance(90);
            }
            long starts=count(BEGIN),moves=count(MOVE);
            tap();advance(65);check(WindowManager.pad!=null);
            if(i%2==0)check(WindowManager.pad.onTouchEvent(new MotionEvent(MotionEvent.TOOL_TYPE_STYLUS)));
            frame(1,TIP,1);advance(55);silent();check(frames.canBegin(frames.sequence,()->foreground));
            move(i%2==0?6200:9600);
            check(count(BEGIN)>starts && count(MOVE)>moves);
            events.event(18,"");
            events.event(18,""); // Some strokes span several finger pairs.
            check(service.detectedCount==i+1 && service.acceptedCount==i+1);
            switch(i%4){
                case 0 -> frame(1,TIP,0); // keep the button down for another pair
                case 1 -> {frame(1,TIP,0);advance(20);frame(1,BUTTON,0);}
                case 2 -> {frame(1,BUTTON,0);advance(20);frame(1,TIP,0);}
                case 3 -> {frame(1,TIP,0,1,BUTTON,0);frame(1,PEN,0);advance(900);
                           frame(1,PEN,1,3,0,3665,3,1,7940);}
            }
            off();check(!frames.canBegin(frames.sequence,()->foreground));
            check(count(BEGIN)==count(END) && count(CANCEL)==0);
            advance(95);
        }
        Display.rotation=0;
        service.reconnect();
        check(service.detectedCount==0 && service.acceptedCount==0);
    }
    private static void intermittentForeground(){
        boot(Gestures.ALL);setAllowed(GAME,Gestures.HELD);applyFilters(GAME);
        begin();move(6200);check(count(MOVE)>0);
        long firstStroke=frames.sequence;
        frame(1,TIP,0);frame(1,BUTTON,0);off();
        long moves=count(MOVE);
        // Only the plain double-tap has exclusions. A missing task name
        // on the next button-held zoom must not count as a switch.
        moveTo(3665,7940);first();foreground=null;
        frame(1,TIP,1);advance(55);silent();
        check(!frames.canBegin(firstStroke,()->GAME));
        check(frames.canBegin(frames.sequence,()->null));
        check(frames.canBegin(frames.sequence,()->GAME));
        move(6200);check(count(MOVE)>moves);moves=count(MOVE);
        foreground=GAME;advance(100);move(5900);silent();
        check(count(MOVE)>moves && count(CANCEL)==0);
        // An actual change of package still cancels, even across a gap.
        foreground=null;advance(100);move(5500);silent();
        check(!frames.canBegin(frames.sequence,()->OTHER));
        foreground=OTHER;advance(100);move(5100);off();
        check(count(CANCEL)==1);
        frame(1,TIP,0);frame(1,BUTTON,0);moveTo(3665,7940);
        // A filtered gesture must fail closed at every stage, including
        // the output worker's independent foreground check.
        int saved=phases.size();
        foreground=null;tap();off();
        foreground=GAME;tap();off();
        foreground=OTHER;tap();advance(60);check(WindowManager.pad!=null);
        foreground=null;frame(1,TIP,1);advance(60);move(6200);off();
        frame(1,TIP,0);check(phases.size()==saved);
        foreground=OTHER;tap();advance(60);frame(1,TIP,1);
        check(frames.canBegin(frames.sequence,()->OTHER));
        check(!frames.canBegin(frames.sequence,()->null));
        check(!frames.canBegin(frames.sequence,()->GAME));
        frame(1,TIP,0);off();
        // When the first available name comes from the output worker,
        // the detector must also remember it and catch a subsequent switch.
        moveTo(3665,7940);foreground=null;first();
        frame(1,TIP,1);advance(55);silent();
        check(frames.canBegin(frames.sequence,()->GAME));
        foreground=OTHER;move(6100);off();
        check(phases.size()==saved);frame(1,TIP,0);frame(1,BUTTON,0);
    }
    private static void appChanges(){
        // Keep the same worker alive as the foreground changes.
        boot(Gestures.ALL);setAllowed(PHOTO,0);applyFilters(PHOTO);
        tap();off();foreground=OTHER;advance(40);
        tap();advance(60);check(WindowManager.pad!=null);
        foreground=PHOTO;frame(1,TIP,1);move(6200);advance(80);
        off();check(phases.isEmpty());frame(1,TIP,0);
        // The button-held screen gesture cannot cross packages either.
        boot(Gestures.ALL);setAllowed(PHOTO,0);applyFilters(OTHER);
        hold();tap();check(WindowManager.pad!=null);
        foreground=PHOTO;advance(45);frame(1,TIP,1);advance(55);move(6200);
        off();check(phases.isEmpty());frame(1,TIP,0);
        // A pending second tap cannot cross two allowed apps, even when
        // the pen remains still.
        boot(Gestures.ALL);setAllowed(PHOTO,0);applyFilters(OTHER);
        tap();check(WindowManager.pad!=null);foreground="example.new";
        advance(frames.pollTimeout());
        int state=frames.heartbeat(time());if(state!=0)events.event(state,"");
        off();check(phases.isEmpty());
        // Tapping a link can change the foreground before the first lift.
        // Its release must never reserve the next touch in the new app.
        boot(Gestures.TIP);setAllowed(PHOTO,0);applyFilters(OTHER);
        frame(1,TIP,1);foreground="example.new";advance(60);frame(1,TIP,0);
        off();check(phases.isEmpty());
        // A foreground switch during the two-frame surface handoff is
        // visible to the output worker even before the next pen report.
        boot(Gestures.TIP);setAllowed(PHOTO,0);applyFilters(OTHER);
        first();frame(1,TIP,1);
        check(frames.canBegin(frames.sequence,()->OTHER));
        check(!frames.canBegin(frames.sequence,()->PHOTO) && !frames.canBegin(frames.sequence,()->null));
        frame(1,TIP,0);off();check(!frames.canBegin(frames.sequence,()->OTHER));
        // A running pinch must be cancelled rather than carried into a
        // blocked app. A filter edit must also cancel any pending contact.
        boot(Gestures.TIP);setAllowed(PHOTO,0);applyFilters(OTHER);
        begin();move(6200);check(zoom()>1);
        long moves=count(MOVE);foreground=PHOTO;advance(250);move(5500);
        off();check(count(CANCEL)==1 && count(MOVE)==moves);
        boot(Gestures.ALL);applyFilters(OTHER);tap();check(WindowManager.pad!=null);
        opt.setBlocked(Gestures.TIP,OTHER,true);service.filtersChanged();
        off();advance(400);off();check(phases.isEmpty());
    }
    public static void main(String[] args){
        settings();legacySettings();buttonAlone();appSettings();appCombinations();
        repeatFilteredGestures();intermittentForeground();appChanges();pinchCircles();guideAxes();gestureEdges();
        for(boolean button:new boolean[]{true,false})
            for(boolean reverse:new boolean[]{true,false})axisLock(button,reverse);
        screenOnly();writingGuard();
        handoff();
        longDrag(false);longDrag(true);
        boot();tap();advance(80);frame(1,TIP,1);move(6400);off();check(phases.isEmpty());
        boot();click();advance(50);click();frame(1,TIP,1);move(6000);off();check(phases.isEmpty());
        boot();hold();frame(1,TIP,1);move(5000);frame(1,TIP,0);off();check(phases.isEmpty());
        boot();hold();tap();advance(331);off();frame(1,TIP,1);move(6200);off();
        boot();first();frame(1,BUTTON,0);off();frame(1,BUTTON,1);advance(30);frame(1,TIP,1);move(6600);off();
        boot();first();frame(1,TIP,1,3,0,5300);move(6500);off();
        boot();first();frame(1,PEN,0);off();
        boot();begin();frame(1,TIP,0);off();check(phases.isEmpty());
        boot();begin();move(6750);frame(1,BUTTON,0);off();check(count(END)==1);
        int n=phases.size();move(6500);frame(1,BUTTON,1);move(6400);check(phases.size()==n);off();
        boot();begin();move(6400);frame(1,TIP,0,1,BUTTON,0);off();check(count(BEGIN)==2 && count(END)==2);
        boot();begin();move(6400);advance(1300);off();check(count(CANCEL)==1);
        boot();begin();move(6400);KeyguardManager.locked=true;advance(300);off();check(count(CANCEL)==1);
        boot();begin();move(6400);service.onInterrupt();off();check(count(CANCEL)==1);
        boot();begin();move(6400);events.event(8,"Disconnected");off();check(count(CANCEL)==1);
        boot();KeyguardManager.locked=true;hold();tap();off();
        boot();opt.enabled(false);service.reconnect();hold();tap();off();check(!service.watching);
        boot();begin();move(6400);deliver(frames.event(0,3,0,time()));off();check(count(CANCEL)==1);
        boot();begin();move(6400);android.content.Context.screen.onReceive(service,null);off();check(count(CANCEL)==1);
        boot();frame(1,TIP,1);frame(1,BUTTON,1);advance(60);frame(1,TIP,0);frame(1,TIP,1);move(6200);off();
        boot();frame(1,TIP,1,1,BUTTON,1);advance(60);frame(1,TIP,0);frame(1,TIP,1);move(6200);off();
        service.onDestroy();
        System.out.println("Global and per-app gestures, app switches, writing guard, axis lock and pinch circles passed "+checks+" checks.");
    }
}
