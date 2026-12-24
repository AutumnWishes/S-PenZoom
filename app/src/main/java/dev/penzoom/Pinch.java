package dev.penzoom;

/** Convert each physical movement to a ratio. Only one pair of virtual fingers
 * has a finite span. Once the pair reaches a boundary, the next pair picks up
 * from the receiving app's current scale at the same focal point. */
final class Pinch {
    static final int BEGIN=1,MOVE=2,END=3,CANCEL=4,ALIVE=5;
    interface Sink {boolean send(int phase,Pinch pinch);}
    private static final double EPS=1e-8;
    private static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
    final float cx,cy,min,max;
    // Orientation of the two virtual fingers depends on available screen space.
    final boolean vertical,firstPositive;
    float radius;
    private final float x0,y0,d,left,top,right,bottom;
    private final double gain,range;
    private enum Axis { UNDECIDED, HORIZONTAL, VERTICAL }
    private Axis dragAxis=Axis.UNDECIDED;
    private boolean open;
    private float lastOffset;
    private double position,pending;
    private int direction;

    private Pinch(float x,float y,float l,float t,float r,float b,float density,int sensitivity,boolean reverse,
                  float midX,float midY,boolean axis,float lo,float hi){
        x0=x;y0=y;left=l;top=t;right=r;bottom=b;d=density;
        gain=Math.log(2)*clamp(sensitivity,50,200)/(12000d*d)*(reverse?-1:1);
        cx=midX;cy=midY;vertical=axis;
        firstPositive=axis?cy>y:cx>x;
        min=radius=lo;max=hi;
        range=Math.log((double)hi/lo);
    }

    static Pinch create(float x,float y,float left,float top,float right,float bottom,
                        float d,int sensitivity,boolean reverse,int minSpan,int tapSlop){
        if(!Float.isFinite(x+y+left+top+right+bottom+d) || d<=0 ||
                x<left || x>right || y<top || y>bottom)return null;
        float l=left,t=top,r=right,b=bottom;
        left+=12*d;top+=12*d;right-=12*d;bottom-=12*d;
        float w=right-left,h=bottom-top;
        if(Math.min(w,h)<100*d || Math.max(w,h)<220*d)return null;
        float rx=Math.min(x-left,right-x),ry=Math.min(y-top,bottom-y);
        float lo=Math.max(12f,Math.max(68*d,Math.max(minSpan*.5f,tapSlop)+5*d));
        boolean vertical=ry>=rx;
        if((vertical?h:w)<lo*3.1f)vertical=h>w;
        float room=Math.min(1250f,(vertical?h:w)*.5f);
        if(room<lo*1.22f)lo=Math.max(12f,Math.max(minSpan*.5f+2*d,room*.58f));
        if(room<lo*1.1f)return null;
        float hi=Math.min(room,clamp(vertical?ry:rx,lo*1.58f,lo*2.65f));
        float ax=vertical?0:hi,ay=vertical?hi:0;
        return new Pinch(x,y,l,t,r,b,d,sensitivity,reverse,clamp(x,left+ax,right-ax),
                clamp(y,top+ay,bottom-ay),vertical,lo,hi);
    }

    boolean active(){return dragAxis!=Axis.UNDECIDED;}
    boolean open(){return open;}
    int direction(){return direction;}
    void pause(){direction=0;}

    boolean move(float x,float y){
        if(!Float.isFinite(x+y))return false;
        float dx=clamp(x,left,right)-x0,dy=y0-clamp(y,top,bottom);
        if(!active()){
            // Wait for intentional motion with a clear lead over the other axis.
            // Only a fresh pen contact creates a new Pinch and releases this lock.
            float ax=Math.abs(dx),ay=Math.abs(dy);
            if(Math.max(ax,ay)<8*d || Math.abs(ax-ay)<d)return false;
            dragAxis=ax>ay?Axis.HORIZONTAL:Axis.VERTICAL;
        }
        float offset=dragAxis==Axis.HORIZONTAL?dx:dy;
        // Keep the previous accepted position so tiny intentional steps add up.
        if(Math.abs(offset-lastOffset)<.75f*d)return false;
        double delta=(offset-lastOffset)*gain;
        lastOffset=offset;
        direction=delta>0?1:-1;
        pending+=delta;
        return true;
    }

    /** Only called in response to movement. Time alone never changes the zoom. */
    boolean flush(Sink sink){
        while(Math.abs(pending)>EPS){
            boolean grow=pending>0;
            if(!open){
                position=grow?0:range;
                radius=grow?min:max;
                if(!sink.send(BEGIN,this))return false;
                open=true;
            }
            double target=Math.max(0,Math.min(range,position+pending));
            double start=position, change=target-start;
            pending-=change;
            // A fast sample can cross a whole span. Supply intermediate
            // positions now, never a queued animation that runs after a pause.
            int steps=Math.max(1,(int)Math.ceil(Math.abs(change)/.18));
            for(int i=1;i<=steps;i++){
                position=i==steps?target:start+change*i/steps;
                radius=position==range?max:position==0?min:(float)(min*Math.exp(position));
                if(!sink.send(MOVE,this))return false;
            }
            if(position==0 || position==range){
                if(!sink.send(END,this))return false;
                open=false;
            }
        }
        pending=0;
        return true;
    }
    void finish(Sink sink,boolean cancel){
        if(open)sink.send(cancel?CANCEL:END,this);
        open=false;pending=0;direction=0;
    }
}
