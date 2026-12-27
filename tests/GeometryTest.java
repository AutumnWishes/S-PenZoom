package dev.penzoom;

import static dev.penzoom.Pinch.*;

public class GeometryTest {
    static int checks;
    static void check(boolean b){checks++; if(!b)throw new AssertionError("Geometry "+checks);}
    static final class Recorder implements Pinch.Sink {
        final float width,top,bottom,density;
        double log;
        float previous,base;
        int starts,ends,steps;
        boolean open;
        Recorder(float w,float t,float b,float d){width=w;top=t;bottom=b;density=d;}
        public boolean send(int phase,Pinch p){
            float x=p.vertical?0:p.radius,y=p.vertical?p.radius:0;
            // No system gesture insets reported. Still keep the complete path
            // of each contact away from the edges, including at span resets.
            float padX=Math.min(40*density,width*.10f);
            float padY=Math.min(40*density,(bottom-top)*.10f);
            check(p.cx-x>=padX-.01f && p.cx+x<=width-padX+.01f);
            check(p.cy-y>=top+padY-.01f && p.cy+y<=bottom-padY+.01f);
            // Devices in these fixtures use 100 dp tap slop. The old widest
            // opening stays unchanged even as the fingers get closer together.
            check(p.radius<=105*density*1.5f+.01f);
            check(p.max<=2*p.min+.01f);
            check(p.min<=p.radius && p.radius<=p.max);
            switch(phase){
                case BEGIN:
                    check(!open);open=true;previous=base=p.radius;starts++;break;
                case MOVE:
                    check(open);
                    check(p.radius>=base*.3f && p.radius<=base*3.1f);
                    log+=Math.log((double)p.radius/previous);
                    previous=p.radius;steps++;break;
                case END:
                    check(open);open=false;ends++;break;
                default:throw new AssertionError("unexpected phase "+phase);
            }
            return true;
        }
    }
    static void axisChoice(boolean horizontal,boolean reversed,int sensitivity){
        // Same contact location for every new gesture. A previous stroke's
        // axis and the virtual fingers' orientation must not control this one.
        Pinch p=Pinch.create(720,1560,24,60,1416,3020,3,sensitivity,reversed,510,300);
        Recorder r=new Recorder(1440,60,3020,3);
        check(!p.move(743,1550));check(!p.move(710,1583));
        check(!p.move(750,1529));check(!p.move(690,1590));
        check(!p.active() && p.flush(r) && r.steps==0);
        int previous=0;
        for(int offset:new int[]{36,84,650,180,-600,-250,0}){
            int x=horizontal?720+offset:720;
            int y=horizontal?1560:1560-offset;
            check(p.move(x,y) && p.flush(r));
            check(p.vertical==!horizontal);
            check(p.direction()==Integer.signum(offset-previous)*(reversed?-1:1));
            double expected=Math.log(2)*offset/3/120*sensitivity/100*(reversed?-1:1);
            check(Math.abs(r.log-expected)<1e-5);
            int n=r.steps;
            // Sweep all the way to both perpendicular edges with small
            // digitizer jitter. Pausing must preserve the same axis.
            p.pause();
            for(int sign:new int[]{-1,1}){
                check(!p.move(x+sign*(horizontal?1:900),y+sign*(horizontal?1800:1)));
                check(p.flush(r) && r.steps==n && p.direction()==0);
            }
            previous=offset;
        }
        p.finish(r,false);
        check(r.starts==r.ends && r.starts>1);
    }
    static void steadyDrag(boolean horizontal,boolean grow){
        // A 320 dp landscape horizontal or portrait vertical sweep previously
        // required five pairs. Both should now take four at the same speed.
        int w=horizontal?3120:1440,h=horizontal?1440:3120;
        float d=3.5f,x=w/2f,y=h/2f;
        Pinch p=Pinch.create(x,y,0,110,w,h-80,d,100,!grow,595,350);
        Recorder r=new Recorder(w,110,h-80,d);
        for(int step=1;step<=64;step++){
            int offset=10*Math.min(step,64-step);
            check(p.move(horizontal?x+offset*d:x,horizontal?y:y-offset*d));
            check(p.flush(r) && p.vertical!=horizontal);
            check(Math.abs(r.log-(grow?1:-1)*Math.log(2)*offset/120)<1e-5);
            if(step==1)check(r.base==(grow?105:157.5f)*d);
            if(step==32){
                check(r.starts==4 && r.ends==3 && r.open);
                check(r.base==(grow?88:157.5f)*d);
                check(p.min==88*d && p.max==157.5f*d);
            }
        }
        p.finish(r,false);
        check(!r.open && r.starts==r.ends && Math.abs(r.log)<1e-5);
    }
    public static void main(String[] args){
        check(Pinch.create(Float.NaN,10,0,0,400,800,1,100,false,170,100)==null);
        for(boolean grow:new boolean[]{true,false}){
            steadyDrag(true,grow);
            steadyDrag(false,grow);
        }
        // A compact window retains its original lower bound and opening.
        Pinch compact=Pinch.create(125,400,0,0,250,800,1,100,false,170,100);
        check(compact.move(150,400) && !compact.vertical && compact.min==87 && compact.max==100);
        for(int[] size:new int[][]{{1440,3120},{3120,1440},{1080,2340},{720,1560},{900,920}}){
            int w=size[0],h=size[1];
            for(float d:new float[]{1.5f,2f,2.75f,3.5f}){
                int t=(int)(26*d),b=h-(int)(34*d);
                for(float x:new float[]{0,10,w/6f,w/2f,w-10,w}){
                    for(float y:new float[]{t,t+10,h/4f,h/2f,b-10,b}){
                        Pinch p=Pinch.create(x,y,0,t,w,b,d,100,false,(int)(170*d),(int)(100*d));
                        if(p==null){check(Math.max(w,b-t)<245*d);continue;}
                        Recorder r=new Recorder(w,t,b,d);
                        check(!p.move(x,y-7*d));check(!p.move(x+7*d,y));
                        check(!p.move(Float.NaN,y));check(!p.active());
                        for(float target:new float[]{y>=(b+t)/2f?t:b,t,b,t,y}){
                            p.move(x,target);
                            if(b-t>=245*d)check(p.vertical);
                            check(p.min>=85*d && p.max>p.min && p.max/p.min<3);
                            check(p.flush(r));
                            check(Math.abs(r.log-Math.log(2)*(y-target)/d/120)<.0001);
                            int n=r.steps;
                            check(!p.move(x,target));
                            check(!p.move(x+200,target));
                            check(p.flush(r)&&r.steps==n);
                        }
                        p.finish(r,false);check(!r.open && r.ends==r.starts);
                        Pinch horizontal=Pinch.create(x,y,0,t,w,b,d,100,false,(int)(170*d),(int)(100*d));
                        Recorder across=new Recorder(w,t,b,d);
                        for(float target:new float[]{x>=w/2f?0:w,0,w,0,x}){
                            horizontal.move(target,y);
                            if(w>=245*d)check(!horizontal.vertical);
                            check(horizontal.min>=85*d && horizontal.max>horizontal.min && horizontal.max/horizontal.min<3);
                            check(horizontal.flush(across));
                            check(Math.abs(across.log-Math.log(2)*(target-x)/d/120)<.0001);
                            int n=across.steps;
                            check(!horizontal.move(target,t));check(!horizontal.move(target,b));
                            check(horizontal.flush(across)&&across.steps==n);
                        }
                        horizontal.finish(across,false);
                        check(!across.open && across.ends==across.starts);
                    }
                }
            }
        }
        // A pen touch in a reserved strip can still control a full drag.
        // Only the injected contacts must stay inside the gesture-free area.
        Bounds display=new Bounds(0,0,1440,3120);
        Bounds interior=new Bounds(220,150,1260,2970);
        Pinch edge=Pinch.create(18,22,display,interior,3.5f,100,true,595,350);
        Recorder travel=new Recorder(1440,0,3120,3.5f);
        check(edge.move(1430,24) && edge.flush(travel));
        check(!edge.vertical && edge.cx-edge.max>=262 && edge.cx+edge.max<=1218 && edge.cy>=192);
        check(Math.abs(travel.log+Math.log(2)*(1430-18)/420)<.0001);
        check(edge.move(18,22) && edge.flush(travel) && Math.abs(travel.log)<.0001);
        edge.finish(travel,false);
        check(travel.starts>1 && travel.starts==travel.ends);
        check(Pinch.create(720,1500,display,new Bounds(740,0,701,3120),3.5f,100,false,595,350)==null);
        // A very narrow window can only fit a vertical pair. The pen still
        // controls the zoom horizontally and perpendicular movement is ignored.
        Pinch narrow=Pinch.create(100,400,0,0,200,800,1,100,false,170,100);
        check(narrow.move(120,400) && narrow.vertical && narrow.direction()==1);
        check(!narrow.move(120,200) && narrow.move(110,200) && narrow.direction()==-1);
        for(int sensitivity:new int[]{50,100,200})for(boolean reversed:new boolean[]{false,true}){
            axisChoice(true,reversed,sensitivity);axisChoice(false,reversed,sensitivity);
            Pinch p=Pinch.create(720,2200,0,0,1440,3120,3,sensitivity,reversed,510,300);
            Recorder r=new Recorder(1440,0,3120,3);
            for(int i=1;i<=60;i++){
                check(p.move(720,2200-30*i));check(p.flush(r));
                check(p.direction()==(reversed?-1:1));
                double expected=Math.log(2)*i*30/3/120*sensitivity/100*(reversed?-1:1);
                check(Math.abs(r.log-expected)<1e-5);
            }
            check(r.starts>=2);
            double before=r.log;
            p.pause();check(p.direction()==0);
            for(int i=0;i<10000;i++){check(!p.move(721,400));check(p.flush(r));}
            check(before==r.log);
            check(p.move(720,406));check(p.flush(r));check(reversed?r.log>before:r.log<before);
            check(p.move(720,2200));check(p.flush(r));check(Math.abs(r.log)<1e-5);
            p.finish(r,false);check(r.starts==r.ends);
        }
        System.out.println("Pinch geometry passed "+checks+" checks.");
    }
}
