package dev.penzoom;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Region;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.widget.Toast;

/** Only the small transparent pen target accepts input. The optional
 * pinch guide is a separate, non-interactive window. */
public final class ZoomService extends AccessibilityService {
    static ZoomService current;
    private final Handler h=new Handler(Looper.getMainLooper());
    private Options opt;
    private PenBridge bridge;
    private WindowManager wm;
    private Context overlayContext;
    private Pinch pinch;
    private View pad;
    private PinchGuide guide;
    private int pendingTrigger;
    // Setup-only session totals distinguish a missed double tap from
    // Android accepting input that an app did not act on. Never persisted.
    int detectedCount,acceptedCount;
    private boolean registered,waitingForRegion,padTouched,accepted,sent;
    private int rotation;
    private Rect displayBounds;
    private long pendingSince=-1,lastContact;
    String connection="Waiting for Shizuku",penStatus="Off",last="Ready for a test.";
    boolean watching;
    boolean strokeActive(){return pinch!=null;}
    boolean online(){return bridge!=null && bridge.ready();}
    private static long now(){return android.os.SystemClock.uptimeMillis();}

    private final Runnable expire=()->{if(pendingSince>=0 && pinch==null)stop(false);};
    // Heartbeats keep a stationary stroke alive without injecting movement.
    private final Runnable watchdog=new Runnable(){
        @Override public void run(){
            if(pinch==null)return;
            if(!safe() || !online() || now()-lastContact>850 ||
                    (pinch.open() && !bridge.send(Pinch.ALIVE,pinch))){
                stop(true);return;
            }
            h.postDelayed(this,250);
        }
    };
    private final BroadcastReceiver screen=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){stop(true);}
    };
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        if(current==this)return;
        opt=new Options(this);
        try{
            overlayContext=createWindowContext(getSystemService(DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY),WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,null);
            wm=overlayContext.getSystemService(WindowManager.class);
        }catch(RuntimeException ex){
            overlayContext=this;
            wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        }
        registerReceiver(screen,new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);
        registered=true;
        current=this;
        bridge=new PenBridge(this,this::onBridge,this::onPoint);
        reconnect();
    }
    void filtersChanged(){
        // Invalidate the old listener as well as any pending contact. Rapid
        // edits during the rebind delay all use the latest saved settings.
        if(current==this && opt.triggers()!=0)reconnect();
    }
    void reconnect(){
        stop(true);watching=false;
        detectedCount=acceptedCount=0;
        last="Ready for a test.";
        penStatus=opt.triggers()!=0?"Checking the S Pen…":"Off";
        bridge.restart(opt);
    }
    private boolean safe(){
        return getSystemService(PowerManager.class).isInteractive() &&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private boolean canStartTap(){
        return current==this && watching && opt.triggers()!=0 && safe() && online() && pinch==null &&
            !getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();
    }
    private void onBridge(int code,String text){
        switch(code){
            case 0:connection=text;break;
            case 7:connection="Connected";break;
            case 8:
                connection=text;penStatus="Disconnected";watching=false;stop(true);break;
            case 9:
                stop(true);last=text;
                Toast.makeText(this,text,Toast.LENGTH_SHORT).show();break;
            case 18:
                // A successful input dispatcher result is distinct from a MOVE
                // reaching the app. Practice measures that separately.
                if(sent && pinch!=null && !accepted){
                    accepted=true;
                    acceptedCount++;
                    last="Android accepted the pinch.";
                }
                break;
            case PenFilter.READY:
                watching=true;penStatus=text;break;
            case PenFilter.HOVER:
                if(watching && pinch==null)penStatus="S Pen in range";
                break;
            case PenFilter.PRESSED:
                if(watching && pinch==null && opt.selected(Gestures.HELD))penStatus="Button held  ·  Double-tap to zoom";
                break;
            case PenFilter.ERROR:
                watching=false;penStatus=text;stop(true);break;
            case PenFilter.TOUCHING:
                lastContact=now();break;
            case PenFilter.LIFT:case PenFilter.RELEASED:case PenFilter.EXPIRED:case PenFilter.OUT:
                stop(false);break;
            case PenFilter.LOST:
                stop(true);break;
        }
    }

    private WindowManager.LayoutParams layout(int width,int height){
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH|
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(width,height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT);
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        return lp;
    }
    // Reserve only the area of the first screen tap for a possible second tap.
    private boolean offerPad(float x,float y){
        removePad();
        try{
            WindowMetrics metrics=wm.getCurrentWindowMetrics();
            displayBounds=new Rect(metrics.getBounds());
            rotation=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRotation();
            Rect usable=new Rect(displayBounds);
            usable.inset(metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()));
            int cx=Math.round(screenX(x,y)),cy=Math.round(screenY(x,y));
            if(!usable.contains(cx,cy))return false;
            // Match the digitizer's 7.5% radial tolerance with a little
            // extra space for calibration differences at the edges.
            int radius=Math.round(Math.min(displayBounds.width(),displayBounds.height())*.08f);
            int left=Math.max(usable.left,cx-radius),top=Math.max(usable.top,cy-radius);
            WindowManager.LayoutParams padLayout=layout(Math.min(usable.right,cx+radius+1)-left,
                    Math.min(usable.bottom,cy+radius+1)-top);
            padLayout.x=left-displayBounds.left;
            padLayout.y=top-displayBounds.top;
            padLayout.setTitle("S-Pen Zoom input");
            pad=new View(overlayContext){
                @Override public boolean onTouchEvent(MotionEvent event){
                    if(this!=pad)return false;
                    // Do not infer button state or physical lift from framework
                    // flags or CANCEL. Samsung may transform those events.
                    // Only PenFrames can authorize, move or finish a pinch.
                    if(event.getPointerCount()==1 && event.getToolType(0)==MotionEvent.TOOL_TYPE_STYLUS){
                        padTouched=true;
                        return true;
                    }
                    if(pinch==null)stop(true);
                    return false;
                }
            };
            pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            wm.addView(pad,padLayout);
            return true;
        }catch(RuntimeException ex){removePad();return false;}
    }
    private void removePad(){
        waitingForRegion=padTouched=false;
        if(pad==null)return;
        View old=pad;pad=null;
        try{wm.removeViewImmediate(old);}catch(RuntimeException ignored){}
    }
    // Binder's raw SECOND can precede Android's view callback. Allow the
    // dispatch to settle before closing the region to any *new* touches.
    // A raw stroke may also be the only signal on a vendor pen shortcut.
    private void prepareFingers(View receiver,Pinch stroke){
        if(receiver!=pad || stroke!=pinch)return;
        try{
            AttachedSurfaceControl surface=receiver.getRootSurfaceControl();
            if(surface==null)throw new IllegalStateException();
            surface.setTouchableRegion(new Region());
            receiver.postOnAnimation(()->{
                if(receiver!=pad || stroke!=pinch)return;
                receiver.postOnAnimation(()->{
                    if(receiver!=pad || stroke!=pinch)return;
                    waitingForRegion=false;
                    if(stroke.active())transmit();
                });
            });
        }catch(RuntimeException ex){
            stop(true);last="Could not separate the pen and fingers.";
        }
    }
    private void onPoint(int kind,float x,float y,long time){
        if(!watching || !Float.isFinite(x+y) || x<0 || y<0 || x>1 || y>1)return;
        long age=now()-time;
        int trigger=switch(kind){
            case PenFilter.TAP -> Gestures.TIP;
            case PenFilter.HELD_TAP -> Gestures.HELD;
            default -> 0;
        };
        if(trigger!=0){
            int window=PenFilter.TAP_WINDOW_MS;
            if(age<0 || age>=window || (opt.triggers()&trigger)==0 || !canStartTap())return;
            if(pendingTrigger!=0)stop(true);
            if(!offerPad(x,y)){last="Try nearer the center of the screen.";return;}
            pendingSince=time;
            pendingTrigger=trigger;
            penStatus=trigger==Gestures.HELD?"First tap  ·  Keep the button held":
                    "First tap  ·  Tap again and drag";
            h.removeCallbacks(expire);
            h.postDelayed(expire,Math.max(0,time+window-now()));
            return;
        }
        if(kind==PenFilter.SECOND){
            if(pinch!=null)return;
            if(pendingSince<0 || time<pendingSince || time-pendingSince>=PenFilter.TAP_WINDOW_MS ||
                    (opt.triggers()&pendingTrigger)==0 || pad==null || age<0 || age>180 || !canStartTap()){
                stop(true);return;
            }
            h.removeCallbacks(expire);
            pendingSince=-1;
            pendingTrigger=0;
            startStroke(x,y);
            return;
        }
        if(kind==PenFilter.DRAG && pinch!=null && age>=0 && age<250){
            lastContact=now();
            if(pinch.move(screenX(x,y),screenY(x,y)) && !waitingForRegion)transmit();
        }
    }
    private float screenX(float x,float y){
        return displayBounds.left+TipTracker.screenX(x,y,rotation)*(displayBounds.width()-1);
    }
    private float screenY(float x,float y){
        return displayBounds.top+TipTracker.screenY(x,y,rotation)*(displayBounds.height()-1);
    }
    private void startStroke(float x,float y){
        try{
            WindowMetrics m=wm.getCurrentWindowMetrics();
            displayBounds=new Rect(m.getBounds());
            rotation=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRotation();
            Rect bounds=new Rect(displayBounds);
            Insets sys=m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|
                    WindowInsets.Type.displayCutout());
            bounds.inset(sys);
            Rect gestureFree=new Rect(displayBounds);
            gestureFree.inset(m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures()));
            float density=overlayContext.getResources().getDisplayMetrics().density;
            ViewConfiguration config=ViewConfiguration.get(overlayContext);
            pinch=Pinch.create(screenX(x,y),screenY(x,y),
                    new Pinch.Bounds(bounds.left,bounds.top,bounds.right,bounds.bottom),
                    new Pinch.Bounds(gestureFree.left,gestureFree.top,gestureFree.right,gestureFree.bottom),
                    density,opt.sense(),opt.reverse(),config.getScaledMinimumScalingSpan(),
                    config.getScaledDoubleTapSlop());
            if(pinch==null){stop(true);last="Start farther from the edge.";return;}
            lastContact=now();
            detectedCount++;
            sent=accepted=false;
            waitingForRegion=true;
            h.postDelayed(watchdog,250);
            penStatus="Zoom gesture detected";
            last="Drag sideways or vertically to zoom.";
            final View receiver=pad;
            final Pinch stroke=pinch;
            if(padTouched)prepareFingers(receiver,stroke);
            else receiver.postOnAnimation(()->prepareFingers(receiver,stroke));
        }catch(RuntimeException ex){
            stop(true);last="Could not start the pinch. Reconnect S-Pen Zoom.";
        }
    }
    private void transmit(){
        if(!online() || (!pinch.open() && !safe()) || !pinch.flush(bridge)){
            stop(true);return;
        }
        if(!sent && opt.showPinchGuide())showGuide();
        if(guide!=null)guide.invalidate();
        sent=true;
        if(!accepted)last="Waiting for Android to accept the pinch.";
    }
    private void showGuide(){
        // One stationary strip spans both fingers' travel. Only its pixels
        // change during a drag, so it never needs an input region or relayout.
        try{
            float d=overlayContext.getResources().getDisplayMetrics().density;
            int edge=(int)Math.ceil(11*d),span=(int)Math.ceil(pinch.max);
            int halfW=edge+(pinch.vertical?0:span),halfH=edge+(pinch.vertical?span:0);
            int left=Math.round(pinch.cx)-halfW,top=Math.round(pinch.cy)-halfH;
            WindowManager.LayoutParams lp=layout(2*halfW,2*halfH);
            lp.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            lp.x=left-displayBounds.left;
            lp.y=top-displayBounds.top;
            lp.setTitle("S-Pen Zoom pinch circles");
            guide=new PinchGuide(overlayContext,pinch,left,top,d);
            wm.addView(guide,lp);
        }catch(RuntimeException ex){
            // Never cancel or retry a pinch just because the guide is unavailable.
            removeGuide();
        }
    }
    private void removeGuide(){
        if(guide==null)return;
        PinchGuide old=guide;guide=null;
        try{wm.removeViewImmediate(old);}catch(RuntimeException ignored){}
    }
    void stop(boolean abort){
        h.removeCallbacks(expire);
        h.removeCallbacks(watchdog);
        pendingSince=-1;pendingTrigger=0;
        Pinch old=pinch;pinch=null;
        if(old!=null){
            if(bridge!=null)old.finish(bridge,abort);
            last=abort?"Gesture interrupted.":!old.active()?"No drag detected.":
                    !sent?"Lifted before the pinch started.":accepted?"Android accepted the pinch.":
                    "No pinch confirmation from Android.";
        }
        removeGuide();
        if(watching)penStatus="S Pen ready";
        removePad();
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);stop(true);}
    @Override public void onInterrupt(){stop(true);}
    @Override public void onAccessibilityEvent(AccessibilityEvent event){}
    private void cleanup(){
        if(current==this)current=null;
        stop(true);
        if(registered){unregisterReceiver(screen);registered=false;}
        if(bridge!=null){bridge.close();bridge=null;}
        h.removeCallbacksAndMessages(null);
    }
    @Override public boolean onUnbind(Intent i){cleanup();return super.onUnbind(i);}
    @Override public void onDestroy(){cleanup();super.onDestroy();}
}
