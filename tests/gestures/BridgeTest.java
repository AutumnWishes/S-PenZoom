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
        IPenListener initial=IPenWatcher.listener;
        initial.point(1,.2f,.3f,0);Handler.advance(0);assert points==1;
        opt.select(Gestures.HELD,false);b.restart(opt);
        assert Shizuku.unbinds==1 && !b.ready();
        Handler.advance(25);
        opt.allow(Gestures.HELD,"example.one",false);
        opt.allow(Gestures.TIP,"example.two",false);
        opt.allow(Gestures.CLICKS,"example.three",false);
        opt.select(Gestures.CLICKS,true);b.restart(opt);
        Handler.advance(25);
        opt.allowAll(Gestures.CLICKS);
        opt.allow(Gestures.CLICKS,"example.four",false);
        opt.select(Gestures.TIP,true);b.restart(opt);
        int count=states;
        initial.state(7,"old");initial.point(1,.2f,.3f,0);
        Handler.advance(299);
        assert !b.ready() && points==1 && count==states && Shizuku.binds==1;
        Handler.advance(1);
        assert b.ready() && Shizuku.binds==2 && IPenWatcher.mask==(Gestures.TIP|Gestures.CLICKS);
        assert List.of(IPenWatcher.tip).equals(List.of("example.two"));
        assert List.of(IPenWatcher.clicks).equals(List.of("example.four"));
        opt.select(Gestures.HELD,true);b.restart(opt);
        Handler.advance(350);
        assert b.ready() && Shizuku.binds==3 && IPenWatcher.mask==Gestures.ALL;
        assert List.of(IPenWatcher.held).equals(List.of("example.one"));
        opt.enabled(false);b.restart(opt);
        Handler.advance(6500);assert !b.ready() && Shizuku.binds==3;
        opt.enabled(true);b.restart(opt);Handler.advance(0);
        assert b.ready() && IPenWatcher.mask==Gestures.ALL;
        opt.select(Gestures.TIP,false);b.restart(opt);
        b.close();Handler.advance(6500);
        assert !b.ready() && Shizuku.binds==4 && Shizuku.unbinds==4;
        System.out.println("Bridge passed foreground package checks, filter refresh, rapid off/on, stale callbacks and shutdown.");
    }
}
