package android.view;

/** Host-only event data for the test activity's routing checks. */
public final class MotionEvent {
    public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,
            ACTION_POINTER_DOWN=5,ACTION_POINTER_UP=6,TOOL_TYPE_FINGER=1,TOOL_TYPE_STYLUS=2;
    public final int action;
    public int device=7;
    public long down=400;
    public final int[] tools={1,1,1},ids={0,1,2};
    public final float[] y;
    public MotionEvent(int action,float... y){this.action=action;this.y=y;}
    public int getActionMasked(){return action;}
    public int getDeviceId(){return device;}
    public long getDownTime(){return down;}
    public int getPointerCount(){return y.length;}
    public int getToolType(int index){return tools[index];}
    public int getPointerId(int index){return ids[index];}
    public float getX(int index){return 520;}
    public float getY(int index){return y[index];}
}
