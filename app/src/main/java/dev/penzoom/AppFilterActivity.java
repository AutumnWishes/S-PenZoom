package dev.penzoom;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.*;
import android.text.style.*;
import android.util.LruCache;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import static dev.penzoom.Setup.*;

/** Per-gesture exceptions. Unlisted packages, including future installs, remain allowed. */
public final class AppFilterActivity extends Activity {
    static final String GESTURE="gesture";
    private static final Pattern PACKAGE=Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(?:[.][a-zA-Z][a-zA-Z0-9_]*)+");
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final LruCache<String,Bitmap> icons=new LruCache<>(48);
    private final List<App> apps=new ArrayList<>(),shown=new ArrayList<>();
    private final Set<String> listed=new HashSet<>();
    private final Rows rows=new Rows();
    private int flag,generation,iconPx;
    private Options opt;
    private Set<String> blocked;
    private CheckBox onlyBlocked;
    private Button reset;
    private TextView message;
    private EditText search;
    private ListView list;
    private boolean loading=true,loadFailed;

    private static final class App {
        final String name,pkg;
        App(String name,String pkg){this.name=name;this.pkg=pkg;}
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout layout(boolean horizontal){
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }
    private TextView label(String text,int size,int color){
        TextView t=new TextView(this);
        t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(2),1);
        if(size>=18)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return t;
    }
    private Button action(String text,View.OnClickListener click){
        Button b=new Button(this);
        b.setText(text);b.setTextColor(PURPLE);b.setTextSize(15);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinHeight(dp(48));b.setPadding(dp(14),dp(6),dp(14),dp(6));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),shape(0xff38334e,dp(15)),null));
        b.setOnClickListener(click);return b;
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        flag=getIntent().getIntExtra(GESTURE,0);
        if(flag!=Gestures.HELD&&flag!=Gestures.TIP){finish();return;}
        opt=new Options(this);blocked=opt.blocked(flag);iconPx=dp(36);
        String gesture=gestureName(flag);
        setTitle(gesture+" app filter");
        LinearLayout root=layout(false);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(pad.left,pad.top,pad.right,pad.bottom);return insets;
        });
        LinearLayout bar=layout(true);
        bar.setPadding(dp(20),dp(10),dp(16),dp(10));
        LinearLayout title=layout(false);
        title.setPadding(0,0,dp(10),0);
        title.addView(label("App filter",14,PURPLE));
        title.addView(label(gesture,19,TEXT));
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(action("Done",v->finish()));
        root.addView(bar);
        // Keep the title and Done visible. The rest scrolls together on small displays.
        list=new ListView(this);
        list.setItemsCanFocus(true);
        list.setDivider(null);list.setPadding(dp(16),0,dp(16),dp(16));
        list.setClipToPadding(false);
        LinearLayout header=layout(false);
        header.setPadding(dp(4),dp(6),dp(4),dp(12));
        TextView info=label("Off means allowed. On means blocked for this gesture only. New apps start off.",14,SUB);
        info.setPadding(0,dp(6),0,dp(8));header.addView(info);
        if(!opt.enabled()||!opt.selected(flag)){
            TextView paused=label(!opt.enabled()?"S-Pen Zoom is paused. Your filters are saved.":"This gesture is off. Your filter applies when you turn it on.",14,MINT);
            paused.setPadding(0,0,0,dp(8));header.addView(paused);
        }
        search=new EditText(this);
        search.setHint("Search apps or package names");
        search.setHintTextColor(SUB);search.setTextColor(TEXT);search.setTextSize(16);
        search.setSingleLine(true);search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE);
        search.setBackground(shape(CARD,dp(15)));
        search.setMinHeight(dp(50));search.setPadding(dp(14),dp(11),dp(14),dp(11));
        header.addView(search,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout filters=layout(true);
        filters.setPadding(0,dp(10),0,0);
        onlyBlocked=new CheckBox(this);
        onlyBlocked.setTextColor(TEXT);onlyBlocked.setTextSize(15);onlyBlocked.setMinHeight(dp(48));
        filters.addView(onlyBlocked,new LinearLayout.LayoutParams(0,-2,1));
        reset=action("Allow all",v->new AlertDialog.Builder(this)
                .setTitle("Allow all apps?")
                .setMessage("Clear every block for “"+gesture+"”, including apps hidden by your search. Other gestures stay unchanged.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Allow all",(d,i)->{
                    opt.allowAll(flag);onlyBlocked.setChecked(false);changed();
                }).show());
        filters.addView(reset);
        header.addView(filters);
        list.addHeaderView(header,null,false);
        message=label("Loading apps…",15,SUB);
        message.setGravity(Gravity.CENTER);message.setPadding(dp(8),dp(20),dp(8),dp(20));
        list.addFooterView(message,null,false);
        list.setAdapter(rows);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        if(state!=null){
            onlyBlocked.setChecked(state.getBoolean("blockedOnly"));
            search.setText(state.getString("query",""));
        }
        onlyBlocked.setOnCheckedChangeListener((v,b)->filter());
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){filter();}
        });
        setContentView(root);filter();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putString("query",search.getText().toString());
        out.putBoolean("blockedOnly",onlyBlocked.isChecked());
    }
    @Override protected void onResume(){
        super.onResume();
        if(isFinishing())return;
        int ticket=++generation;
        blocked=opt.blocked(flag);
        loading=true;
        filter();
        worker.execute(()->{
            Map<String,App> found=new HashMap<>();
            PackageManager pm=getPackageManager();
            boolean failed=false;
            try{
                Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for(ResolveInfo info:pm.queryIntentActivities(launcher,PackageManager.ResolveInfoFlags.of(0))){
                    if(Thread.currentThread().isInterrupted())return;
                    if(info.activityInfo==null)continue;
                    String pkg=info.activityInfo.packageName;
                    if(found.containsKey(pkg))continue;
                    String name=pkg;
                    try{
                        CharSequence label=info.loadLabel(pm);
                        if(label!=null&&!label.toString().trim().isEmpty())name=label.toString().replace('\n',' ').trim();
                    }catch(RuntimeException ignored){} // Removed during scan.
                    found.put(pkg,new App(name,pkg));
                }
            }catch(RuntimeException e){failed=true;}
            found.put(getPackageName(),new App(getString(R.string.app_name),getPackageName()));
            ArrayList<App> sorted=new ArrayList<>(found.values());
            Collator order=Collator.getInstance();
            sorted.sort(Comparator.comparing((App app)->app.name,order).thenComparing(app->app.pkg));
            boolean error=failed;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing()||ticket!=generation)return;
                apps.clear();apps.addAll(sorted);
                listed.clear();listed.addAll(found.keySet());
                loading=false;loadFailed=error;filter();
            });
        });
    }
    @Override protected void onDestroy(){generation++;worker.shutdownNow();super.onDestroy();}
    private void changed(){
        blocked=opt.blocked(flag);
        if(opt.selected(flag) && ZoomService.current!=null)ZoomService.current.filtersChanged();
        filter();
    }
    private void filter(){
        String raw=search.getText().toString().trim();
        String query=raw.toLowerCase(Locale.ROOT);
        onlyBlocked.setText("Blocked only ("+blocked.size()+")");
        reset.setEnabled(!blocked.isEmpty());reset.setAlpha(blocked.isEmpty()?.45f:1f);
        shown.clear();
        for(App app:apps){
            if(onlyBlocked.isChecked()&&!blocked.contains(app.pkg))continue;
            if(app.name.toLowerCase(Locale.ROOT).contains(query)||app.pkg.toLowerCase(Locale.ROOT).contains(query))
                shown.add(app);
        }
        // Always make saved rules removable, even after uninstall or hiding a launcher shortcut.
        for(String pkg:new TreeSet<>(blocked))
            if(!listed.contains(pkg)&&pkg.toLowerCase(Locale.ROOT).contains(query))shown.add(new App("Saved package",pkg));
        if(!loading&&!onlyBlocked.isChecked()&&raw.length()<=255&&PACKAGE.matcher(raw).matches()
                &&!listed.contains(raw)&&!blocked.contains(raw))
            shown.add(0,new App("Custom package",raw));
        String note=loading?"Loading apps…":loadFailed?"Couldn’t load the app list. Reopen this filter or enter an exact package name.":
                !shown.isEmpty()?"":onlyBlocked.isChecked()?(blocked.isEmpty()?"No blocked apps":"No blocked apps match your search."):
                "No matching apps. For an app without a launcher icon, enter its exact package name.";
        message.setText(note);message.setVisibility(note.isEmpty()?View.GONE:View.VISIBLE);
        rows.notifyDataSetChanged();
    }
    private final class Rows extends BaseAdapter {
        @Override public int getCount(){return shown.size();}
        @Override public App getItem(int position){return shown.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int position,View recycled,ViewGroup parent){
            App app=getItem(position);
            Switch row=(Switch)recycled;
            if(row==null){
                row=new Switch(AppFilterActivity.this);
                row.setTextSize(16);row.setTextColor(TEXT);row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinHeight(dp(74));row.setSwitchPadding(dp(10));row.setCompoundDrawablePadding(dp(12));
                row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),new ColorDrawable(CARD),null));
                row.setPadding(dp(12),dp(10),dp(12),dp(10));
            }
            row.setTag(app);
            row.setOnCheckedChangeListener(null);
            row.setChecked(blocked.contains(app.pkg));
            describe(row,app,row.isChecked());
            row.jumpDrawablesToCurrentState();
            row.setOnCheckedChangeListener((v,isBlocked)->{
                describe(v,app,isBlocked);
                opt.setBlocked(flag,app.pkg,isBlocked);
                changed();
            });
            bindIcon(row,app);
            return row;
        }
    }
    private void describe(CompoundButton row,App app,boolean isBlocked){
        String status=isBlocked?"Blocked":"Allowed";
        int start=app.name.length()+1,end=start+status.length();
        SpannableString title=new SpannableString(app.name+"\n"+status+"  ·  "+app.pkg);
        title.setSpan(new AbsoluteSizeSpan(12,true),start,title.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new ForegroundColorSpan(isBlocked?0xffffb9ad:MINT),start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new ForegroundColorSpan(SUB),end,title.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.setText(title);
        row.setStateDescription(status);
    }
    private void setIcon(Switch row,Bitmap bitmap){
        Drawable icon=bitmap==null?shape(0xff38334e,dp(10)):new BitmapDrawable(getResources(),bitmap);
        icon.setBounds(0,0,iconPx,iconPx);
        row.setCompoundDrawablesRelative(icon,null,null,null);
    }
    private void bindIcon(Switch row,App app){
        Bitmap cached=icons.get(app.pkg);
        setIcon(row,cached);
        if(cached!=null||!listed.contains(app.pkg)||worker.isShutdown())return;
        worker.execute(()->{
            try{
                Drawable icon=getPackageManager().getApplicationIcon(app.pkg);
                Bitmap image=Bitmap.createBitmap(iconPx,iconPx,Bitmap.Config.ARGB_8888);
                icon.setBounds(0,0,iconPx,iconPx);icon.draw(new Canvas(image));
                icons.put(app.pkg,image);
                runOnUiThread(()->{if(!isDestroyed()&&row.getTag()==app)setIcon(row,image);});
            }catch(PackageManager.NameNotFoundException|RuntimeException ignored){} // Custom or unavailable package.
        });
    }
}
