package android.view;

public final class MotionEvent extends InputEvent {
    public static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2, ACTION_CANCEL=3,
            ACTION_POINTER_DOWN=5, ACTION_POINTER_UP=6, ACTION_POINTER_INDEX_SHIFT=8, TOOL_TYPE_FINGER=1;
    public static class PointerProperties { public int id, toolType; }
    public static class PointerCoords { public float x, y, pressure, size; }
    public record Point(int id, int tool, float x, float y, float pressure) {}
    public long down, time;
    public int action, source, injectionMode;
    public Point[] points;
    public boolean recycled;
    public int getActionMasked() {return action & 255;}
    public int getPointerCount() {return points.length;}
    public int getToolType(int i) {return points[i].tool();}
    public int getPointerId(int i) {return points[i].id();}
    public float getX(int i) {return points[i].x();}
    public float getY(int i) {return points[i].y();}
    public int getDeviceId() {return 0;}
    public long getDownTime() {return down;}
    public static MotionEvent obtain(long down, long time, int action, int n, PointerProperties[] pp,
            PointerCoords[] pc, int meta, int buttons, float xp, float yp, int device,
            int edges, int source, int flags) {
        MotionEvent e = new MotionEvent();
        e.down = down; e.time = time; e.action = action; e.source = source;
        e.points = new Point[n];
        for (int i=0; i<n; i++)
            e.points[i] = new Point(pp[i].id, pp[i].toolType, pc[i].x, pc[i].y, pc[i].pressure);
        return e;
    }
    public void recycle() { assert !recycled; recycled = true; }
}
