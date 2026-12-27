package dev.penzoom;

import android.os.IBinder;
import android.os.RemoteException;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.Timer;
import java.util.TimerTask;

/** Runs only as a Shizuku UserService. No input grab, settings changes or event logging. */
public final class PenWatcher extends IPenWatcher.Stub {
    private Session current;
    private boolean closed;
    private int owner=-1;
    private LiveOutput output;

    public PenWatcher() {}

    @Override public synchronized void start(IPenListener listener,int triggers,
            String[] held,String[] tip,boolean protectWriting,boolean longerGap) {
        if (closed || listener == null || owner!=-1 || triggers==0 || (triggers & ~Gestures.ALL)!=0) return;
        owner=android.os.Binder.getCallingUid();
        try {
            listener.asBinder().linkToDeath(this::destroy,0);
            current = new Session(listener,triggers,new AppRules(held,tip),protectWriting);
            output = new LiveOutput(listener,current::canBegin,longerGap);
            listener.state(7, "Live pinch ready.");
            current.start();
        } catch (Exception | LinkageError fault) {
            try { listener.state(8,"Android blocked live touch output. Reconnect Shizuku."); }
            catch(RemoteException ignored) {}
        }
    }

    @Override public synchronized void pinch(int phase,long sent,float cx,float cy,boolean vertical,boolean firstPositive,float radius,long stroke) {
        if(!closed && output!=null && owner==android.os.Binder.getCallingUid())
            output.submit(phase,sent,cx,cy,vertical,firstPositive,radius,stroke);
    }

    @Override public synchronized void destroy() {
        closed = true;
        if (output != null) output.close();
        if (current != null) current.cancel();
        // This is the separate Shizuku worker process, not the client app.
        System.exit(0);
    }

    private static final class Session extends Thread implements IBinder.DeathRecipient {
        private static final String DENIED =
                "Android blocked access to the pen digitizer. Reconnect Shizuku.";
        private final IPenListener listener;
        private final int triggers;
        private final AppRules rules;
        private final boolean protectWriting;
        private volatile boolean stopped;
        private volatile PenFrames detector;
        private final ForegroundApp outputFocus=new ForegroundApp();

        boolean canBegin(long stroke){
            PenFrames f=detector;
            return !stopped && f!=null && f.canBegin(stroke,outputFocus);
        }
        private volatile Process discovery;

        Session(IPenListener listener,int triggers,AppRules rules,boolean protectWriting) {
            super("PenZoomTip");
            this.listener=listener;
            this.triggers=triggers;
            this.rules=rules;
            this.protectWriting=protectWriting;
        }

        void cancel() {
            stopped = true;
            Process p = discovery;
            if (p != null) p.destroy();
            interrupt();
        }
        @Override public void binderDied() { cancel(); }

        private void error(String reason) {
            if (stopped) return;
            try { listener.state(PenFilter.ERROR, reason); }
            catch (RemoteException ignored) { /* client is gone */ }
        }

        @Override public void run() {
            boolean linked = false;
            try {
                if (stopped) return;
                listener.asBinder().linkToDeath(this, 0);
                linked = true;
                PenFilter.Discovery found = discover();
                if (stopped) return;
                String path = found.path();
                if (path == null) {
                    error(found.reason());
                    return;
                }
                FileDescriptor fd = Os.open(path, OsConstants.O_RDONLY | OsConstants.O_CLOEXEC |
                        OsConstants.O_NOFOLLOW | OsConstants.O_NONBLOCK, 0);
                try {
                    // Confirm that the path was not reused during device discovery.
                    if (stopped) return;
                    PenFilter.Discovery snapshot = discover();
                    if (!path.equals(snapshot.path())) {
                        error("The pen device changed. Reconnect Shizuku.");
                        return;
                    }
                    if (!stopped) watch(fd, snapshot.newFilter(), snapshot.tracker());
                } finally {
                    Os.close(fd);
                }
            } catch (RemoteException ignored) {
                // Listener lost. All resources are scoped to this worker.
            } catch (ErrnoException e) {
                error((e.errno == OsConstants.EACCES || e.errno == OsConstants.EPERM)
                        ? DENIED : "Pen device unavailable. Reconnect Shizuku.");
            } catch (SecurityException e) {
                error(DENIED);
            } catch (IOException | RuntimeException e) {
                error("Could not read the pen device. Reconnect Shizuku.");
            } finally {
                stopped = true;
                detector=null;
                if (linked) {
                    try { listener.asBinder().unlinkToDeath(this, 0); }
                    catch (NoSuchElementException ignored) { /* already unlinked */ }
                }
            }
        }

        private PenFilter.Discovery discover() throws IOException {
            // Numeric codes avoid vendor-specific aliases. Some builds also return
            // labels, so allow a second description format if the scan was incomplete.
            PenFilter.Discovery numeric = scan("-p");
            if (stopped || !numeric.canRetry()) return numeric;
            return scan("-lp");
        }

        private PenFilter.Discovery scan(String flags) throws IOException {
            PenFilter.Discovery found = new PenFilter.Discovery();
            // -p queries supported input types only and exits. No external shell arguments.
            Process p = new ProcessBuilder("/system/bin/getevent", flags)
                    .redirectErrorStream(true).start();
            discovery = p;
            Timer timeout = new Timer(true);
            timeout.schedule(new TimerTask() {
                @Override public void run() { p.destroy(); }
            }, 5000);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while (!stopped && (line = reader.readLine()) != null) found.line(line);
                if (!stopped && p.waitFor() != 0 && !found.denied()) throw new IOException();
            } catch (InterruptedException interrupted) {
                throw new IOException(interrupted);
            } finally {
                timeout.cancel();
                discovery = null;
                p.destroy();
            }
            return found;
        }

        private void watch(FileDescriptor fd, PenFilter filter, TipTracker tracker) throws RemoteException, ErrnoException, IOException {
            if(!tracker.valid()){error("The pen did not report its coordinate range.");return;}
            PenFrames frames=new PenFrames(filter,tracker,triggers,rules,new ForegroundApp(),protectWriting);
            detector=frames;
            StructPollfd input = new StructPollfd();
            input.fd = fd;
            input.events = (short) OsConstants.POLLIN;
            StructPollfd[] fds = {input};
            // Linux input_event ends with u16 type, u16 code, s32 value after struct timeval.
            int record = android.os.Process.is64Bit() ? 24 : 16;
            byte[] scratch = new byte[record * 32];
            ByteBuffer bytes = ByteBuffer.wrap(scratch).order(ByteOrder.nativeOrder());
            listener.state(PenFilter.READY, "S Pen ready");
            if (filter.hovering()) listener.state(PenFilter.HOVER, "");
            while (!stopped) {
                int count;
                try {
                    if (Os.poll(fds,frames.pollTimeout())==0 || stopped){
                        if(!stopped){
                            int state=frames.heartbeat(android.os.SystemClock.uptimeMillis());
                            if(state!=0)listener.state(state,"");
                        }
                        continue;
                    }
                    if ((input.revents & OsConstants.POLLIN) == 0) throw new IOException();
                    count = Os.read(fd, scratch, 0, scratch.length);
                } catch (ErrnoException e) {
                    if (e.errno == OsConstants.EINTR || e.errno == OsConstants.EAGAIN) continue;
                    throw e;
                }
                try {
                    if (count <= 0 || count % record != 0) throw new IOException();
                    for (int pos = record - 8; pos < count && !stopped; pos += record) {
                        int type = bytes.getShort(pos) & 0xffff;
                        if (type!=0 && type!=1 && type!=3) continue;
                        int code = bytes.getShort(pos + 2) & 0xffff;
                        if (type==3 && code>1) continue;
                        int change=frames.event(type,code,bytes.getInt(pos+4),android.os.SystemClock.uptimeMillis());
                        if(stopped) break;
                        if(change!=0) listener.state(change,"");
                        if(frames.kind!=0) listener.point(frames.kind,frames.x,frames.y,frames.time,frames.sequence);
                    }
                } finally {
                    Arrays.fill(scratch, (byte) 0);
                }
            }
        }
    }
}
