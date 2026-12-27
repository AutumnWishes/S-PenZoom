package dev.penzoom;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.content.ComponentName;
import android.content.Context;
import java.util.List;
import android.os.Handler;
import rikka.shizuku.Shizuku;

/** Compile and exercise the real bridge separately from the service test.
 * The test worker records which switches reached start() after each rebind. */
public final class BridgeTest {
    static int states,points;
    static void foreground(){
        ForegroundApp foreground=new ForegroundApp();
        assert foreground.get()==null;
        ActivityManager.RunningTaskInfo task=new ActivityManager.RunningTaskInfo();
        ActivityTaskManager.tasks=List.of(task);
        assert foreground.get()==null;
        task.topActivity=new ComponentName("example.photo");
        assert "example.photo".equals(foreground.get());
        task.topActivity=new ComponentName("example.map");
        assert "example.map".equals(foreground.get());
        task.visible=false;
        assert foreground.get()==null;
        task.visible=true;
        ActivityTaskManager.unavailable=true;
        assert foreground.get()==null;
        ActivityTaskManager.unavailable=false;
        assert "example.map".equals(foreground.get());
    }
    public static void main(String[] args){
        foreground();
        Context context=new Context();
        Options opt=new Options(context);
        PenBridge b=new PenBridge(context,(code,msg)->states++,(k,x,y,t)->points++);
        b.restart(opt);
        Handler.advance(0);
        assert b.ready() && Shizuku.binds==1 && IPenWatcher.mask==Gestures.HELD;
        assert IPenWatcher.protectWriting && !IPenWatcher.longerGap;
        IPenListener initial=IPenWatcher.listener;
        initial.point(1,.2f,.3f,0,0);Handler.advance(0);assert points==1;
        opt.select(Gestures.HELD,false);b.restart(opt);
        assert Shizuku.unbinds==1 && !b.ready();
        Handler.advance(25);
        opt.setBlocked(Gestures.HELD,"example.one",true);
        opt.setBlocked(Gestures.TIP,"example.two",true);
        opt.select(Gestures.HELD,true);b.restart(opt);
        Handler.advance(25);
        opt.allowAll(Gestures.TIP);
        opt.setBlocked(Gestures.TIP,"example.four",true);
        opt.select(Gestures.HELD,false);
        opt.protectWriting(false);
        opt.longerGap(true);
        opt.select(Gestures.TIP,true);b.restart(new Options(context));
        int count=states;
        initial.state(7,"old");initial.point(1,.2f,.3f,0,0);
        Handler.advance(299);
        assert !b.ready() && points==1 && count==states && Shizuku.binds==1;
        Handler.advance(1);
        assert b.ready() && Shizuku.binds==2 && IPenWatcher.mask==Gestures.TIP;
        assert !IPenWatcher.protectWriting && IPenWatcher.longerGap;
        opt.protectWriting(true);
        assert List.of(IPenWatcher.tip).equals(List.of("example.four"));
        opt.select(Gestures.HELD,true);b.restart(opt);
        Handler.advance(350);
        assert b.ready() && Shizuku.binds==3 && IPenWatcher.mask==Gestures.ALL;
        assert IPenWatcher.protectWriting && IPenWatcher.longerGap;
        assert List.of(IPenWatcher.held).equals(List.of("example.one"));
        opt.enabled(false);b.restart(opt);
        Handler.advance(6500);assert !b.ready() && Shizuku.binds==3;
        opt.enabled(true);b.restart(opt);Handler.advance(0);
        assert b.ready() && IPenWatcher.mask==Gestures.ALL;
        // Late callbacks must never clear the next first tap or acknowledge
        // or cancel a different pinch, including in the exact same app.
        IPenListener live=IPenWatcher.listener;
        live.point(PenFilter.SECOND,.5f,.5f,0,1);
        live.state(PenFilter.LIFT,"");
        live.point(PenFilter.HELD_TAP,.5f,.5f,0,1);
        Handler.advance(0);
        count=states;
        live.output(1,PenFilter.LOST,"");
        live.point(PenFilter.SECOND,.5f,.5f,0,2);
        live.output(1,9,"Delayed rejection");
        live.output(1,18,"");
        initial.output(2,9,"Old connection");
        live.point(PenFilter.DRAG,.5f,.4f,0,1);
        int before=points;
        Handler.advance(0);
        assert states==count && points==before+1;
        Pinch pinch=Pinch.create(540,900,0,0,1080,1800,2f,100,false,120,80);
        assert pinch.move(540,870);
        assert b.send(Pinch.BEGIN,pinch) && IPenWatcher.sentStroke==2;
        live.output(2,18,"");
        live.state(PenFilter.LIFT,"");
        live.output(2,PenFilter.LOST,"");
        Handler.advance(0);
        assert states==count+2 && !b.send(Pinch.MOVE,pinch);
        opt.select(Gestures.TIP,false);b.restart(opt);
        b.close();Handler.advance(6500);
        assert !b.ready() && Shizuku.binds==4 && Shizuku.unbinds==4;
        System.out.println("Bridge passed foreground package checks, filter refresh, rapid off/on, stale callbacks and shutdown.");
    }
}
