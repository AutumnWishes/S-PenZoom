package dev.penzoom;

/** Convert each physical movement to a ratio. Only one pair of virtual fingers
 * has a finite span. Once the pair reaches a boundary, the next pair picks up
 * from the receiving app's current scale at the same focal point. */
final class Pinch {
    static final int BEGIN=1,MOVE=2,END=3,CANCEL=4,ALIVE=5;
    interface Sink {boolean send(int phase,Pinch pinch);}
    private static final double EPS=1e-8;
    private static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
    // Shared by the output and guide. Fixed at axis lock, before the first BEGIN.
    float cx,cy,min,max,radius;
    boolean vertical,firstPositive;
    private final float x0,y0,d;
    record Bounds(float left,float top,float right,float bottom) {}
    private final Bounds pen,contacts;
    private final double gain;
    private double range;
    private float nextGrowRadius;
    private record Span(float min,float opening,float max) {}
    private final Span horizontalSpan,verticalSpan;
    private enum Axis { UNDECIDED, HORIZONTAL, VERTICAL }
    private Axis dragAxis=Axis.UNDECIDED;
    private boolean open;
    private float lastOffset;
    private double position,pending;
    private int direction;

    private Pinch(float x,float y,Bounds pen,Bounds contacts,float density,int sensitivity,boolean reverse,
                  Span horizontalSpan,Span verticalSpan){
        x0=x;y0=y;this.pen=pen;this.contacts=contacts;d=density;
        gain=Math.log(2)*clamp(sensitivity,50,200)/(12000d*d)*(reverse?-1:1);
        this.horizontalSpan=horizontalSpan;
        this.verticalSpan=verticalSpan;
    }

    private static Span span(float length,float d,int minSpan,int tapSlop){
        float room=Math.min(1250f,length*.5f);
        float opening=Math.max(12f,Math.max(68*d,Math.max(minSpan*.5f,tapSlop)+5*d));
        boolean compact=room<opening*1.22f;
        if(compact)opening=Math.max(12f,Math.max(minSpan*.5f+2*d,room*.58f));
        if(room<opening*1.1f)return null;
        float hi=Math.min(room,opening*1.5f);
        // Only the first DOWN needs separation from the pen's first tap.
        // Use more inward travel on later pairs and during zoom-out without
        // widening the pinch or going below the device's minimum scaling span.
        float floor=Math.max(68*d,Math.max(minSpan*.5f+3*d,hi*.5f));
        float lo=compact?opening:Math.min(opening,Math.max(12f,floor));
        return new Span(lo,opening,hi);
    }

    static Pinch create(float x,float y,float left,float top,float right,float bottom,
                        float d,int sensitivity,boolean reverse,int minSpan,int tapSlop){
        Bounds bounds=new Bounds(left,top,right,bottom);
        return create(x,y,bounds,bounds,d,sensitivity,reverse,minSpan,tapSlop);
    }

    static Pinch create(float x,float y,Bounds pen,Bounds gestureFree,float d,int sensitivity,
                        boolean reverse,int minSpan,int tapSlop){
        if(!Float.isFinite(x+y+pen.left+pen.top+pen.right+pen.bottom+d) || d<=0 ||
                x<pen.left || x>pen.right || y<pen.top || y>pen.bottom)return null;
        float w=pen.right-pen.left,h=pen.bottom-pen.top;
        if(Math.min(w,h)<124*d || Math.max(w,h)<244*d)return null;

        // A single DOWN in a system gesture strip can start Back before the
        // second finger lands. Reserve space even if the OS reports no inset.
        // Keep the pen's own travel independent of these contact limits.
        float padX=Math.min(40*d,w*.10f),padY=Math.min(40*d,h*.10f);
        Bounds contacts=new Bounds(Math.max(pen.left+padX,gestureFree.left+12*d),
                Math.max(pen.top+padY,gestureFree.top+12*d),
                Math.min(pen.right-padX,gestureFree.right-12*d),
                Math.min(pen.bottom-padY,gestureFree.bottom-12*d));
        float width=contacts.right-contacts.left,height=contacts.bottom-contacts.top;
        if(!(width>0 && height>0))return null;
        Span across=span(width,d,minSpan,tapSlop),down=span(height,d,minSpan,tapSlop);
        if(across==null && down==null)return null;
        return new Pinch(x,y,pen,contacts,d,sensitivity,reverse,across,down);
    }

    private void lockAxis(Axis axis){
        dragAxis=axis;
        // Only use the other dimension if the requested one cannot fit a
        // safe two-finger span. The pen's control axis stays the same.
        vertical=horizontalSpan==null || (axis==Axis.VERTICAL && verticalSpan!=null);
        Span span=vertical?verticalSpan:horizontalSpan;
        min=span.min;
        nextGrowRadius=span.opening;
        max=span.max;
        range=Math.log((double)max/min);
        float marginX=vertical?0:max,marginY=vertical?max:0;
        cx=clamp(x0,contacts.left+marginX,contacts.right-marginX);
        cy=clamp(y0,contacts.top+marginY,contacts.bottom-marginY);
        firstPositive=vertical?cy>y0:cx>x0;
    }

    boolean active(){return dragAxis!=Axis.UNDECIDED;}
    boolean open(){return open;}
    int direction(){return direction;}
    void pause(){direction=0;}

    boolean move(float x,float y){
        if(!Float.isFinite(x+y))return false;
        float dx=clamp(x,pen.left,pen.right)-x0,dy=y0-clamp(y,pen.top,pen.bottom);
        if(!active()){
            // Wait for intentional motion with a clear lead over the other axis.
            // Only a fresh pen contact creates a new Pinch and releases this lock.
            float ax=Math.abs(dx),ay=Math.abs(dy);
            if(Math.max(ax,ay)<8*d || Math.abs(ax-ay)<d)return false;
            lockAxis(ax>ay?Axis.HORIZONTAL:Axis.VERTICAL);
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
                radius=grow?nextGrowRadius:max;
                position=Math.log((double)radius/min);
                if(!sink.send(BEGIN,this))return false;
                nextGrowRadius=min;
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
