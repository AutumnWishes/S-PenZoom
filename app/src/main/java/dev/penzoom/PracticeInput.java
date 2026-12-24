package dev.penzoom;

import android.view.MotionEvent;

/** Only delivered MotionEvents drive the test. An active stroke protects
 * the buttons from stray clicks and never supplies a scale or span. */
final class PracticeInput {
    enum Route { PASS, CANCEL_CHILD, CONSUME, REDRAW }
    double logScale;
    long frames;
    private double start,span;
    private boolean intercepted,contact;
    private int device,first,second;
    private long downTime;

    void endContact(){
        intercepted=contact=false;
        span=0;
    }
    void reset(){
        endContact();
        logScale=0;
        frames=0;
    }

    Route route(MotionEvent e,boolean strokeActive){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            endContact();
            device=e.getDeviceId();
            downTime=e.getDownTime();
            contact=e.getPointerCount()==1 && e.getToolType(0)==MotionEvent.TOOL_TYPE_FINGER;
            intercepted=strokeActive;
        }else if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
            boolean consume=intercepted;
            endContact();
            return consume?Route.CONSUME:Route.PASS;
        }else if(action==MotionEvent.ACTION_POINTER_DOWN){
            boolean cancelChild=!intercepted;
            intercepted=true;
            span=distance(e);
            if(span>0){
                first=e.getPointerId(0);
                second=e.getPointerId(1);
                start=logScale;
            }
            return cancelChild?Route.CANCEL_CHILD:Route.CONSUME;
        }else if(action==MotionEvent.ACTION_POINTER_UP){
            span=0;
        }else if(action==MotionEvent.ACTION_MOVE && span>0){
            double next=distance(e);
            if(next>0 && samePair(e.getPointerId(0),e.getPointerId(1))){
                // Preserve cumulative scale through successive pinch spans.
                logScale=start+Math.log10(next/span);
                frames++;
                return Route.REDRAW;
            }
            span=0;
        }
        return intercepted?Route.CONSUME:Route.PASS;
    }

    private boolean samePair(int a,int b){
        return (a==first && b==second) || (a==second && b==first);
    }
    private double distance(MotionEvent e){
        if(!contact || e.getDeviceId()!=device || e.getDownTime()!=downTime ||
                e.getPointerCount()!=2 || e.getToolType(0)!=MotionEvent.TOOL_TYPE_FINGER ||
                e.getToolType(1)!=MotionEvent.TOOL_TYPE_FINGER)return 0;
        double value=Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
        return Double.isFinite(value)?value:0;
    }
}
