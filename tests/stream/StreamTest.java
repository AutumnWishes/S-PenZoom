package dev.penzoom;

import android.hardware.input.InputManagerGlobal;
import android.os.Handler;
import android.os.RemoteException;
import android.view.MotionEvent;
import static android.os.SystemClock.uptimeMillis;
import static android.view.MotionEvent.*;
import static dev.penzoom.Pinch.*;

interface IPenListener { void output(long stroke, int code, String message) throws RemoteException; }

/** Production geometry and stream generator with a recording input service and a manual clock. */
public final class StreamTest {
    private static final int SECOND_DOWN=0x105, SECOND_UP=0x106;
    private static final InputManagerGlobal sink=InputManagerGlobal.getInstance();
    private static final int W=800, H=1200;
    private static int errors,acknowledged,lost;
    private static long stroke=1,lastLost;
    private static boolean allowBegin;
    private static LiveOutput output;

    private static Pinch create(int x,int y,boolean reverse) {
        Pinch p=Pinch.create(x,y,0,0,W,H,1,100,reverse,170,100);
        assert p!=null;
        return p;
    }
    // Tests that submit phases manually also need a locked, valid layout.
    private static Pinch lockedPinch() {
        Pinch p=create(400,600,false);
        assert p.move(400,580);
        return p;
    }
    private static void emit(Pinch p,int phase,float r) {
        emit(p,phase,r,stroke);
    }
    private static void emit(Pinch p,int phase,float r,long id) {
        output.submit(phase,uptimeMillis(),p.cx,p.cy,p.vertical,p.firstPositive,r,id);
    }
    private static boolean send(int phase,Pinch p) {
        emit(p,phase,p.radius);
        return true;
    }

    private static void validate(MotionEvent e,long start,long last) {
        int a=e.action;
        assert e.down==start && e.time>=last && e.recycled && e.source==0x1002;
        if(a==ACTION_CANCEL)assert e.points.length==1 || e.points.length==2;
        else assert e.points.length==(a==ACTION_DOWN || a==ACTION_UP ? 1 : 2);
        if(a==SECOND_UP || a==ACTION_UP || a==ACTION_CANCEL)assert e.injectionMode==1;
        for(int j=0;j<e.points.length;j++) {
            Point pt=e.points[j];
            assert pt.id()==j && pt.tool()==TOOL_TYPE_FINGER;
            assert pt.pressure()==(a==ACTION_CANCEL || a==ACTION_UP || a==SECOND_UP && j==1 ? 0 : 1);
            assert pt.x()>=40 && pt.x()<=W-40 && pt.y()>=40 && pt.y()<=H-40;
        }
    }

    private static void stream(int... actions) {
        assert sink.frames.size()==actions.length : "Unexpected frame count "+sink.frames.size();
        long start=0, last=0;
        for(int i=0;i<actions.length;i++) {
            MotionEvent e=sink.frames.get(i);
            assert e.action==actions[i] : "Frame "+i+" expected "+actions[i]+" got "+e.action;
            if(e.action==ACTION_DOWN) start=e.time;
            validate(e,start,last);
            last=e.time;
        }
        sink.frames.clear();
    }

    // Derive the zoom only from recorded coordinates. Repositioning on a new DOWN
    // must not undo any of the previous segment's progress.
    private static final class Trace {
        int fingers,segments,processed,moves;
        long start,last;
        double radius,logScale;

        void read(Pinch p,int direction) {
            for(;processed<sink.frames.size();processed++) {
                MotionEvent e=sink.frames.get(processed);
                if(e.action==ACTION_DOWN)start=e.time;
                validate(e,start,last);
                last=e.time;
                Point first=e.points[0];
                double r=Math.abs(p.vertical?first.y()-p.cy:first.x()-p.cx);
                assert r>=p.min-.001 && r<=p.max+.001;
                for(Point pt:e.points) {
                    double delta=(pt.id()==0)==p.firstPositive?r:-r;
                    assert Math.abs(pt.x()-p.cx-(p.vertical?0:delta))<.001;
                    assert Math.abs(pt.y()-p.cy-(p.vertical?delta:0))<.001;
                }
                if(e.action!=ACTION_DOWN && e.action!=ACTION_MOVE)assert Math.abs(r-radius)<.001;
                switch(e.action) {
                    case ACTION_DOWN -> {
                        assert fingers==0;
                        fingers=1;
                        segments++;
                        moves=0;
                    }
                    case SECOND_DOWN -> {assert fingers==1 && moves==0; fingers=2;}
                    case ACTION_MOVE -> {
                        assert fingers==2;
                        assert e.injectionMode==(moves==0?1:0);
                        assert direction*(r-radius)>=-.001 : "Unexpected reversal within one move";
                        logScale+=Math.log(r/radius);
                        moves++;
                    }
                    case SECOND_UP -> {assert fingers==2 && moves>0; fingers=1;}
                    case ACTION_UP -> {assert fingers==1 && moves>0; fingers=0;}
                    default -> throw new AssertionError("Unexpected event "+e.action);
                }
                radius=r;
            }
            assert fingers==(p.open()?2:0);
        }
    }

    private static void drag(int x,int y,boolean vertical,boolean positive,boolean reverse) {
        int before=acknowledged;
        Pinch p=create(x,y,reverse);
        assert !p.move(x,y-4) && !p.active();
        assert p.flush(StreamTest::send) && sink.frames.isEmpty();
        Trace t=new Trace();
        int origin=vertical?y:x, far=(vertical?H:W)-52, previous=origin;
        int sign=(vertical?-1:1)*(reverse?-1:1);
        for(int next:new int[]{origin-20,origin-16,far,far-20,48,64,far,48,far,origin}) {
            Handler.advance(8);
            int direction=Integer.signum(next-previous)*sign;
            assert p.move(vertical?x:next,vertical?next:y) && p.direction()==direction;
            assert p.vertical==vertical && p.firstPositive==positive;
            assert p.flush(StreamTest::send);
            t.read(p,direction);
            double expected=(next-origin)*Math.log(2)*sign/120;
            assert Math.abs(t.logScale-expected)<.0001 : "Lost movement while changing spans";
            previous=next;
        }
        p.finish(StreamTest::send,false);
        t.read(p,0);
        assert t.fingers==0 && t.segments>10 && Math.abs(t.logScale)<.0001;
        assert acknowledged-before==t.segments;
        Handler.advance(1400);
        assert errors==0 && t.processed==sink.frames.size();
        sink.frames.clear();
    }

    private static void pauseAndResume(boolean horizontal) {
        int before=acknowledged;
        Pinch p=create(400,600,false);
        assert p.move(horizontal?424:400,horizontal?600:576) && p.flush(StreamTest::send) && p.open();
        p.pause();
        assert p.direction()==0;
        int size=sink.frames.size();
        long began=uptimeMillis();
        for(int i=0;i<200;i++) {
            Handler.advance(350);
            emit(p,ALIVE,p.radius);
            assert !p.move(horizontal?424:i*4,horizontal?i*6:576) && p.flush(StreamTest::send);
            assert sink.frames.size()==size && p.open() && errors==0;
        }
        assert uptimeMillis()-began==70000;
        assert p.move(horizontal?416:400,horizontal?600:584) && p.direction()==-1 && p.flush(StreamTest::send);
        p.finish(StreamTest::send,false);
        Handler.advance(2000);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,ACTION_MOVE,SECOND_UP,ACTION_UP);
        assert errors==0 && acknowledged==before+1;
    }

    // Replay the worker's actual pointer geometry, IDs, and action sequence
    // through the activity's production two-finger recognizer. No direct
    // communication of a scale or target to PracticeInput is possible.
    private static void butterfly() {
        for(boolean horizontal:new boolean[]{true,false})for(int sign:new int[]{1,-1}){
            Pinch p=Pinch.create(720,1580,0,110,1440,3040,3.5f,100,false,595,350);
            PracticeInput input=new PracticeInput();
            int read=0;
            for(int i:horizontal?new int[]{1,2,3,2,1,0}:new int[]{1,2,3,4,3,2,1,0}){
                Handler.advance(16);
                int x=horizontal?720+sign*i*210:720;
                int y=horizontal?1580:1580-sign*i*210;
                assert p.move(x,y) && p.flush(StreamTest::send);
                long before=input.frames;
                while(read<sink.frames.size()){
                    MotionEvent e=sink.frames.get(read++);
                    // The first DOWN can invoke Back before a second finger
                    // arrives. Check it as well as both contacts on every restart.
                    for(Point pt:e.points){
                        assert Math.abs(pt.x()-720)<=3.5f*158;
                        assert Math.abs(pt.y()-1580)<=3.5f*158;
                    }
                    if(e.action==ACTION_MOVE){
                        assert (e.getX(0)!=e.getX(1))==horizontal;
                        assert (e.getY(0)==e.getY(1))==horizontal;
                    }
                    input.route(e,true);
                }
                assert input.frames>before;
                double expected=Math.pow(2,sign*i*.5);
                assert Math.abs(Math.pow(10,input.logScale)-expected)<.0001;
                assert !p.move(horizontal?x:80,horizontal?200:y) && p.flush(StreamTest::send);
                assert sink.frames.size()==read;
            }
            p.finish(StreamTest::send,false);
            while(read<sink.frames.size())input.route(sink.frames.get(read++),false);
            assert Math.abs(input.logScale)<.0001;
            sink.frames.clear();
        }
    }

    // An app sampling contact state once per frame needs a chance to see
    // both fingers up before a long drag restarts at the opposite span.
    private static void restartGap(int expectedGap){
        Pinch p=create(400,600,false);
        stroke++;
        long start=uptimeMillis();
        assert p.move(400,850) && p.flush(StreamTest::send);
        assert sink.frames.get(0).time==start;
        long lift=-1;
        int restarts=0;
        for(MotionEvent e:sink.frames){
            if(e.action==ACTION_UP)lift=e.time;
            if(e.action==ACTION_DOWN && lift>=0){
                assert e.time-lift==expectedGap : "Unexpected restart gap of "+(e.time-lift)+" ms";
                restarts++;
            }
        }
        assert restarts>0 && p.open();
        assert uptimeMillis()-start==(long)restarts*expectedGap : "Wait only between pairs";
        p.finish(StreamTest::send,false);
        sink.frames.clear();

        // A fresh physical stroke starts immediately. If the tip lifts in
        // the restart gap, its queued BEGIN must not send a new DOWN.
        stroke++;
        long now=uptimeMillis();
        emit(p,BEGIN,p.max);emit(p,MOVE,p.min);emit(p,END,p.min);
        assert uptimeMillis()==now;
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP);
        int priorLost=lost;
        new Handler(null).postDelayed(()->allowBegin=false,5);
        emit(p,BEGIN,p.max);emit(p,MOVE,p.min);emit(p,END,p.min);
        stream();
        assert lost==priorLost+1 && lastLost==stroke && errors==0;
        allowBegin=true;
        stroke++;
        emit(p,BEGIN,p.max);emit(p,MOVE,p.min);emit(p,END,p.min);
        now=uptimeMillis();
        Handler.advance(12);
        emit(p,BEGIN,p.max);emit(p,MOVE,p.min);emit(p,END,p.min);
        assert uptimeMillis()-now==expectedGap : "Wait only for the remainder of the gap";
        Handler.advance(40);
        now=uptimeMillis();
        emit(p,BEGIN,p.max);emit(p,MOVE,p.min);emit(p,END,p.min);
        assert uptimeMillis()==now : "Already idle between pairs";
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP,
                ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP,
                ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP);
    }

    private static void delayedStroke() {
        Pinch p=lockedPinch();
        int before=acknowledged,priorLost=lost;
        long old=stroke;
        // This stroke is valid at submission. The worker sees it only after
        // a new double tap in the same app, within the frame age limit.
        Handler.pause();
        emit(p,BEGIN,p.min);emit(p,MOVE,120);emit(p,END,120);
        Handler.advance(165);
        stroke++;
        Handler.resume();
        stream();
        assert lastLost==old && lost==priorLost+1 && errors==0 && acknowledged==before;
        emit(p,BEGIN,p.min);
        // Even an old BEGIN delivered after a fresh BEGIN must not cancel
        // or take ownership of the newly dispatched finger pair.
        emit(p,BEGIN,p.min,old);
        assert lastLost==old && lost==priorLost+2;
        emit(p,MOVE,130,old);emit(p,END,130,old);emit(p,CANCEL,0,old);
        assert sink.frames.size()==2 && acknowledged==before;
        emit(p,MOVE,120);emit(p,END,120);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP);
        assert errors==0 && acknowledged==before+1 && lost==priorLost+2;
    }

    private static void rejectedLift() {
        Pinch p=lockedPinch();
        for(int rejected:new int[]{SECOND_UP,ACTION_UP}){
            int before=acknowledged,failures=errors;
            stroke++;
            sink.rejectAction=rejected;
            emit(p,BEGIN,p.min);emit(p,MOVE,120);emit(p,END,120);
            MotionEvent cancel=sink.frames.get(sink.frames.size()-1);
            assert cancel.action==ACTION_CANCEL && cancel.points.length==(rejected==SECOND_UP?2:1);
            if(rejected==SECOND_UP)stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_CANCEL);
            else stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP,ACTION_CANCEL);
            assert errors==failures+1 && acknowledged==before+1;
            // The same worker must accept a fresh stroke without a restart.
            sink.rejectAction=-1;
            stroke++;
            emit(p,BEGIN,p.min);emit(p,MOVE,120);emit(p,END,120);
            Handler.advance(1400);
            stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,SECOND_UP,ACTION_UP);
            assert errors==failures+1 && acknowledged==before+2;
        }
    }

    private static void workerFailures() {
        Pinch p=lockedPinch();
        int before=acknowledged;
        emit(p,BEGIN,Float.NaN);emit(p,MOVE,p.min);emit(p,END,p.min);
        stream();
        assert errors==1;
        emit(p,BEGIN,p.min);emit(p,CANCEL,0);emit(p,END,0);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==1;
        sink.rejectAction=SECOND_DOWN;
        emit(p,BEGIN,p.min);emit(p,MOVE,120);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==2;
        sink.rejectAction=ACTION_MOVE;
        emit(p,BEGIN,p.min);emit(p,MOVE,120);emit(p,MOVE,125);emit(p,END,125);
        assert sink.frames.get(2).injectionMode==1;
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_MOVE,ACTION_CANCEL);
        sink.rejectAction=-1;
        assert errors==3 && acknowledged==before;
        emit(p,BEGIN,p.min);emit(p,MOVE,Float.NaN);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==4;
        emit(p,BEGIN,p.min);
        Handler.advance(1000);emit(p,ALIVE,p.min);Handler.advance(1299);
        assert errors==4 && sink.frames.size()==2;
        Handler.advance(1);emit(p,END,0);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==5;
        emit(p,BEGIN,p.min);
        output.submit(MOVE,uptimeMillis()-500,p.cx,p.cy,p.vertical,p.firstPositive,p.min,stroke);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==6 && acknowledged==before;
    }

    private static void closeDuringStroke() {
        Pinch p=lockedPinch();
        stroke++;
        int failures=errors,before=acknowledged;
        emit(p,BEGIN,p.min);output.close();emit(p,BEGIN,p.min);Handler.advance(2000);
        stream(ACTION_DOWN,SECOND_DOWN,ACTION_CANCEL);
        assert errors==failures && acknowledged==before;
    }

    public static void main(String[] args) throws Exception {
        IPenListener listener=(id,code,msg)->{
            if(code!=PenFilter.LOST)assert id==stroke;
            if(code==PenFilter.LOST){
                lastLost=id;
                lost++;
            }else if(code==18){
                MotionEvent move=sink.frames.get(sink.frames.size()-1);
                assert msg.isEmpty() && move.action==ACTION_MOVE && move.injectionMode==1;
                acknowledged++;
            }else{
                assert code==9 && !msg.isBlank();
                errors++;
            }
        };
        output=new LiveOutput(listener,id->allowBegin && id==stroke);
        Pinch blocked=lockedPinch();
        emit(blocked,BEGIN,blocked.min);
        emit(blocked,MOVE,blocked.min);
        emit(blocked,END,blocked.min);
        stream();
        assert lost==1 && lastLost==stroke && errors==0 && acknowledged==0;
        allowBegin=true;
        for(boolean reverse:new boolean[]{false,true}) {
            drag(400,600,true,false,reverse);
            drag(400,600,false,false,reverse);
            drag(400,210,false,false,reverse);
            drag(90,130,true,true,reverse);
            drag(130,90,false,true,reverse);
        }
        pauseAndResume(false);
        pauseAndResume(true);
        butterfly();
        restartGap(18);
        delayedStroke();
        output.close();
        output=new LiveOutput(listener,id->allowBegin && id==stroke,true);
        restartGap(35);
        butterfly();
        workerFailures();
        rejectedLift();
        closeDuringStroke();
        System.out.println("JVM stream checks passed (butterfly, axis lock, verified move and lift, multi-span drag, 18 and 35 ms restart gaps, reversal, 70-second pause, stale frames, recovery).");
    }
}
