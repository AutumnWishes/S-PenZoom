package android.os;
public final class HandlerThread {
    public HandlerThread(String name) {}
    public void start() {}
    public Object getLooper() { return this; }
    public boolean quit() { return true; }
}
