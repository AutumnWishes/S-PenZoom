package android.hardware.input;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.util.ArrayList;

/** Records attempted frames only. No IPC or input injection. */
public final class InputManagerGlobal {
    private static final InputManagerGlobal instance = new InputManagerGlobal();
    public static InputManagerGlobal getInstance() { return instance; }
    public final ArrayList<MotionEvent> frames = new ArrayList<>();
    public int rejectAction = -1;
    public boolean injectInputEvent(InputEvent event, int mode) {
        MotionEvent e = (MotionEvent) event;
        assert !e.recycled;
        e.injectionMode=mode;
        frames.add(e);
        return e.action != rejectAction;
    }
}
