package dev.penzoom;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure Java filtering for the S Pen's separate evdev node. */
final class PenFilter {
    static final int READY=1, ERROR=6, HOVER=10, OUT=11, TOUCHING=12, LIFT=13, LOST=14;
    static final int PRESSED=15, RELEASED=16, EXPIRED=17;
    // The pen worker sends points separately from status codes. ARM_MOVE
    // follows the hovering tip and must never change the zoom.
    static final int TAP=1, SECOND=2, DRAG=3, HELD_TAP=4, ARM=5, ARM_MOVE=6, ARM_CONTACT=7;
    static final int TAP_WINDOW_MS=330, ARM_WINDOW_MS=1500;
    static final int CLICK_MAX_MS=250, CLICK_GAP_MS=330;
    /** Only reads capability descriptions from getevent -p or -lp, never a global event stream. */
    static final class Discovery {
        private static final Pattern DEVICE = Pattern.compile(
                "^add device [0-9]+: (/dev/input/event[0-9]{1,5})$");
        private static final Pattern NAME = Pattern.compile("^name:\\s*\"([^\"]+)\"$");
        private static final Pattern PEN_NAME = Pattern.compile(
                "(?:(?:sec|samsung)(?:e|s)?pen|wacom(?:i2c|emr|epen|spen))(?:[12])?");
        private static final Pattern SECTION = Pattern.compile("^([A-Z]+)\\s*\\([0-9A-Fa-f]{4}\\):");
        private static final Pattern AXIS = Pattern.compile(
                "^(ABS_X|ABS_Y|0000|0001)\\s*:\\s*value\\s+-?\\d+,\\s*min\\s+(-?\\d+),\\s*max\\s+(-?\\d+)(?:,.*)?$");
        private int[] limits = new int[4], penLimits;
        private String node, result, section;
        private boolean named, tool, side, tip, mixed, multiple, denied;
        private int pressed, initial;
        private int nodes;
        private boolean penNameSeen,penFeaturesSeen,unsafe;
        private String missing = "";

        void line(String raw) {
            String s = raw.trim();
            if (s.contains("Permission denied") || s.contains("Operation not permitted")) denied = true;
            if (s.startsWith("add device ")) {
                finish();
                Matcher m = DEVICE.matcher(s);
                node = m.matches() ? m.group(1) : null;
                section = "";
                pressed=0;
                limits = new int[4];
                if(node!=null)nodes++;
                named = tool = side = tip = mixed = false;
                return;
            }
            if (node == null) return;
            Matcher name = NAME.matcher(s);
            if (name.matches()) {
                String normalized = name.group(1).toLowerCase(Locale.ROOT).replaceAll("[ _-]", "");
                named = PEN_NAME.matcher(normalized).matches();
                return;
            }
            Matcher header = SECTION.matcher(s);
            if (header.find()) {
                section = header.group(1);
                s = s.substring(header.end()).trim();
            }
            if (s.contains("ABS_MT_") || s.contains("BTN_TOOL_FINGER") ||
                    ("ABS".equals(section) && s.matches("003[56]\\s*:.*"))) mixed = true;
            if ("ABS".equals(section)) {
                Matcher range=AXIS.matcher(s);
                if(range.matches()){
                    int i=range.group(1).equals("0000")||range.group(1).equals("ABS_X")?0:2;
                    try {
                        limits[i]=Integer.parseInt(range.group(2));
                        limits[i+1]=Integer.parseInt(range.group(3));
                    } catch(NumberFormatException ignored) { limits[i]=limits[i+1]=0; }
                }
            }
            if (!"KEY".equals(section)) return;
            for (String token : s.split("\\s+")) {
                // Android marks an active capability with a trailing star. The marker
                // changes its state, never its identity, including for excluded devices.
                boolean down=token.endsWith("*");
                if(down)token=token.substring(0,token.length()-1);
                switch (token.toUpperCase(Locale.ROOT)) {
                    case "BTN_TOOL_PEN": case "BTN_DIGI": case "0140": tool = true; if(down)pressed|=1; break;
                    case "BTN_TOOL_RUBBER": case "0141": if(down)pressed|=2; break;
                    case "BTN_STYLUS": case "014B": side=true; if(down)pressed|=4; break;
                    case "BTN_TOUCH": case "014A": tip = true; if(down)pressed|=8; break;
                    case "BTN_TOOL_FINGER": case "0145": case "BTN_MOUSE": case "BTN_LEFT":
                    case "0110": case "KEY_A": case "001E": case "KEY_Q": case "0010":
                    case "KEY_SPACE": case "0039": case "KEY_ENTER": case "001C": mixed = true; break;
                }
            }
        }

        private void finish() {
            if(node!=null && tool && side && tip) penFeaturesSeen=true;
            if(node!=null && named){
                penNameSeen=true;
                unsafe|=mixed;
                missing=(!tool?" proximity":"")+(!side?" side button":"")+(!tip?" tip":"");
            }
            if (node != null && named && tool && side && tip && !mixed) {
                if (result != null && !result.equals(node)) multiple = true;
                result = node;
                initial = pressed;
                penLimits=limits;
            }
            node = null;
        }
        String path() {
            finish();
            return multiple ? null : result;
        }
        PenFilter newFilter(){
            if(path()==null) throw new IllegalStateException("No verified pen device");
            return new PenFilter(initial);
        }
        TipTracker tracker() {
            if(path()==null) throw new IllegalStateException("No verified pen device");
            return new TipTracker(penLimits[0],penLimits[1],penLimits[2],penLimits[3]);
        }
        String reason(){
            finish();
            if(multiple)return "More than one S Pen device was reported.";
            if(unsafe)return "The pen shares a touch or keyboard device. Pen Zoom is paused.";
            if(penNameSeen)return "Pen identified. Missing controls"+missing+".";
            if(penFeaturesSeen)return "Pen controls found under an unrecognized device name.";
            if(denied)return "Android denied access to pen device descriptions.";
            if(nodes==0)return "No input device descriptions returned by Android.";
            return "No dedicated S Pen in "+nodes+" device descriptions.";
        }
        boolean denied() { return denied; }
        boolean ambiguous() { return multiple; }
        boolean canRetry() {
            return path() == null && !multiple && !unsafe && !denied;
        }
    }

    private boolean pen, rubber, touching, button, dropping;

    PenFilter(){this(0);}
    private PenFilter(int initial){
        pen=(initial&1)!=0;
        rubber=(initial&2)!=0;
        button=(initial&4)!=0;
        touching=(initial&8)!=0;
    }
    boolean inRange(){return pen&&!rubber&&!dropping;}
    boolean touching(){return touching;}
    boolean button(){return button;}
    boolean hovering(){return inRange()&&!touching;}
    boolean dropping(){return dropping;}
    // Keep the physical button separate from Samsung framework motion flags.
    void event(int type,int code,int value){
        if(type==0 && code==3){
            pen=rubber=touching=button=false;
            dropping=true;
        } else if(dropping) {
            if(type==0 && code==0)dropping=false;
        } else if(type==1 && (value==1 || value==0)){
            switch(code){
                case 0x140:pen=value==1;break;
                case 0x141:rubber=value==1;break;
                case 0x14a:touching=value==1;break;
                case 0x14b:button=value==1;break;
            }
        } else if(type==0 && code==0 && !pen && !rubber)touching=button=false;
    }
}
