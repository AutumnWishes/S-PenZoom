package dev.penzoom;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Its scale changes only on two-finger touches actually delivered to this window. */
public final class Practice extends Activity {
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private final PracticeInput input=new PracticeInput();
    private Target target;
    private TextView readout, detector;
    private final Runnable checkPen=new Runnable(){
        @Override public void run(){
            ZoomService s=ZoomService.current;
            String next=s==null?"Enable Pen Zoom in Accessibility.":s.penStatus;
            if("Off".equals(next))next="Enable Pen Zoom in setup.";
            if(s!=null && s.watching)next+="\n"+s.last;
            if(!next.contentEquals(detector.getText()))detector.setText(next);
            detector.postDelayed(this,150);
        }
    };
    @Override protected void onResume(){super.onResume();detector.post(checkPen);}
    @Override protected void onPause(){input.endContact();detector.removeCallbacks(checkPen);super.onPause();}
    // A large pinch can start over the header and the button row. Read the
    // complete pair before a ViewGroup can split it between different children.
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        ZoomService service=ZoomService.current;
        switch(input.route(event,service!=null && service.strokeActive())){
            case PASS:
                super.dispatchTouchEvent(event);
                break;
            case CANCEL_CHILD:
                // A normal finger may have pressed Back or Reset before a
                // second finger joined it. Never turn that pinch into a click.
                MotionEvent cancel=MotionEvent.obtainNoHistory(event);
                try{
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                }finally{cancel.recycle();}
                break;
            case REDRAW:
                readout.setText(target.scaleText()+"   ·   "+input.frames+" pinch moves received");
                target.invalidate();
                break;
            case CONSUME:
                break;
        }
        return true;
    }
    private Button make(String label, View.OnClickListener on,boolean primary){
        Button b=new Button(this);b.setText(label);b.setTextSize(15);b.setAllCaps(false);
        b.setTextColor(primary?Setup.BG:Setup.TEXT);
        b.setBackground(Setup.shape(primary?Setup.PURPLE:0xff36334b,dp(15)));
        b.setOnClickListener(on);b.setPadding(dp(6),dp(8),dp(6),dp(8));return b;
    }
    private TextView label(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextColor(color);t.setTextSize(size);
        t.setGravity(Gravity.CENTER);t.setPadding(dp(16),dp(6),dp(16),dp(6));return t;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Setup.BG);Setup.safeArea(root);
        root.addView(label("Live pinch test",22,Setup.TEXT));
        Options opt=new Options(this);
        int mask=opt.triggers(getPackageName());
        String how=switch(mask){
            case Gestures.CLICKS -> "Hover, click the S Pen button twice, then touch and drag within 1.5 seconds.";
            case Gestures.HELD -> "Hold the S Pen button and double-tap the butterfly. Drag on the second tap.";
            case Gestures.TIP -> "Leave the button released. Double-tap the butterfly and drag on the second tap.";
            case Gestures.TIP | Gestures.HELD -> "Double-tap with or without the button held. Drag on the second tap.";
            case Gestures.CLICKS | Gestures.TIP -> "Double-tap the screen without the button or double-click the button while hovering, then drag.";
            case Gestures.CLICKS | Gestures.HELD -> "Hold the button and double-tap the screen or double-click the button while hovering, then drag.";
            case Gestures.ALL -> "Double-tap with or without the button held or double-click the button while hovering, then drag.";
            default -> opt.triggers()==0?"Enable a gesture in setup.":
                    "Pen Zoom is blocked for all enabled gestures. Allow it in an app filter to test.";
        };
        root.addView(label(mask==0?how:how+" "+Setup.directions(opt.reverse())+
                " Lift to change axes.",14,Setup.SUB));
        detector=label("",14,Setup.PURPLE);detector.setMinLines(2);detector.setMaxLines(3);root.addView(detector);
        target=new Target();root.addView(target,new LinearLayout.LayoutParams(-1,0,1));
        readout=label("1.00×   ·   Waiting for a pinch",15,Setup.MINT);root.addView(readout);
        LinearLayout row=new LinearLayout(this);row.setPadding(dp(12),dp(6),dp(12),dp(14));
        for(Button b:new Button[]{make("Back",v->finish(),false),make("Reset zoom",v->target.reset(),true)}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);
            lp.setMargins(dp(4),0,dp(4),0);row.addView(b,lp);
        }
        root.addView(row);setContentView(root);
    }
    private final class Target extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Target(){super(Practice.this);setContentDescription("Butterfly pinch target");}
        void reset(){
            input.reset();
            readout.setText("1.00×   ·   Waiting for a pinch");invalidate();
        }
        private String scaleText(){
            double logScale=input.logScale;
            if(logScale>=-2 && logScale<4)return String.format(Locale.US,"%.2f×",Math.pow(10,logScale));
            long exponent=(long)Math.floor(logScale);
            double mantissa=Math.pow(10,logScale-exponent);
            if(mantissa>=9.995){mantissa=1;exponent++;}
            return String.format(Locale.US,"%.2fe%d×",mantissa,exponent);
        }
        // Fade between grid levels so the user can still see a change when
        // the butterfly is smaller than a pixel or fills the entire view.
        private void grid(Canvas c,float w,float h,float spacing,float opacity,boolean light){
            if(opacity<=0)return;
            p.setColor(light?0xff7450ac:0xff8878b0);
            p.setAlpha(Math.round(90*opacity));
            float radius=1.15f*getResources().getDisplayMetrics().density;
            int columns=(int)(w/(2*spacing)),rows=(int)(h/(2*spacing));
            for(int y=-rows;y<=rows;y++)for(int x=-columns;x<=columns;x++){
                c.drawCircle(x*spacing,y*spacing,radius,p);
            }
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),t=getHeight(),s=Math.min(w,t)/255f;
            if(s<=0)return;
            double logScale=input.logScale;
            c.save();c.clipRect(dp(13),dp(5),w-dp(13),t-dp(5));
            c.drawColor(0xff1b192d);
            c.translate(w/2,t/2);
            double units=logScale/Math.log10(2);
            float level=(float)(units-Math.floor(units));
            float step=dp(24)*(float)Math.pow(2,level);
            grid(c,w,t,step,1-level,false);grid(c,w,t,step/2,level,false);
            double pixelLog=logScale+Math.log10(s);
            if(pixelLog>Math.log10(Math.max(w,t)/6)){
                // Only the central white body can be visible at this scale.
                c.drawColor(0xfffcf8ff);
            }else if(pixelLog>=-3){
                float size=(float)Math.pow(10,pixelLog);
                c.save();c.scale(size,size);butterfly(c);c.restore();
            }
            float detail=(float)Math.max(0,Math.min(1,logScale-0.8));
            grid(c,w,t,step,(1-level)*detail,true);grid(c,w,t,step/2,level*detail,true);
            c.restore();
        }
        private void butterfly(Canvas c){
            for(int side:new int[]{-1,1}){
                c.save();c.scale(side,1);
                Path top=new Path();top.moveTo(2,4);top.cubicTo(12,-48,106,-91,78,-26);
                top.cubicTo(73,-5,50,20,2,4);p.setColor(0xffc8adff);c.drawPath(top,p);
                Path lower=new Path();lower.moveTo(2,6);lower.cubicTo(45,-4,76,29,47,51);
                lower.cubicTo(21,75,11,42,2,6);p.setColor(0xfff4acd0);c.drawPath(lower,p);
                p.setColor(0xff7450ac);c.drawOval(31,-31,54,-12,p);
                p.setColor(0xffffdcec);c.drawCircle(62,-36,6,p);c.drawCircle(33,33,9,p);
                p.setColor(0xffeee6ff);p.setStrokeWidth(2);c.drawLine(0,-17,14,-40,p);c.drawCircle(14,-40,3,p);
                c.restore();
            }
            p.setColor(0xfffcf8ff);c.drawRoundRect(-4,-22,4,30,4,4,p);
        }
    }
}
