package dev.penzoom;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;
import java.util.function.LongPredicate;

/** Only loaded in the separate Shizuku worker. No command channel for keys, taps, or scripts. */
final class LiveOutput {
    private final IPenListener listener;
    private final Object manager;
    private final Method inject;
    private final HandlerThread thread=new HandlerThread("Pinch");
    private final Handler h;
    // Leave both fingers up for just over one 60 Hz frame by default.
    // Slower apps can use the previous interval for a 30 Hz sample.
    private final int restartGapMs;
    private long down,ownerStroke,restartAfter;
    private int count;
    private float x,y,r,base;
    private boolean axis,positive,firstMove;
    private volatile boolean closed;
    private final MotionEvent.PointerProperties[] properties=new MotionEvent.PointerProperties[2];
    private final MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[2];

    private final LongPredicate canBegin;

    LiveOutput(IPenListener listener,LongPredicate canBegin) throws Exception {
        this(listener,canBegin,false);
    }
    LiveOutput(IPenListener listener,LongPredicate canBegin,boolean longerGap) throws Exception {
        restartGapMs=longerGap?35:18;
        this.listener=listener;
        this.canBegin=canBegin;
        Class<?> type=Class.forName("android.hardware.input.InputManagerGlobal");
        manager=type.getMethod("getInstance").invoke(null);
        inject=type.getMethod("injectInputEvent",InputEvent.class,int.class);
        for(int i=0;i<2;i++) {
            properties[i]=new MotionEvent.PointerProperties();
            properties[i].id=i;
            properties[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            coords[i]=new MotionEvent.PointerCoords();
            coords[i].size=0.065f;
        }
        thread.start();
        h=new Handler(thread.getLooper());
    }
    private void event(int action,int n,boolean verify) throws Exception {
        for(int i=0;i<n;i++) {
            float delta=(i==0)==positive?r:-r;
            coords[i].x=x+(axis?0:delta);
            coords[i].y=y+(axis?delta:0);
            coords[i].pressure=(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL
                    || (action & 255)==MotionEvent.ACTION_POINTER_UP && i==1)?0:1;
        }
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,n,properties,coords,
            0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        try {
            if (!Boolean.TRUE.equals(inject.invoke(manager,e,verify?1:0)))
                throw new IllegalStateException("Dispatch rejected");
        } finally { e.recycle(); }
    }
    private void error(String text) {
        try {listener.output(ownerStroke,9,text);} catch(RemoteException ignored){}
    }
    private final Runnable expired=()->{
        synchronized(this){
            if(count>0){abort();error("Pinch ended after input stopped.");}
        }
    };
    private void abort() {
        h.removeCallbacks(expired);
        if(count>0) try {event(MotionEvent.ACTION_CANCEL,count,true);}
            catch(Exception ignored){}
        count=0;
    }
    void submit(int phase,long sent,float cx,float cy,boolean vertical,boolean firstPositive,float radius,long stroke) {
        if(!closed) h.post(()->{
            // A frame-based recipient can otherwise mistake resetting the
            // finger span for motion in the opposite direction. Wait only
            // on this output thread, with both fingers up and no lock held.
            if(phase==Pinch.BEGIN && stroke==ownerStroke){
                long gap=restartAfter-SystemClock.uptimeMillis();
                if(gap>0)SystemClock.sleep(gap);
            }
            // frame checks closure, the physical tip and focus after the gap.
            frame(phase,sent,cx,cy,vertical,firstPositive,radius,stroke);
        });
    }
    private synchronized void frame(int phase,long sent,float cx,float cy,boolean vertical,boolean firstPositive,float radius,long stroke){
        if(closed || stroke<=0)return;
        if(phase==Pinch.BEGIN){
            // The physical tip can already be up, or a later stroke can be
            // in progress. Check ownership before touching any open pair.
            if(!canBegin.test(stroke)){
                try {listener.output(stroke,PenFilter.LOST,"");} catch(RemoteException ignored){}
                return;
            }
            abort();
            ownerStroke=stroke;
            restartAfter=0;
        }else if(stroke!=ownerStroke)return;
        long now=SystemClock.uptimeMillis();
        if(phase==Pinch.CANCEL) {abort();return;}
        if(now-sent>380 || sent>now+30) {
            if (count>0 || phase==Pinch.BEGIN){
                abort();error("Input stalled. Try a fresh drag.");
            }
            return;
        }
        try {
            if(phase==Pinch.BEGIN) {
                if(!Float.isFinite(cx+cy+radius)||cx<0||cy<0||cx>10000||cy>10000||
                        radius<12||radius>1300||(vertical?cy:cx)<radius) {
                    error("Invalid starting pinch position. Try closer to the center.");return;
                }
                x=cx;y=cy;axis=vertical;positive=firstPositive;base=r=radius;down=SystemClock.uptimeMillis();
                firstMove=true;
                count=1;
                event(MotionEvent.ACTION_DOWN,1,true);
                count=2;
                event(MotionEvent.ACTION_POINTER_DOWN | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,true);
            } else if(count==2 && phase==Pinch.MOVE) {
                if(!Float.isFinite(radius)||radius<base*0.3f||radius>base*3.1f||
                        radius>(axis?y:x)+0.1f) {abort();error("Invalid pinch distance.");return;}
                r=radius;
                // Verify the first movement of each finger pair with Android.
                // The receiving app still decides whether to act on the pinch.
                event(MotionEvent.ACTION_MOVE,2,firstMove);
                if(firstMove){
                    firstMove=false;
                    listener.output(ownerStroke,18,"");
                }
            } else if(count==2 && phase==Pinch.END) {
                // Verify both lifts. If one fails, cancel exactly the contacts
                // that are still down before the next pinch can start.
                event(MotionEvent.ACTION_POINTER_UP | (1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,true);
                count=1;
                event(MotionEvent.ACTION_UP,1,true);
                count=0;
                restartAfter=SystemClock.uptimeMillis()+restartGapMs;
            }
            h.removeCallbacks(expired);
            if(count>0) h.postDelayed(expired,1300);
        } catch(Exception | LinkageError ex) {
            abort();
            error("Touch output rejected. Check Shizuku and test outside protected screens.");
        }
    }
    synchronized void close(){
        closed=true;
        h.removeCallbacksAndMessages(null);
        abort();thread.quit();
    }
}
