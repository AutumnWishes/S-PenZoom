package dev.penzoom;

/** Standalone JVM tests. No Android APIs or hardware access. */
public final class PenFilterTest {
    private static final int PEN = 0x140, RUBBER = 0x141, TOUCH = 0x14a, BUTTON = 0x14b;
    private static final String NODE = "/dev/input/event13";
    private static final String PEN_INFO =
            "add device 3: " + NODE + "\n  name:     \"sec_e-pen\"\n  events:\n" +
            "    KEY (0001): BTN_TOOL_PEN BTN_TOOL_RUBBER BTN_TOUCH\n" +
            "                BTN_STYLUS BTN_STYLUS2\n" +
            "    ABS (0003): ABS_X : value 0, min 0, max 30000\n" +
            "                ABS_Y : value 0, min 0, max 40000\n";
    private static int checks;
    private static void eq(Object want, Object got) {
        ++checks;
        if (!java.util.Objects.equals(want, got)) {
            throw new AssertionError("Check " + checks + " expected " + want + " got " + got);
        }
    }
    private static PenFilter.Discovery parse(String text) {
        PenFilter.Discovery d = new PenFilter.Discovery();
        for (String s : text.split("\\n")) d.line(s);
        return d;
    }
    private static void testGalaxyDescription() {
        // S26 Ultra labels and line break from the phone. Device numbers may change.
        String prefix="add device 8: "+NODE+"\n  name:     \"sec_e-pen\"\n  events:\n";
        String labels=prefix+"    KEY (0001): KEY_HOMEPAGE          00fd                  BTN_DIGI              BTN_TOOL_RUBBER       \n"
                +"                BTN_TOUCH             BTN_STYLUS            \n";
        String numeric=prefix+"    KEY (0001): 00ac  00fd  0140  0141  014a  014b  \n";
        String ranges="    ABS (0003): 0000  : value 0, min 0, max 7330, fuzz 4, flat 0, resolution 0\n"
                +"                0001  : value 0, min 0, max 15881, fuzz 4, flat 0, resolution 0\n"
                +"                0018  : value 0, min 0, max 4095, fuzz 0, flat 0, resolution 0\n"
                +"    SW  (0005): 000f*\n  input props:\n    <none>\n";
        eq(true,parse(numeric+ranges).tracker().valid());
        eq(true,parse(PEN_INFO).tracker().valid());
        eq(false,parse(numeric).tracker().valid());
        eq(false,parse(numeric+ranges).newFilter().button());
        for(String description:new String[]{labels,numeric}){
            eq(NODE,parse(description).path());
            eq(false,parse(description).canRetry());
            for(String code:new String[]{"0140","0141","014a","014b","BTN_DIGI","BTN_TOUCH","BTN_STYLUS","BTN_TOOL_RUBBER"}){
                if(!description.contains(code))continue;
                PenFilter.Discovery d=parse(description.replace(code,code+"*"));
                eq(NODE,d.path());
                eq(code.equals("0140")||code.equals("BTN_DIGI"),d.newFilter().hovering());
            }
        }
        eq(false,parse(numeric+numeric.replace(NODE,"/dev/input/event6")).canRetry());
        eq(false,parse(labels.replace("00fd","KEY_ENTER*")).canRetry());
        eq(false,parse(numeric.replace("00fd","0145*")).canRetry());
        eq(false,parse("Permission denied").canRetry());
        eq(null,parse(numeric.replace("014b","")).path());
        eq(true,parse("").canRetry());
        eq("No input device descriptions returned by Android.",parse("").reason());
        eq("Pen controls found under an unrecognized device name.",parse(labels.replace("sec_e-pen","unknown")).reason());
    }
    private static void testDiscovery() {
        eq(NODE, parse(PEN_INFO).path());
        String galaxyHover=PEN_INFO.replace("BTN_TOOL_PEN","BTN_DIGI*");
        eq(NODE,parse(galaxyHover).path());
        eq(NODE,parse(galaxyHover.replace("BTN_TOUCH","BTN_TOUCH*")).path());
        eq(NODE,parse(galaxyHover.replace("BTN_STYLUS ","BTN_STYLUS* ")).path());
        eq(NODE,parse(galaxyHover.replace("BTN_DIGI*","0140*").replace("BTN_TOUCH","014a*")
                .replace("BTN_STYLUS ","014b* ")).path());
        eq(null,parse(galaxyHover.replace("BTN_STYLUS2","KEY_A*")).path());
        eq(null,parse(galaxyHover.replace("BTN_STYLUS2","BTN_TOOL_FINGER*")).path());
        eq(null,parse(galaxyHover.replace("BTN_STYLUS2","001E*")).path());
        eq(null,parse(galaxyHover.replace("BTN_STYLUS2","0145*")).path());
        eq(NODE, parse(PEN_INFO.replace("BTN_TOOL_PEN","BTN_DIGI")).path());
        eq(NODE, parse(PEN_INFO.replace("sec_e-pen", "sec_epen")).path());
        eq(NODE, parse(PEN_INFO.replace("sec_e-pen", "Wacom I2C")
                .replace("BTN_TOOL_PEN", "0140").replace("BTN_STYLUS", "014b")
                .replace("BTN_TOUCH", "014a")).path());
        eq(null, parse(PEN_INFO.replace("sec_e-pen", "sec_touchscreen")).path());
        eq(null, parse(PEN_INFO.replace("sec_e-pen", "usb keyboard")).path());
        eq(null, parse(PEN_INFO.replace("BTN_STYLUS ", "")).path());
        eq(null, parse(PEN_INFO.replace("BTN_TOOL_PEN", "BTN_TOOL_MOUSE")).path());
        eq(null, parse(PEN_INFO.replace("BTN_TOUCH", "")).path());
        eq(null, parse(PEN_INFO.replace("BTN_STYLUS2", "KEY_A")).path());
        eq(null, parse(PEN_INFO.replace("BTN_STYLUS2", "BTN_TOOL_FINGER")).path());
        eq(null, parse(PEN_INFO.replace("ABS_X", "ABS_MT_POSITION_X")).path());
        eq(null, parse(PEN_INFO.replace("ABS_X", "0035")).path());
        eq(null, parse(PEN_INFO.replace(NODE, "/dev/input/event1; bad")).path());
        eq(null, parse(PEN_INFO.replace(NODE, "/dev/input/../event13")).path());
        eq(NODE, parse(PEN_INFO.replace(NODE, "/dev/input/event2")
                .replace("sec_e-pen", "sec_touchscreen") + PEN_INFO).path());
        PenFilter.Discovery two = parse(PEN_INFO + PEN_INFO.replace(NODE, "/dev/input/event2"));
        eq(null, two.path());
        eq(true, two.ambiguous());
        eq(true, parse("could not open /dev/input/event1, Permission denied").denied());
        eq(null, parse("").path());
    }

    private static int frame(PenFrames f,long now,int... keys){
        for(int i=0;i<keys.length;i+=2)f.event(1,keys[i],keys[i+1],now);
        return f.event(0,0,0,now);
    }
    private static void testContact(){
        PenFilter f=parse(PEN_INFO.replace("BTN_TOOL_PEN","BTN_DIGI*")).newFilter();
        eq(true,f.hovering());
        PenFrames frames=new PenFrames(f,new TipTracker(0,7330,0,15881));
        frames.event(3,0,3665,0);frames.event(3,1,8000,0);
        for(int i=0;i<2;i++){
            eq(0,frame(frames,i*100,TOUCH,1));
            eq(0,frame(frames,i*100+70,TOUCH,0));
            eq(0,frames.kind);
        }
        eq(PenFilter.PRESSED,frame(frames,220,BUTTON,1));
        eq(0,frame(frames,240,TOUCH,1));
        eq(0,frame(frames,310,TOUCH,0));eq(PenFilter.HELD_TAP,frames.kind);eq(.5f,frames.x);
        eq(PenFilter.TOUCHING,frame(frames,440,TOUCH,1));eq(PenFilter.SECOND,frames.kind);
        frames.event(3,1,7000,452);
        eq(0,frame(frames,452));eq(PenFilter.DRAG,frames.kind);
        eq(0,frame(frames,467));eq(0,frames.kind);
        for(int i=1;i<300;i++)eq(PenFilter.TOUCHING,frames.heartbeat(440+180*i));
        eq(PenFilter.LIFT,frame(frames,55000,TOUCH,0));eq(0,frames.kind);
        eq(0,frames.heartbeat(55500));eq(0f,frames.x);
        frame(frames,56000,TOUCH,1);
        frame(frames,56100,TOUCH,0);eq(PenFilter.HELD_TAP,frames.kind);
        eq(PenFilter.RELEASED,frame(frames,56130,BUTTON,0,BUTTON,1));
        eq(0,frame(frames,56150,TOUCH,1));eq(0,frames.kind);
        eq(PenFilter.LOST,frames.event(0,3,0,56400));
        frames.event(1,PEN,1,56401);frames.event(0,0,0,56401);eq(false,f.inRange());
        eq(PenFilter.HOVER,frame(frames,56410,PEN,1));
        eq(PenFilter.OUT,frame(frames,56430,PEN,0));
        eq(0f,frames.x);eq(0f,frames.y);
    }
    private static PenFrames plain(){
        PenFrames f=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),false);
        f.event(3,0,3665,0);f.event(3,1,8000,0);
        eq(PenFilter.HOVER,frame(f,0,PEN,1));
        return f;
    }
    private static void plainTap(PenFrames f,long now){
        eq(0,frame(f,now,TOUCH,1));eq(0,f.kind);
        eq(0,frame(f,now+60,TOUCH,0));eq(PenFilter.TAP,f.kind);
    }
    private static void testPlainMode(){
        PenFrames f=plain();
        plainTap(f,10);
        eq(PenFilter.TOUCHING,frame(f,150,TOUCH,1));eq(PenFilter.SECOND,f.kind);
        f.event(3,0,4200,160);
        eq(0,frame(f,160));eq(PenFilter.DRAG,f.kind);eq(4200/7330f,f.x);
        f.event(3,1,7000,170);
        eq(0,frame(f,170));eq(PenFilter.DRAG,f.kind);eq(7000/15881f,f.y);
        eq(PenFilter.TOUCHING,f.heartbeat(350));
        eq(PenFilter.LIFT,frame(f,400,TOUCH,0));eq(0,f.kind);
        eq(false,f.touching());eq(0,f.heartbeat(700));eq(0f,f.x);eq(0f,f.y);
        plainTap(f,750);
        eq(PenFilter.EXPIRED,frame(f,811+PenFilter.TAP_WINDOW_MS,TOUCH,1));
        eq(0,f.kind);eq(false,f.touching());

        f=plain();
        plainTap(f,10);f.event(3,0,5200,140);
        eq(PenFilter.EXPIRED,frame(f,140,TOUCH,1));eq(0,f.kind);
        f=plain();
        frame(f,10,BUTTON,1);
        for(int i=0;i<2;i++){
            frame(f,30+i*100,TOUCH,1);eq(0,f.kind);
            frame(f,80+i*100,TOUCH,0);eq(0,f.kind);
        }
        frame(f,220,BUTTON,0);plainTap(f,230);
        eq(PenFilter.RELEASED,frame(f,320,BUTTON,1,BUTTON,0));
        eq(0,frame(f,350,TOUCH,1));eq(0,f.kind);
        // A fresh worker must never adopt an ongoing stroke as a new tap.
        PenFilter touching=parse(PEN_INFO.replace("BTN_TOOL_PEN","BTN_DIGI*")
                .replace("BTN_TOUCH","BTN_TOUCH*")).newFilter();
        f=new PenFrames(touching,new TipTracker(0,7330,0,15881),false);
        f.event(3,0,3600,0);f.event(3,1,8000,0);
        eq(0,frame(f,30,TOUCH,0));eq(0,f.kind);
        plainTap(f,50);
        // A button press between taps or during a drag ends the sequence.
        for(boolean active:new boolean[]{false,true}){
            f=plain();plainTap(f,10);
            if(active)eq(PenFilter.TOUCHING,frame(f,140,TOUCH,1));
            eq(PenFilter.RELEASED,frame(f,150,BUTTON,1));
            eq(0,f.kind);eq(false,f.touching());eq(0f,f.x);
            frame(f,165,BUTTON,0,TOUCH,1);eq(0,f.kind);
            f.event(3,0,4000,180);frame(f,180);eq(0,f.kind);
            frame(f,210,TOUCH,0);eq(0,f.kind);
            plainTap(f,250);
            eq(PenFilter.TOUCHING,frame(f,365,TOUCH,1));eq(PenFilter.SECOND,f.kind);
            eq(PenFilter.OUT,frame(f,400,PEN,0));eq(0,f.kind);eq(false,f.touching());
        }
    }
    private static PenFrames hover(int mask) {
        PenFrames f=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),mask);
        f.event(3,0,3665,0);f.event(3,1,8000,0);
        frame(f,0,PEN,1);
        return f;
    }
    private static void click(PenFrames f,long start){
        frame(f,start,BUTTON,1);
        eq(0,f.kind);
        frame(f,start+70,BUTTON,0);
    }
    private static void arm(PenFrames f){
        click(f,10);eq(0,f.kind);
        click(f,150);eq(PenFilter.ARM,f.kind);eq(220L,f.time);
        eq(false,f.touching());eq(0,f.heartbeat(400));
    }
    private static void testCombinations(){
        for(int mask=0;mask<=Gestures.ALL;mask++){
            for(boolean held:new boolean[]{true,false}){
                boolean enabled=(mask & (held?Gestures.HELD:Gestures.TIP))!=0;
                PenFrames f=hover(mask);
                if(held)frame(f,10,BUTTON,1);
                frame(f,60,TOUCH,1);eq(0,f.kind);
                frame(f,130,TOUCH,0);
                eq(enabled?(held?PenFilter.HELD_TAP:PenFilter.TAP):0,f.kind);
                frame(f,240,TOUCH,1);
                eq(enabled?PenFilter.SECOND:0,f.kind);eq(enabled,f.touching());
                f.event(3,1,7000,260);frame(f,260);
                eq(enabled?PenFilter.DRAG:0,f.kind);
                frame(f,380,TOUCH,0);eq(false,f.touching());eq(0,f.kind);
                if(held)frame(f,390,BUTTON,0);
            }
            boolean enabled=(mask & Gestures.CLICKS)!=0;
            PenFrames f=hover(mask);
            click(f,10);eq(0,f.kind);click(f,150);
            eq(enabled?PenFilter.ARM:0,f.kind);eq(false,f.touching());
            f.event(3,0,6000,280);frame(f,280);
            eq(enabled?PenFilter.ARM_MOVE:0,f.kind);
            if(enabled){eq(6000/7330f,f.x);eq(280L,f.time);}
            frame(f,290);eq(0,f.kind);
            f.event(3,0,1600,360);frame(f,360,TOUCH,1);
            eq(enabled?PenFilter.ARM_CONTACT:0,f.kind);eq(enabled,f.touching());
            if(enabled){eq(1600/7330f,f.x);eq(360L,f.time);}
            f.event(3,1,6000,370);frame(f,370);
            eq(enabled?PenFilter.DRAG:0,f.kind);
            // A long pause is independent of the arming timeout.
            eq(enabled?PenFilter.TOUCHING:0,f.heartbeat(9000));
            f.event(3,0,5500,9010);frame(f,9010);eq(enabled?PenFilter.DRAG:0,f.kind);
            frame(f,9020,TOUCH,0);eq(false,f.touching());eq(0,f.kind);
            frame(f,9040,TOUCH,1);eq(false,f.touching());eq(0,f.kind);
        }
    }
    private static void testClickTiming(){
        // Boundary values for the button press, gap and arm.
        PenFrames f=hover(Gestures.CLICKS);
        int first=PenFilter.CLICK_MAX_MS,second=first+PenFilter.CLICK_GAP_MS;
        frame(f,0,BUTTON,1);frame(f,first,BUTTON,0);
        frame(f,second,BUTTON,1);frame(f,second+first,BUTTON,0);eq(PenFilter.ARM,f.kind);
        frame(f,second+first+PenFilter.ARM_WINDOW_MS-1,TOUCH,1);
        eq(PenFilter.ARM_CONTACT,f.kind);
        for(int delay:new int[]{0,1,2000}){
            f=hover(Gestures.ALL);arm(f);
            int expired=220+PenFilter.ARM_WINDOW_MS+delay;
            eq(PenFilter.EXPIRED,frame(f,expired,TOUCH,1));
            eq(false,f.touching());eq(0,f.kind);
            frame(f,expired+70,TOUCH,0);eq(PenFilter.TAP,f.kind);
        }
        f=hover(Gestures.CLICKS);arm(f);
        f.event(3,0,4000,1200);frame(f,1200);eq(PenFilter.ARM_MOVE,f.kind);
        eq(PenFilter.EXPIRED,frame(f,220+PenFilter.ARM_WINDOW_MS));eq(0,f.kind);
        frame(f,2300,TOUCH,1);eq(0,f.kind);
        // No intervening motion report is required to re-arm after timeout.
        f=hover(Gestures.CLICKS);arm(f);
        click(f,220+PenFilter.ARM_WINDOW_MS);click(f,370+PenFilter.ARM_WINDOW_MS);
        eq(PenFilter.ARM,f.kind);
        f=hover(Gestures.ALL);click(f,10);
        click(f,81+PenFilter.CLICK_GAP_MS);eq(0,f.kind);
        for(boolean firstLong:new boolean[]{true,false}){
            f=hover(Gestures.ALL);
            long up=10+(firstLong?PenFilter.CLICK_MAX_MS+1:50);
            frame(f,10,BUTTON,1);frame(f,up,BUTTON,0);eq(0,f.kind);
            frame(f,up+50,BUTTON,1);
            frame(f,up+50+(firstLong?50:PenFilter.CLICK_MAX_MS+1),BUTTON,0);
            eq(0,f.kind);eq(false,f.touching());
        }
    }
    private static void testClickCancellation(){
        // Switching button state between taps cannot mix held and plain modes.
        for(boolean held:new boolean[]{false,true}){
            PenFrames f=hover(Gestures.ALL);
            if(held)frame(f,10,BUTTON,1);
            frame(f,20,TOUCH,1);frame(f,90,TOUCH,0);
            eq(held?PenFilter.HELD_TAP:PenFilter.TAP,f.kind);
            eq(PenFilter.RELEASED,frame(f,120,BUTTON,held?0:1));
            frame(f,165,TOUCH,1);eq(0,f.kind);eq(false,f.touching());
            frame(f,215,TOUCH,0);eq(held?PenFilter.TAP:PenFilter.HELD_TAP,f.kind);
        }
        // After a plain tap, a click cancels that tap even if released before contact.
        PenFrames f=hover(Gestures.ALL);plainTap(f,15);click(f,110);
        frame(f,210,TOUCH,1);eq(0,f.kind);eq(false,f.touching());
        frame(f,270,TOUCH,0);click(f,290);eq(0,f.kind);
        // A held screen stroke preempts a pending click pair.
        f=hover(Gestures.ALL);click(f,10);frame(f,150,BUTTON,1);
        frame(f,160,TOUCH,1);frame(f,210,TOUCH,0);eq(PenFilter.HELD_TAP,f.kind);
        frame(f,230,TOUCH,1);eq(PenFilter.SECOND,f.kind);
        frame(f,270,TOUCH,0);frame(f,300,BUTTON,0);eq(0,f.kind);
        click(f,340);eq(0,f.kind);
        f=hover(Gestures.ALL);arm(f);
        eq(PenFilter.RELEASED,frame(f,250,BUTTON,1));eq(0,f.kind);
        frame(f,300,BUTTON,0);frame(f,350,TOUCH,1);eq(0,f.kind);
        f=hover(Gestures.ALL);arm(f);
        frame(f,240,TOUCH,1);eq(PenFilter.ARM_CONTACT,f.kind);
        eq(PenFilter.RELEASED,frame(f,300,BUTTON,1));eq(false,f.touching());
        frame(f,320,BUTTON,0);frame(f,380,TOUCH,0);eq(0,f.kind);
        // A button and tip transition in a single frame cannot count as a click.
        f=hover(Gestures.ALL);click(f,10);frame(f,180,BUTTON,1);
        frame(f,200,BUTTON,0,TOUCH,1);eq(0,f.kind);
        frame(f,260,TOUCH,0);eq(0,f.kind);
        for(int[] glitch:new int[][]{{BUTTON,1,BUTTON,0},{TOUCH,1,TOUCH,0},{PEN,0,PEN,1}}){
            f=hover(Gestures.ALL);arm(f);
            frame(f,250,glitch);eq(0,f.kind);
            frame(f,280,TOUCH,1);eq(0,f.kind);
        }
        f=hover(Gestures.ALL);arm(f);
        eq(PenFilter.OUT,frame(f,250,PEN,0));
        frame(f,290,PEN,1);frame(f,310,TOUCH,1);eq(0,f.kind);
        f=hover(Gestures.ALL);arm(f);
        eq(PenFilter.LOST,f.event(0,3,0,250));
        frame(f,260);frame(f,270,PEN,1);frame(f,290,TOUCH,1);eq(0,f.kind);
        f=hover(Gestures.ALL);arm(f);
        eq(PenFilter.LOST,frame(f,205,TOUCH,1));eq(0,f.kind);
        f=hover(Gestures.CLICKS);click(f,10);
        frame(f,120,BUTTON,0);frame(f,160,BUTTON,2);frame(f,170,BUTTON,0);
        eq(0,f.kind);frame(f,185,TOUCH,1);eq(0,f.kind);
        // A button already down at connection cannot count as click one.
        PenFilter held=parse(PEN_INFO.replace("BTN_TOOL_PEN","BTN_DIGI*")
                .replace("BTN_STYLUS ","BTN_STYLUS* ")).newFilter();
        f=new PenFrames(held,new TipTracker(0,7330,0,15881),Gestures.ALL);
        f.event(3,0,3665,0);f.event(3,1,8000,0);
        frame(f,10,BUTTON,0);click(f,30);eq(0,f.kind);
    }
    private static void testArmPosition(){
        PenFrames f=new PenFrames(new PenFilter(),new TipTracker(0,7330,0,15881),Gestures.ALL);
        frame(f,0,PEN,1);click(f,10);click(f,150);eq(0,f.kind);
        f.event(3,0,3665,330);frame(f,330);eq(0,f.kind);
        f.event(3,1,8000,550);frame(f,550);eq(PenFilter.ARM,f.kind);
        eq(220L,f.time);eq(.5f,f.x);eq(8000/15881f,f.y);
        frame(f,580,TOUCH,1);eq(PenFilter.ARM_CONTACT,f.kind);
        f=hover(Gestures.CLICKS);arm(f);
        f.event(3,1,-1,280);eq(PenFilter.LOST,frame(f,280));eq(0,f.kind);
        f.event(3,1,5000,350);frame(f,350,TOUCH,1);eq(0,f.kind);
    }
    public static void main(String[] args){
        testCombinations();testClickTiming();testClickCancellation();testArmPosition();
        testGalaxyDescription();testDiscovery();testContact();testPlainMode();
        System.out.println("PenFilter passed "+checks+" checks.");
    }
}
