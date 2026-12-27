from pathlib import Path
def stub(path,content):
    p=Path('stub/'+path+'.java'); p.parent.mkdir(parents=True,exist_ok=True)
    p.write_text('package '+path.rsplit('/',1)[0].replace('/','.')+';\n'+content+'\n')
stub('android/os/Looper','public class Looper{public static Looper getMainLooper(){return new Looper();}}')
stub('android/os/SystemClock','public class SystemClock {public static long uptimeMillis(){return Handler.now;}public static long elapsedRealtime(){return Handler.now;}}')
stub('android/os/PowerManager','public class PowerManager {public boolean isInteractive(){return true;}}')
stub('android/os/Handler','''
import java.util.*;
public class Handler {
    static class Event {final long at; final Runnable task; final Handler owner; final long order;
        Event(long t,Runnable r,Handler h){at=t;task=r;owner=h;order=counter++;}}
    public static long now=60000, counter;
    static final PriorityQueue<Event> queue=new PriorityQueue<>(Comparator.comparingLong((Event e)->e.at).thenComparingLong(e->e.order));
    public Handler(Looper l) {}
    public boolean postDelayed(Runnable r,long delay){return queue.add(new Event(now+Math.max(0,delay),r,this));}
    public boolean post(Runnable r){return postDelayed(r,0);}
    public boolean postAtTime(Runnable r,long time){return postDelayed(r,time-now);}
    public void removeCallbacks(Runnable r){queue.removeIf(e->e.owner==this&&e.task==r);}
    public void removeCallbacksAndMessages(Object all){queue.removeIf(e->e.owner==this);}
    public static void advance(long delta){long target=now+delta, iterations=0;
     while(!queue.isEmpty()&&queue.peek().at<=target){if(++iterations>20000)throw new AssertionError("timer loop");Event e=queue.remove();now=e.at;e.task.run();}
     now=target;}
    public static void clear(){queue.clear();now+=50000;}
}''')
stub('android/content/SharedPreferences','''
import java.util.*;
public class SharedPreferences {
 final Map<String,Object> v=new HashMap<>();
 public boolean contains(String key){return v.containsKey(key);}
 public boolean getBoolean(String key,boolean def){return (Boolean)v.getOrDefault(key,def);}
 public int getInt(String key,int def){return (Integer)v.getOrDefault(key,def);}
 @SuppressWarnings("unchecked")
 public Set<String> getStringSet(String key,Set<String> def){return (Set<String>)v.getOrDefault(key,def);}
 public SharedPreferences edit(){return this;}
 public SharedPreferences putBoolean(String key,boolean value){v.put(key,value);return this;}
 public SharedPreferences putInt(String key,int value){v.put(key,value);return this;}
 public SharedPreferences putStringSet(String key,Set<String> value){
   if(value==null)v.remove(key);else v.put(key,new HashSet<>(value));
   return this;
 }
 public SharedPreferences remove(String key){v.remove(key);return this;}
 public void apply(){}
}''')
stub('android/content/Context','''
import android.view.*;
import android.content.res.Resources;
public class Context {
 public static final int MODE_PRIVATE=0,RECEIVER_NOT_EXPORTED=4;
 public static final String WINDOW_SERVICE="window";
 public int launches;
 public static BroadcastReceiver screen;
 final SharedPreferences prefs=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
 public <T> T getSystemService(Class<T> klass){try{return klass.getDeclaredConstructor().newInstance();}catch(Exception e){throw new AssertionError(e);}}
 public Object getSystemService(String name){return new WindowManager();}
 public Context createWindowContext(Display display,int type,Object bundle){return this;}
 public Display getDisplay(){return new Display();}
 public Resources getResources(){return new Resources();}
 public void registerReceiver(BroadcastReceiver b,IntentFilter f,int flags){screen=b;}
 public void unregisterReceiver(BroadcastReceiver b){screen=null;}
 public void startActivity(Intent i){launches++;}
}''')
stub('android/content/Intent','public class Intent {public Intent(Context c,Class<?> cls){} public Intent addFlags(int flags){return this;} public static final String ACTION_SCREEN_OFF="off";public static final int FLAG_ACTIVITY_NEW_TASK=1;}')
stub('android/content/IntentFilter','public class IntentFilter {public IntentFilter(String s){}}')
stub('android/content/BroadcastReceiver','public abstract class BroadcastReceiver{public abstract void onReceive(Context c,Intent i);}')
stub('android/content/res/Configuration','public class Configuration{}')
stub('android/content/res/Resources','public class Resources{public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}}')
stub('android/util/DisplayMetrics','public class DisplayMetrics{public int widthPixels=1440,heightPixels=3120;public float density=3.5f;}')
stub('android/app/KeyguardManager','public class KeyguardManager{public static boolean locked;public boolean isKeyguardLocked(){return locked;}}')
stub('android/accessibilityservice/AccessibilityServiceInfo','public class AccessibilityServiceInfo {int sources;public int getMotionEventSources(){return sources;}public void setMotionEventSources(int i){sources=i;}}')
stub('android/accessibilityservice/AccessibilityService','''import android.content.*;import android.content.res.*;import android.view.*;import android.view.accessibility.*;
public class AccessibilityService extends Context {
 final AccessibilityServiceInfo info=new AccessibilityServiceInfo();public AccessibilityServiceInfo getServiceInfo(){return info;}
 public void setServiceInfo(AccessibilityServiceInfo i){if(i!=info)throw new AssertionError();}
 protected void onServiceConnected(){} public void onMotionEvent(MotionEvent e){} public void onConfigurationChanged(Configuration c){}
 public void onInterrupt(){} public void onAccessibilityEvent(AccessibilityEvent e){} public boolean onUnbind(Intent i){return true;}public void onDestroy(){}
 public void disableSelf(){throw new AssertionError();}
}''')
stub('android/view/accessibility/AccessibilityManager','public class AccessibilityManager{public boolean isTouchExplorationEnabled(){return false;}}')
stub('android/view/accessibility/AccessibilityEvent','public class AccessibilityEvent{}')
stub('android/view/Display','public class Display {public static final int DEFAULT_DISPLAY=0;public static int rotation;public int getRotation(){return rotation;}}')
stub('android/hardware/display/DisplayManager','public class DisplayManager {public android.view.Display getDisplay(int id){return new android.view.Display();}}')
stub('android/view/WindowManager','''
public class WindowManager{
 public static Object current; public static int flags,type,width,height;
 public static View pad,guide;
 public static LayoutParams landing,guideLayout;
 public static boolean rejectGuide;
 public WindowMetrics getCurrentWindowMetrics(){return new WindowMetrics();}
 public void addView(Object v,LayoutParams lp){
  if(lp.width<=0 || lp.height<=0 || Math.min(lp.width,lp.height)>=250)
   throw new AssertionError("unexpected display overlay");
  if((lp.flags&LayoutParams.FLAG_NOT_TOUCHABLE)!=0){
   if(guide!=null || pad==null || pad.surface.accepts)throw new AssertionError("unexpected guide");
   if(rejectGuide)throw new SecurityException("guide window denied");
   guide=(View)v;guideLayout=lp;return;
  }
  if(pad!=null)throw new AssertionError("two input windows");
  pad=(View)v;landing=lp;
 }
 public void removeViewImmediate(Object v){
  if(v==guide){guide=null;guideLayout=null;return;}
  if(v==pad){pad=null;landing=null;return;}
  if(rejectGuide)throw new IllegalArgumentException("window not attached");
  if(current!=v)throw new AssertionError("unexpected removal");current=null;
 }
 public static class LayoutParams {
 public static final int TYPE_ACCESSIBILITY_OVERLAY=1,FLAG_NOT_FOCUSABLE=2,FLAG_NOT_TOUCH_MODAL=4,FLAG_LAYOUT_IN_SCREEN=8,FLAG_SPLIT_TOUCH=16,FLAG_NOT_TOUCHABLE=32,LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS=1;
 public int layoutInDisplayCutoutMode,gravity,x,y,width,height,flags;
 public LayoutParams(int w,int h,int type,int flags,int fmt){WindowManager.type=type;WindowManager.flags=this.flags=flags;WindowManager.width=width=w;WindowManager.height=height=h;} public void setFitInsetsTypes(int i){} public void setTitle(String s){}
 }
}''')
stub('android/view/WindowMetrics','''public class WindowMetrics {
 public android.graphics.Rect getBounds(){
  return Display.rotation%2==0?new android.graphics.Rect(0,0,1440,3120):new android.graphics.Rect(0,0,3120,1440);
 }
 public WindowInsets getWindowInsets(){return new WindowInsets();}
}''')
stub('android/view/WindowInsets','''import android.graphics.Insets;
public class WindowInsets {
 public static Insets gestures=new Insets(0,0,0,0);
 public Insets getInsetsIgnoringVisibility(int mask){
  boolean bars=(mask&Type.systemBars())!=0;
  Insets g=(mask&Type.systemGestures())!=0?gestures:new Insets(0,0,0,0);
  return new Insets(g.left,Math.max(g.top,bars?110:0),g.right,Math.max(g.bottom,bars?80:0));
 }
 public static class Type{
  public static int systemBars(){return 1;}
  public static int displayCutout(){return 2;}
  public static int systemGestures(){return 4;}
 }
}''')
stub('android/view/InputDevice','public class InputDevice{public static final int SOURCE_STYLUS=0x4002;}')
stub('android/view/Gravity','public class Gravity{public static final int TOP=1, START=2,LEFT=4;}')
stub('android/view/ViewConfiguration','public class ViewConfiguration{public static int getDoubleTapTimeout(){return 300;} public static ViewConfiguration get(android.content.Context c){return new ViewConfiguration();} public int getScaledDoubleTapSlop(){return 350;} public int getScaledMinimumScalingSpan(){return 595;} public int getScaledTouchSlop(){return 28;}}')
stub('android/view/MotionEvent','''public class MotionEvent{
 public static final int TOOL_TYPE_STYLUS=2,TOOL_TYPE_FINGER=1;
 final int tool;
 public MotionEvent(int t){tool=t;}
 public int getPointerCount(){return 1;}public int getToolType(int i){return tool;}
}''')
stub('android/view/AttachedSurfaceControl','''public class AttachedSurfaceControl{
 public boolean accepts=true;
 public void setTouchableRegion(android.graphics.Region region){accepts=region==null;}
}''')
stub('android/graphics/Rect','''public class Rect{
 public int left,top,right,bottom; public Rect(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
 public Rect(Rect r){this(r.left,r.top,r.right,r.bottom);}
 public void inset(Insets i){left+=i.left;top+=i.top;right-=i.right;bottom-=i.bottom;}
 public int width(){return right-left;}public int height(){return bottom-top;}
 public boolean contains(int x,int y){return x>=left&&x<right&&y>=top&&y<bottom;}
}''')
stub('android/graphics/Insets','''public class Insets {
 public final int left,top,right,bottom;
 public Insets(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}
}''')
stub('android/graphics/Paint','''public class Paint {
 public static final int ANTI_ALIAS_FLAG=1;
 int color;
 public Paint(int flags){}
 public void setColor(int color){this.color=color;}
}''')
stub('android/graphics/Canvas','''public class Canvas {
 public record Center(float x,float y){}
 public final java.util.Map<Center,Integer> centers=new java.util.HashMap<>();
 public void drawCircle(float x,float y,float r,Paint paint){
  if(!(r>0))throw new AssertionError("invisible marker");
  centers.put(new Center(x,y),paint.color);
 }
}''')
stub('android/graphics/PixelFormat','public class PixelFormat{public static final int TRANSLUCENT=-3;}')
stub('android/graphics/Region','public class Region {public Region(){} public Region(int l,int t,int r,int b){} public Region(Rect r){}}')
stub('android/widget/Toast','public class Toast {public static final int LENGTH_SHORT=0; public static Toast makeText(android.content.Context c,String s,int n){return new Toast();}public void show(){}}')
stub('dev/penzoom/PenBridge','''
import java.util.*;
class PenBridge implements Pinch.Sink{
 interface Hooks {void event(int code,String text);}
 interface Points {void point(int code,float x,float y,long time);}
 static Hooks events;
 static Points points;
 static List<Integer> phases=new ArrayList<>();
 static List<Float> radii=new ArrayList<>();
 static float cx,cy;
 static boolean vertical;
 static boolean ready=true;
 PenBridge(android.content.Context c,Hooks h){events=h;}
 PenBridge(android.content.Context c,Hooks h,Points p){events=h;points=p;}
 boolean ready(){return ready;}
 static int triggers;
 void restart(Options options){triggers=options.triggers();restart(triggers!=0);}
 void restart(boolean... args){
   ready=args[0];if(!ready){events.event(0,"Off");return;}
   events.event(7,"Connected");events.event(PenFilter.READY,"READY");
 }
 public boolean send(int phase,Pinch p){
  if(phase==Pinch.BEGIN||phase==Pinch.MOVE){
   cx=p.cx;cy=p.cy;vertical=p.vertical;
   android.view.View pad=android.view.WindowManager.pad;
   if(pad==null || pad.surface.accepts || android.view.WindowManager.current!=null)
     throw new AssertionError("pinch sent before separating the input windows");
  }
  if(phase!=Pinch.ALIVE){phases.add(phase);radii.add(p.radius);}
  return ready;
 }
 void close(){}
}''')
stub('android/view/View','''
public class View {
 public static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2;
 private final android.content.Context context;
 public View(android.content.Context ctx){context=ctx;}
 public AttachedSurfaceControl surface=new AttachedSurfaceControl();
 public AttachedSurfaceControl getRootSurfaceControl(){return surface;}
 public void postOnAnimation(Runnable r){new android.os.Handler(null).postDelayed(r,16);}
 public boolean onTouchEvent(MotionEvent e){return false;}
 public android.content.Context getContext(){return context;}
 public int getWidth(){return 1440;}
 public int getHeight(){return 3120;}
 private boolean dirty=true;
 private android.graphics.Canvas canvas;
 protected void onDraw(android.graphics.Canvas c){}
 public android.graphics.Canvas drawFrame(){
  if(dirty){dirty=false;canvas=new android.graphics.Canvas();onDraw(canvas);}
  return canvas;
 }
 public void invalidate(){dirty=true;}
 public void setImportantForAccessibility(int i){}
}''')
stub('android/content/ComponentName','''public class ComponentName {
 private String name;
 public ComponentName(Context c,Class<?> cls){}
 public ComponentName(String name){this.name=name;}
 public String getPackageName(){return name;}
}''')
stub('android/app/ActivityManager','''public class ActivityManager {
 public static class RunningTaskInfo {
  public android.content.ComponentName topActivity;
  public boolean visible=true;
  public boolean isVisible(){return visible;}
 }
}''')
stub('android/app/ActivityTaskManager','''
import java.util.*;
public class ActivityTaskManager {
 public static List<ActivityManager.RunningTaskInfo> tasks=List.of();
 public static boolean unavailable;
 public static ActivityTaskManager getInstance(){return new ActivityTaskManager();}
 public List<ActivityManager.RunningTaskInfo> getTasks(int count,boolean recents,boolean extras,int display){
  if(count!=1||recents||extras||display!=android.view.Display.DEFAULT_DISPLAY)throw new AssertionError();
  if(unavailable)throw new SecurityException();
  return tasks;
 }
}''')
stub('android/content/ServiceConnection','''public interface ServiceConnection {
 void onServiceConnected(ComponentName name,android.os.IBinder binder);
 void onServiceDisconnected(ComponentName name);
}''')
stub('android/content/pm/PackageManager','public class PackageManager { public static final int PERMISSION_GRANTED=0; }')
stub('android/os/IBinder','public class IBinder {public boolean pingBinder(){return true;}public void linkToDeath(Runnable r,int flags){} }')
stub('dev/penzoom/PenWatcher','class PenWatcher {}')
stub('dev/penzoom/IPenListener','''interface IPenListener{
 void state(int code,String text);
 void point(int kind,float x,float y,long time,long stroke);
 void output(long stroke,int code,String message);
 abstract class Stub implements IPenListener{}
}''')
stub('dev/penzoom/IPenWatcher','''class IPenWatcher{
 static int mask;
 static IPenListener listener;
 static class Stub{static IPenWatcher asInterface(android.os.IBinder b){return new IPenWatcher();}}
 static String[] held,tip;
 static boolean protectWriting,longerGap;
 void start(IPenListener l,int flags,String[] h,String[] t,boolean writing,boolean longer){
  protectWriting=writing;longerGap=longer;
  mask=flags;listener=l;held=h;tip=t;l.state(7,"Connected");
 }
 static long sentStroke;
 void pinch(int phase,long sent,float cx,float cy,boolean vertical,boolean firstPositive,float radius,long stroke){sentStroke=stroke;}
}''')
stub('rikka/shizuku/Shizuku','''import android.content.*;
public class Shizuku {
 public static int binds,unbinds;
 public interface OnBinderReceivedListener{void received();}
 public interface OnBinderDeadListener{void dead();}
 public static boolean pingBinder(){return true;}
 public static int getVersion(){return 13;}
 public static int checkSelfPermission(){return 0;}
 public static void addBinderReceivedListener(OnBinderReceivedListener r){}
 public static void addBinderDeadListener(OnBinderDeadListener r){}
 public static void removeBinderReceivedListener(OnBinderReceivedListener r){}
 public static void removeBinderDeadListener(OnBinderDeadListener r){}
 public static void bindUserService(UserServiceArgs a,ServiceConnection c){
  binds++;c.onServiceConnected(null,new android.os.IBinder());
 }
 public static void unbindUserService(UserServiceArgs a,ServiceConnection c,boolean remove){
  assert remove;unbinds++;c.onServiceDisconnected(null);
 }
 public static class UserServiceArgs{
  public UserServiceArgs(ComponentName n){}
  public UserServiceArgs daemon(boolean v){return this;}
  public UserServiceArgs debuggable(boolean v){return this;}
  public UserServiceArgs processNameSuffix(String suffix){return this;}
  public UserServiceArgs version(int v){return this;}
 }
}''')
