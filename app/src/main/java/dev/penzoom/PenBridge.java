package dev.penzoom;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import rikka.shizuku.Shizuku;

/** Shizuku connection for live pinch and pen-tip detection. The accessibility service owns its lifetime. */
final class PenBridge implements Pinch.Sink {
    interface Hooks { void event(int code, String text); }
    interface Points { void point(int kind,float x,float y,long time); }
    private final Points points;
    static boolean authorized() {
        try { return Shizuku.pingBinder() && Shizuku.getVersion()>=13 &&
            Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED; }
        catch(RuntimeException ignored) { return false; }
    }
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Hooks hooks;
    private final Shizuku.UserServiceArgs args;
    private ServiceConnection connection;
    private boolean enabled,closed,ready;
    private int triggers;
    private boolean protectWriting,longerGap;
    private String[] held,tip;
    private long reconnectAfter,activeStroke;
    private final Runnable connectLater=this::connect;
    private IPenWatcher remote;
    boolean ready(){ return ready && remote!=null; }
    @Override public boolean send(int phase,Pinch p){
        if(!ready() || p==null || activeStroke==0) return false;
        try {
            remote.pinch(phase,android.os.SystemClock.uptimeMillis(),p.cx,p.cy,p.vertical,p.firstPositive,p.radius,activeStroke);
            return true;
        } catch(Exception e) {
            h.post(this::lost);
            return false;
        }
    }
    void restart(Options options){
        if(closed) return;
        h.removeCallbacks(connectLater);
        disconnect();
        triggers=options.triggers();
        protectWriting=options.protectWriting();
        longerGap=options.longerGap();
        held=options.blockedArray(Gestures.HELD);
        tip=options.blockedArray(Gestures.TIP);
        enabled=triggers!=0;
        if(!enabled){hooks.event(0,"S-Pen Zoom is off.");return;}
        hooks.event(0,"Connecting to Shizuku…");
        connect();
    }
    private final Shizuku.OnBinderReceivedListener received = () -> h.post(this::connect);
    private final Shizuku.OnBinderDeadListener died = () -> h.post(this::lost);
    PenBridge(Context c, Hooks hooks, Points points) {
        this.points=points;
        this.hooks=hooks;
        args=new Shizuku.UserServiceArgs(new ComponentName(c,PenWatcher.class))
            .daemon(false).debuggable(false).processNameSuffix("pen").version(16);
        Shizuku.addBinderReceivedListener(received);
        Shizuku.addBinderDeadListener(died);
    }
    private void lost() {
        if (enabled && !closed) fail("Shizuku disconnected. Start it again.");
    }
    private void connect() {
        if (closed || !enabled || connection!=null) return;
        // A rapid all-off, then on sequence must also let the old worker
        // exit. A delayed reconnect always reads the latest selection.
        long delay=reconnectAfter-android.os.SystemClock.uptimeMillis();
        if(delay>0){
            h.removeCallbacks(connectLater);
            h.postDelayed(connectLater,delay);
            return;
        }
        if (!authorized()) {
            hooks.event(8,"Start Shizuku 13 or later and allow S-Pen Zoom to connect.");
            return;
        }
        hooks.event(0,"Checking for the S Pen…");
        final ServiceConnection c=new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder b) {
                final ServiceConnection mine=this;
                h.post(()->{
                    if (connection!=mine || closed || !enabled) return;
                    try {
                        if (b==null || !b.pingBinder()) { lost(); return; }
                        b.linkToDeath(()->h.post(()->{ if(connection==mine) lost(); }),0);
                        remote=IPenWatcher.Stub.asInterface(b);
                        remote.start(new IPenListener.Stub() {
                            @Override public void state(int code, String text) {
                                h.post(()->{
                                    if (connection!=mine || closed || !enabled) return;
                                    if (code==8) { fail(text); return; }
                                    if (code==7) ready=true;
                                    if(!ready)return;
                                    // The release itself still sends END using the old ID.
                                    hooks.event(code,text);
                                    switch(code){
                                        case PenFilter.LIFT, PenFilter.OUT, PenFilter.RELEASED,
                                             PenFilter.EXPIRED, PenFilter.LOST, PenFilter.ERROR -> activeStroke=0;
                                    }
                                });
                            }
                            @Override public void point(int kind,float x,float y,long time,long stroke) {
                                h.post(()->{
                                    if(connection!=mine || closed || !enabled || !ready)return;
                                    if(kind==PenFilter.SECOND)activeStroke=stroke;
                                    else if(kind==PenFilter.DRAG && stroke!=activeStroke)return;
                                    points.point(kind,x,y,time);
                                });
                            }
                            @Override public void output(long stroke,int code,String message){
                                // The output queue can finish after a new pair has started.
                                h.post(()->{
                                    if(connection==mine && !closed && ready && stroke!=0 && stroke==activeStroke)
                                        hooks.event(code,message);
                                });
                            }
                        },triggers,held,tip,protectWriting,longerGap);
                    } catch (Exception e) { fail("Cannot start live zoom. Retry Shizuku."); }
                });
            }
            @Override public void onServiceDisconnected(ComponentName name) {
                final ServiceConnection mine=this;
                h.post(()->{if(connection==mine) lost();});
            }
        };
        connection=c;
        try {
            Shizuku.bindUserService(args,c);
            h.postDelayed(()->{
                if (connection==c && !ready) fail("Shizuku timed out. Retry the connection.");
            },6000);
        } catch(RuntimeException ex) { fail("Connection failed. Check Shizuku and retry."); }
    }
    private void fail(String text) { disconnect(); hooks.event(8,text); }
    private void disconnect() {
        ServiceConnection c=connection;
        connection=null; ready=false;remote=null;activeStroke=0;
        if (c!=null) {
            reconnectAfter=android.os.SystemClock.uptimeMillis()+350;
            try { Shizuku.unbindUserService(args,c,true); } catch(RuntimeException ignored) {}
        }
    }
    void close() {
        closed=true; enabled=false;
        disconnect();
        Shizuku.removeBinderReceivedListener(received);
        Shizuku.removeBinderDeadListener(died);
        h.removeCallbacksAndMessages(null);
    }
}
