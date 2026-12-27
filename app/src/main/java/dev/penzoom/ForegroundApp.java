package dev.penzoom;

import android.app.ActivityManager;
import android.content.ComponentName;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Supplier;

/** Runs on the Shizuku pen thread. Inspect only the first task on the display
 * that receives the pinch. Never retain a task, its Intent or a usage log. */
final class ForegroundApp implements Supplier<String> {
    private Object manager;
    private Method tasks;
    @Override public String get(){
        try{
            if(tasks==null){
                Class<?> c=Class.forName("android.app.ActivityTaskManager");
                manager=c.getMethod("getInstance").invoke(null);
                tasks=c.getMethod("getTasks",int.class,boolean.class,boolean.class,int.class);
            }
            // Include activities hidden from Recents. Do not request intent extras.
            List<?> result=(List<?>)tasks.invoke(manager,1,false,false,android.view.Display.DEFAULT_DISPLAY);
            if(result==null || result.isEmpty() ||
                    !(result.get(0) instanceof ActivityManager.RunningTaskInfo info))return null;
            if(!info.isVisible())return null;
            ComponentName top=info.topActivity;
            return top==null?null:top.getPackageName();
        }catch(ReflectiveOperationException | RuntimeException | LinkageError unavailable){
            return null;
        }
    }
}
