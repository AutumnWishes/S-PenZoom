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

/** The physical pen drives zoom. The only temporary window is the small
 * transparent input target for the next pen contact. It draws nothing. */
public final class ZoomService extends AccessibilityService {
    static ZoomService current;
    private final Handler h=new Handler(Looper.getMainLooper());
    private Options opt;
    private PenBridge bridge;
    private WindowManager wm;
    private Context overlayContext;
    private Pinch pinch;
    private View pad;
    private WindowManager.LayoutParams padLayout;
    private Rect usable;
    private int padRadius,padX,padY,pendingTrigger;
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
        penStatus=opt.triggers()!=0?"Checking the S Pen…":"Off";
        bridge.restart(opt);
    }
    private boolean safe(){
        return getSystemService(PowerManager.class).isInteractive() &&
            !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    private boolean canArm(){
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
                if(sent && pinch!=null){
                    accepted=true;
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
    // Both shortcuts and screen taps use a small, short-lived window to
    // separate the physical pen from the app that will receive the pinch.
    private void placePad(int cx,int cy){
        padX=cx;padY=cy;
        int left=Math.max(usable.left,cx-padRadius),top=Math.max(usable.top,cy-padRadius);
        padLayout.width=Math.min(usable.right,cx+padRadius+1)-left;
        padLayout.height=Math.min(usable.bottom,cy+padRadius+1)-top;
        padLayout.x=left-displayBounds.left;padLayout.y=top-displayBounds.top;
    }
    private boolean insidePad(int x,int y){
        if(padLayout==null)return false;
        int dx=x-displayBounds.left-padLayout.x;
        int dy=y-displayBounds.top-padLayout.y;
        return dx>=0 && dy>=0 && dx<padLayout.width && dy<padLayout.height;
    }
    private void followHover(float x,float y){
        if(pad==null || padTouched || pendingTrigger!=Gestures.CLICKS)return;
        int cx=Math.round(screenX(x,y)),cy=Math.round(screenY(x,y));
        if(!usable.contains(cx,cy)){stop(true);return;}
        // Avoid moving the window for small hover jitter. The arm timer
        // belongs to the original second click and is never reset here.
        if(Math.max(Math.abs(cx-padX),Math.abs(cy-padY))<padRadius/3)return;
        try{
            placePad(cx,cy);
            wm.updateViewLayout(pad,padLayout);
        }catch(RuntimeException ex){stop(true);last="Could not follow the pen.";}
    }
    private boolean offerPad(float x,float y){
        removePad();
        try{
            WindowMetrics metrics=wm.getCurrentWindowMetrics();
            displayBounds=new Rect(metrics.getBounds());
            rotation=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRotation();
            usable=new Rect(displayBounds);
            usable.inset(metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()));
            int cx=Math.round(screenX(x,y)),cy=Math.round(screenY(x,y));
            if(!usable.contains(cx,cy))return false;
            // Match the digitizer's 7.5% radial tolerance with a little
            // extra space for calibration differences at the edges.
            padRadius=Math.round(Math.min(displayBounds.width(),displayBounds.height())*.08f);
            padLayout=layout(padRadius*2+1,padRadius*2+1);
            placePad(cx,cy);
            padLayout.setTitle("Pen Zoom input");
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
        padLayout=null;usable=null;
        padX=padY=padRadius=0;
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
            case PenFilter.ARM -> Gestures.CLICKS;
            default -> 0;
        };
        if(trigger!=0){
            int window=trigger==Gestures.CLICKS?PenFilter.ARM_WINDOW_MS:PenFilter.TAP_WINDOW_MS;
            if(age<0 || age>=window || (opt.triggers()&trigger)==0 || !canArm())return;
            if(pendingTrigger!=0)stop(true);
            if(!offerPad(x,y)){last="Try nearer the center of the screen.";return;}
            pendingSince=time;
            pendingTrigger=trigger;
            penStatus=switch(trigger){
                case Gestures.CLICKS -> "Button clicked twice  ·  Touch and drag";
                case Gestures.HELD -> "First tap  ·  Keep the button held";
                default -> "First tap  ·  Tap again and drag";
            };
            h.removeCallbacks(expire);
            h.postDelayed(expire,Math.max(0,time+window-now()));
            return;
        }
        if(kind==PenFilter.ARM_MOVE){
            if(pendingTrigger==Gestures.CLICKS && time>=pendingSince && age>=0 && age<180 &&
                    now()-pendingSince<PenFilter.ARM_WINDOW_MS)followHover(x,y);
            return;
        }
        if(kind==PenFilter.SECOND || kind==PenFilter.ARM_CONTACT){
            if(pinch!=null)return;
            boolean clicked=kind==PenFilter.ARM_CONTACT;
            int window=clicked?PenFilter.ARM_WINDOW_MS:PenFilter.TAP_WINDOW_MS;
            if(pendingSince<0 || time<pendingSince || time-pendingSince>=window ||
                    clicked!=(pendingTrigger==Gestures.CLICKS) || (opt.triggers()&pendingTrigger)==0 ||
                    pad==null || age<0 || age>180 || !canArm()){
                stop(true);return;
            }
            // A jump too large to have reached the temporary pen window
            // would send the drag to the underlying app. Don't inject there.
            if(clicked && !padTouched && !insidePad(Math.round(screenX(x,y)),Math.round(screenY(x,y)))){
                stop(true);last="Hover over the zoom point before touching.";return;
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
            float density=overlayContext.getResources().getDisplayMetrics().density;
            ViewConfiguration config=ViewConfiguration.get(overlayContext);
            pinch=Pinch.create(screenX(x,y),screenY(x,y),bounds.left,bounds.top,bounds.right,bounds.bottom,
                    density,opt.sense(),opt.reverse(),config.getScaledMinimumScalingSpan(),
                    config.getScaledDoubleTapSlop());
            if(pinch==null){stop(true);last="Start farther from the edge.";return;}
            lastContact=now();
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
            stop(true);last="Could not start the pinch. Reconnect Pen Zoom.";
        }
    }
    private void transmit(){
        if(!online() || (!pinch.open() && !safe()) || !pinch.flush(bridge)){
            stop(true);return;
        }
        sent=true;
        if(!accepted)last="Waiting for Android to accept the pinch.";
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
