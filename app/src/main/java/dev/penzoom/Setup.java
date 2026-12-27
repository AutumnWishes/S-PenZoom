package dev.penzoom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;
import rikka.shizuku.Shizuku;

/** Setup UI, accessible both from the launcher shortcut and the Accessibility settings gear. */
public final class Setup extends Activity {
    static final int BG=0xff10101b, CARD=0xff1e1e2e, TEXT=0xfffaf8ff, SUB=0xffc0bed1, PURPLE=0xffd1baff, MINT=0xff91e3ce;
    private final Handler h=new Handler(Looper.getMainLooper());
    private TextView status,penInfo,connection,history,instruction;
    private Button access,authorize,test;
    private AlertDialog developerDialog;
    private final android.util.SparseArray<Button> filters=new android.util.SparseArray<>();

    private Options opt;
    private boolean active;
    private static final int ASK=532;
    private final Shizuku.OnRequestPermissionResultListener result=(code,grant)->{
        if(code!=ASK)return;
        if(grant==PackageManager.PERMISSION_GRANTED){
            if(ZoomService.current!=null)ZoomService.current.reconnect();
        } else toast("Shizuku access declined. Live zoom is off.");
        refresh();
    };
    private final Runnable tick=new Runnable(){
        public void run(){if(active){refresh();h.postDelayed(this,700);}}
    };
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private void toast(String s){ Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private LinearLayout stack(){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    private <T extends View> T put(LinearLayout l,T v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(gap);l.addView(v,p);return v;
    }
    static GradientDrawable shape(int color,float radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(radius);return g;
    }
    private LinearLayout group(LinearLayout root){
        LinearLayout l=stack();l.setBackground(shape(CARD,dp(22)));
        l.setPadding(dp(18),dp(17),dp(18),dp(18));return put(root,l,14);
    }
    private TextView text(LinearLayout l,String s,int sp,int color,int gap,boolean title){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);
        t.setLineSpacing(dp(2),1f);
        if(title)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return put(l,t,gap);
    }
    private Button action(LinearLayout l,String s,boolean primary,View.OnClickListener click){
        Button b=new Button(this);
        b.setAllCaps(false);b.setText(s);b.setTextSize(16);
        b.setTextColor(primary?BG:TEXT);b.setMinHeight(dp(48));b.setMinWidth(0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x35ffffff),
            shape(primary?PURPLE:0xff38334e,dp(15)),null));
        b.setPadding(dp(10),dp(9),dp(10),dp(9));b.setOnClickListener(click);
        return put(l,b,12);
    }
    private Switch toggle(LinearLayout l,String name,boolean value,CompoundButton.OnCheckedChangeListener listener){
        Switch s=new Switch(this);
        s.setText(name);s.setTextColor(TEXT);s.setTextSize(16);s.setMinHeight(dp(48));s.setSwitchPadding(dp(12));
        s.setChecked(value);s.setOnCheckedChangeListener(listener);return put(l,s,4);
    }
    static String gestureName(int flag){
        switch(flag){
            case Gestures.HELD:return "S Pen button + double-tap";
            case Gestures.TIP:return "Double-tap screen only";
            default:throw new IllegalArgumentException("Unknown gesture");
        }
    }
    private void gestureSwitch(LinearLayout card,int flag,String hint){
        View divider=put(card,new View(this),16);
        divider.getLayoutParams().height=dp(1);
        divider.setBackgroundColor(0xff39384c);
        toggle(card,gestureName(flag),opt.selected(flag),(sw,on)->{
            opt.select(flag,on);
            gestureChanged();
        });
        text(card,hint,14,SUB,0,false);
        Button filter=action(card,"App filter",false,v->startActivity(
                new Intent(this,AppFilterActivity.class).putExtra(AppFilterActivity.GESTURE,flag)));
        filter.setTextSize(15);
        filters.put(flag,filter);
    }
    private void refreshFilters(){
        for(int i=0;i<filters.size();i++){
            int flag=filters.keyAt(i),count=opt.blocked(flag).size();
            String summary=count==0?"All apps allowed":count+(count==1?" app blocked":" apps blocked");
            Button filter=filters.valueAt(i);
            filter.setText("App filter   ·   "+summary);
            filter.setContentDescription(gestureName(flag)+", app filter, "+summary);
        }
    }
    private void gestureCard(LinearLayout main){
        LinearLayout card=group(main);
        toggle(card,"Enable S-Pen Zoom",opt.enabled(),(sw,on)->{
            opt.enabled(on);gestureChanged();
        });
        penInfo=text(card,"",14,MINT,0,false);
        text(card,"Zoom gestures",19,TEXT,18,true);
        text(card,"Turn on a gesture to use it in all apps. In its app filter, turn on a switch to block that app.",14,SUB,6,false);
        gestureSwitch(card,Gestures.HELD,
                "Hold the button through both screen taps. Drag on the second tap.");
        gestureSwitch(card,Gestures.TIP,
                "Leave the button released. Tap twice with the pen and drag on the second tap.");
        toggle(card,"Pause double-tap while writing",opt.protectWriting(),(sw,on)->{
            opt.protectWriting(on);gestureChanged();
        });
        text(card,"When S-Pen Zoom detects writing, nearby taps go to your app until you pause for 1.2 seconds. You can still hold the button and double-tap if that gesture is allowed.",14,SUB,0,false);
        text(card,"To always require the button in a notes app, block that app under Double-tap screen only.",14,SUB,8,false);
        instruction=text(card,"",15,TEXT,18,true);
        text(card,"Your first drag locks the axis until you lift the tip. Hold still to pause.",14,SUB,6,false);
        test=action(card,"Test live zoom",true,v->startActivity(new Intent(this,Practice.class)));
        history=text(card,"",14,SUB,10,false);
    }
    static String directions(boolean reverse){
        return reverse?"Down or left zooms in. Up or right zooms out.":
                "Up or right zooms in. Down or left zooms out.";
    }
    private void slider(LinearLayout l,String name,String unit,int min,int max,int step,int value,IntConsumer setter) {
        TextView label=text(l,name+"    "+value+unit,15,SUB,12,true);
        SeekBar seek=new SeekBar(this);seek.setMax((max-min)/step);seek.setProgress((value-min)/step);
        seek.setContentDescription(name);seek.setMinimumHeight(dp(46));put(l,seek,0);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onStartTrackingTouch(SeekBar b){}
            @Override public void onStopTrackingTouch(SeekBar b){}
            @Override public void onProgressChanged(SeekBar b,int n,boolean user){
                int v=min+n*step;label.setText(name+"    "+v+unit);
                if(user)setter.accept(v);
            }
        });
    }
    private void developerSettings(){
        if(developerDialog!=null)return;
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=stack();
        panel.setPadding(dp(22),dp(20),dp(22),dp(20));
        scroll.addView(panel);
        text(panel,"Developer settings",20,TEXT,0,true);
        toggle(panel,"Show pinch circles",opt.showPinchGuide(),(sw,on)->opt.showPinchGuide(on));
        text(panel,"The purple circles show the two simulated fingers. They follow your first drag axis, moving apart to zoom in and together to zoom out.",14,SUB,6,false);
        text(panel,"On long drags, the circles reset when S-Pen Zoom starts another pinch.",14,SUB,10,false);
        toggle(panel,"Longer pause between pinches",opt.longerGap(),(sw,on)->{
            opt.longerGap(on);gestureChanged();
        });
        text(panel,"If a game gets stuck or zooms the wrong way on long drags, try increasing the pause from 18 to 35 ms.",14,SUB,6,false);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).create();
        action(panel,"Done",true,v->dialog.dismiss());
        dialog.getWindow().setBackgroundDrawable(shape(CARD,dp(22)));
        dialog.setOnDismissListener(v->developerDialog=null);
        developerDialog=dialog;
        dialog.show();
    }
    static void safeArea(View v){
        v.setOnApplyWindowInsetsListener((view,insets)->{
            Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            view.setPadding(pad.left,pad.top,pad.right,pad.bottom);return insets;
        });
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        opt=new Options(this);
        Shizuku.addRequestPermissionResultListener(result);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);safeArea(scroll);
        LinearLayout main=stack();main.setPadding(dp(20),dp(20),dp(20),dp(44));scroll.addView(main);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this);logo.setImageResource(R.mipmap.pen);
        header.addView(logo,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout titles=stack();titles.setPadding(dp(13),0,0,0);
        text(titles,getString(R.string.app_name),29,TEXT,0,true);
        status=text(titles,"Set up live zoom",14,PURPLE,0,true);
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));put(main,header,0);
        boolean configured=ZoomService.current!=null && PenBridge.authorized();
        if(configured)gestureCard(main);
        LinearLayout a=group(main);
        text(a,"Live pinch",20,TEXT,0,true);
        text(a,"Accessibility handles your pen during a zoom. Shizuku moves two touch points in the app beneath it.",15,SUB,6,false);
        access=action(a,"1   Open Accessibility",false,v->{
            try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
            catch(RuntimeException e){toast("Find Accessibility in Settings, then Installed apps and S-Pen Zoom.");}
        });
        text(a,"Choose Installed apps, then S-Pen Zoom.",14,SUB,7,false);
        authorize=action(a,"2   Connect Shizuku",false,v->connect());
        connection=text(a,"",14,SUB,7,false);
        if(!configured)gestureCard(main);
        LinearLayout tune=group(main);
        text(tune,"Zoom settings",20,TEXT,0,true);
        slider(tune,"Sensitivity","%",50,200,5,opt.sense(),opt::sense);
        toggle(tune,"Reverse direction",opt.reverse(),(v,on)->{opt.reverse(on);refresh();});
        action(tune,"Developer settings",false,v->developerSettings());
        LinearLayout notes=group(main);
        text(notes,"Samsung shortcuts",19,TEXT,0,true);
        text(notes,"If Air command or Samsung Notes opens when you hold the button, use Double-tap screen only. You can keep your Samsung shortcuts enabled.",14,SUB,7,false);
        text(notes,"Privacy and access",19,TEXT,18,true);
        text(notes,"A screen double-tap sends the first tap to your app. S-Pen Zoom briefly reserves a small area for the next pen touch.",14,SUB,7,false);
        text(notes,"Shizuku grants system access. S-Pen Zoom uses temporary pen positions to detect writing and follow your drag. App filters check the foreground app’s package name and save only your exclusions on this device. S-Pen Zoom keeps no usage or gesture history and has no screen reading, screenshot or network access.",14,SUB,9,false);
        text(notes,"Disable S-Pen Zoom in Accessibility to stop the helper.",14,SUB,9,false);
        text(main,"S-Pen Zoom    /    0.7.7",13,SUB,20,false);
        setContentView(scroll);refresh();
        if(state!=null && state.getBoolean("developerOpen"))developerSettings();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putBoolean("developerOpen",developerDialog!=null && developerDialog.isShowing());
    }
    private void gestureChanged(){
        if(ZoomService.current!=null)ZoomService.current.reconnect();
        refresh();
    }
    private void connect(){
        try {
            if(!Shizuku.pingBinder()) {toast("Start Shizuku first, then return here.");return;}
            if(Shizuku.getVersion()<13){toast("Shizuku 13 or newer is required.");return;}
            if(PenBridge.authorized()){
                if(ZoomService.current!=null)ZoomService.current.reconnect();
                else toast("Enable S-Pen Zoom under Accessibility first.");
            } else if(Shizuku.shouldShowRequestPermissionRationale()){
                toast("Open Shizuku, then Authorized applications, and allow S-Pen Zoom.");
            } else Shizuku.requestPermission(ASK);
        }catch(RuntimeException e){toast("Check that Shizuku is running and try again.");}
    }
    private void refresh() {
        ZoomService s=ZoomService.current;
        boolean allowed=PenBridge.authorized(),enabled=opt.triggers()!=0;
        boolean ready=enabled && s!=null && s.online() && s.watching;
        status.setText(!opt.enabled()?"Zoom is off":!enabled?"No gestures selected":ready?"Live zoom  ·  Pen ready":"Setup required");
        status.setTextColor(ready?MINT:PURPLE);
        access.setText(s==null?"1   Open Accessibility":"Accessibility is on   ·   Manage");
        authorize.setText(allowed?"Reconnect Shizuku":"2   Connect Shizuku");
        connection.setText(s!=null?s.connection:allowed?"Shizuku authorized. Enable Accessibility.":"Start Shizuku, then allow S-Pen Zoom.");
        penInfo.setText(!opt.enabled()?"Paused  ·  Your choices are saved":!enabled?"Turn on a gesture below to start.":s==null?"Enable Accessibility first.":s.penStatus);
        penInfo.setTextColor(ready?MINT:SUB);
        instruction.setText(directions(opt.reverse()));
        test.setEnabled(ready);test.setAlpha(ready?1f:.45f);
        history.setText(!ready?"":s.detectedCount==0?s.last:
                "This session  ·  "+s.detectedCount+" detected  ·  "+s.acceptedCount+" accepted by Android\n"+s.last);
        history.setVisibility(ready?View.VISIBLE:View.GONE);
    }
    @Override protected void onResume(){super.onResume();refreshFilters();active=true;h.post(tick);}
    @Override protected void onPause(){active=false;h.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){
        if(developerDialog!=null)developerDialog.dismiss();
        Shizuku.removeRequestPermissionResultListener(result);
        super.onDestroy();
    }
}
