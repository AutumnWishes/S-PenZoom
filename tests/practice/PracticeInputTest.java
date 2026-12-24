package dev.penzoom;

import android.view.MotionEvent;
import static android.view.MotionEvent.*;
import static dev.penzoom.PracticeInput.Route.*;

public final class PracticeInputTest {
    static final PracticeInput p=new PracticeInput();
    static void at(double scale,long frames){
        assert Math.abs(Math.pow(10,p.logScale)-scale)<1e-6 && p.frames==frames;
    }
    static MotionEvent finger(int action,float... y){return new MotionEvent(action,y);}
    static void begin(boolean stroke){
        assert p.route(finger(ACTION_DOWN,2200),stroke)==(stroke?CONSUME:PASS);
        assert p.route(finger(ACTION_POINTER_DOWN,2200,200),stroke)==(stroke?CONSUME:CANCEL_CHILD);
    }
    public static void main(String[] args){
        // An ordinary tap on either button passes all events to the view tree.
        assert p.route(finger(ACTION_DOWN,2200),false)==PASS;
        assert p.route(finger(ACTION_MOVE,2199),false)==PASS;
        assert p.route(finger(ACTION_UP,2199),false)==PASS;
        // A pinch starting over two separate children must cancel any click.
        begin(false);
        assert p.route(finger(ACTION_MOVE,1700,700),false)==REDRAW;
        assert p.route(finger(ACTION_POINTER_UP,1700,700),false)==CONSUME;
        assert p.route(finger(ACTION_UP,1700),false)==CONSUME;
        at(.5,1);
        // During a stroke, a partial stream must never click a button.
        assert p.route(finger(ACTION_DOWN,2200),true)==CONSUME;
        assert p.route(finger(ACTION_UP,2200),false)==CONSUME;
        at(.5,1);
        begin(true);
        MotionEvent swap=finger(ACTION_MOVE,0,2400);
        swap.ids[0]=1;swap.ids[1]=0;
        assert p.route(swap,true)==REDRAW;
        at(.6,2);
        assert p.route(finger(ACTION_CANCEL,2400,0),false)==CONSUME;
        assert p.route(finger(ACTION_MOVE,1800,600),false)!=REDRAW;
        at(.6,2);
        p.reset();
        // Pen data, replacement contacts and interrupted streams cannot scale.
        MotionEvent pen=finger(ACTION_DOWN,1800);
        pen.tools[0]=TOOL_TYPE_STYLUS;
        assert p.route(pen,true)==CONSUME;
        assert p.route(finger(ACTION_MOVE,1500),true)==CONSUME;
        assert p.route(finger(ACTION_UP,1500),true)==CONSUME;
        for(int kind=0;kind<6;kind++){
            begin(true);
            MotionEvent e=finger(ACTION_MOVE,1700,700);
            switch(kind){
                case 0 -> e.tools[1]=TOOL_TYPE_STYLUS;
                case 1 -> e.device++;
                case 2 -> e.ids[1]++;
                case 3 -> e.down++;
                case 4 -> e.y[0]=Float.NaN;
                case 5 -> e=finger(ACTION_POINTER_DOWN,1800,700,300);
            }
            assert p.route(e,true)==CONSUME;
            assert p.route(finger(ACTION_MOVE,1600,800),true)==CONSUME;
            assert p.route(finger(ACTION_UP,1600),false)==CONSUME;
        }
        at(1,0);
        System.out.println("Practice window passed full-span pinch, button and interrupted input checks.");
    }
}
