import io.github.chaosz.harmonysystemui.core.HostIcons;
import io.github.chaosz.harmonysystemui.core.Samples;
import io.github.chaosz.harmonysystemui.core.StatusRules;
import static io.github.chaosz.harmonysystemui.core.StatusRules.*;
import java.nio.file.*;
import java.util.*;

public final class StatusTest {
    static int checks;
    static void expect(boolean pass, String message) {
        ++checks;
        if (!pass) throw new AssertionError(message);
    }

    static void signals() {
        Sim a = new Sim(1, Radio.G4P, true, Flow.NONE, false);
        Sim b = new Sim(0, Radio.G5, false, Flow.OUT, false);
        Signal two = new Signal(a, b, false, false, false);
        expect(a.width() == 25.43f && b.width() == 26.86f, "measured paths");
        expect(two.measure(33.99f).mode() == Mode.HIDDEN, "minimum");
        expect(two.measure(34).mode() == Mode.STACK, "at minimum");
        expect(two.measure(55.72f).mode() == Mode.STACK, "strictly greater than reserved");
        expect(two.measure(55.73f).mode() == Mode.SEPARATE, "room for arrows");
        expect(new Signal(a, b, false, false, true).measure(160).mode() == Mode.FORCED,
                "explicit force survives spare width");
        expect(new Sim(5, Radio.G5, false, Flow.NONE, true).radio() == Radio.UNKNOWN, "suppression");
        for (Radio one : Radio.values()) for (Radio second : Radio.values()) {
            var pair = new Signal(new Sim(1, one, true, Flow.IDLE, false),
                    new Sim(5, second, false, Flow.BOTH, false), false, false, false);
            float minimum = Math.max(one.stack, second.stack);
            expect(pair.measure(minimum).width() == minimum, "widest badge");
            expect(pair.measure(Math.nextDown(minimum)).mode() == Mode.HIDDEN, "one ULP");
        }
        expect(HostIcons.radio("stat_sys_data_connected_5g_cust_available") == Radio.UNKNOWN, "no claims");
        expect(HostIcons.radio("stat_sys_data_connected_5ga") == Radio.G5A, "5A");
        expect(HostIcons.wifi("stat_sys_wifi2_6plus_signal_2") == null, "no dual-WLAN loss");
        expect(HostIcons.wifi("stat_sys_wifi_signal_2_fully").bars() == 2, "legacy WLAN");
        expect(HostIcons.wifi("stat_sys_wifi7_plus_signal_4").plus(), "Wi-Fi 7+");
        expect(HostIcons.bars("stat_sys_signal_five_5") == 5, "five levels");
        expect(HostIcons.bars("stat_sys_signal_4") == 5, "full");
        expect(HostIcons.bars("stat_sys_signal_carrier_network_change") < 0, "carrier animation");
        expect(HostIcons.bars("stat_sys_signal_five_null") < 0 && HostIcons.bars("stat_sys_signal_null") < 0,
                "a crossed-out icon is not zero bars");
        for (int level=10;level<=100;level+=10) for(boolean ear:new boolean[]{false,true}) {
            String id="ic_hnstatusbar_"+(ear?"earphone":"bluetooth")+"_battery"+level;
            Accessory device = HostIcons.accessory(id);
            expect(device!=null && device.headset()==ear && device.power().step()==level,"Bluetooth decile");
            expect(HostIcons.accessory(id+"_registered")==null,"protected variant");
        }
        for (String suffix : new String[]{"", "0", "00", "01", "-10", "05", "99", "110", "_level10"})
            expect(HostIcons.accessory("ic_hnstatusbar_bluetooth_battery"+suffix)==null, "reject "+suffix);
        expect(HostIcons.mark("ic_statusbar_hd_plus") == Mark.VOLTE_PLUS
                && HostIcons.mark("ic_statusbar_hd_warning") == null, "keep operator warnings");
        for(int step:new int[]{14,16,17,20}) for(int w=0; w<130; w++){
            int cells=StatusRules.capacity(w*3,3,step*3);
            expect(cells<=5 && cells*step<=w,"host width and dot");
            for(int count=0;count<=12;count++) for(int host:new int[]{0,1,4,5,20,Integer.MAX_VALUE}){
                int n=StatusRules.nativeLimit(host,count,cells);
                expect(n<=host && n>=0 && (cells==0 || count<=cells || n+1<=cells),"native limit");
            }
        }
        expect(HostIcons.mark("stat_sys_privacy") == null, "never replace privacy");
        expect(HostIcons.flow("stat_sys_signal_inout") == Flow.BOTH, "activity");
    }

    static void battery() {
        int fg = 0xff010203;
        for (int level = 0; level <= 100; level++) for (Charge charge : Charge.values()) {
            Battery b = new Battery(level, charge, true, Label.INSIDE);
            expect(b.step() >= level && b.step() < level + 10, "ceil");
            expect(b.step() % 10 == 0 || b.step() == 5 || b.step() == 95, "known symbol");
            int expected = charge != Charge.NONE || level > 20 ? fg : level <= 10 ? 0xffff3320 : 0xffff9b1a;
            expect(b.paint(fg) == expected, "charge/low precedence");
            expect(b.badge().contains(charge == Charge.NONE ? "leaf" : "bolt"), "badge precedence");
        }
    }

    static void geometry(Frame f, Content content, Plan p) {
        var sorted = new ArrayList<>(p.boxes());
        sorted.sort(Comparator.comparingDouble(Box::x));
        int rightEdge = 0;
        for (Box b : sorted) {
            if (!b.visible()) continue;
            expect(b.x() >= -.001f && b.y() >= 0 && b.end() <= f.width() + .001f
                    && b.y() + b.h() <= f.height(), "frame bounds");
            expect(f.holeLeft() == f.holeRight() || b.end() <= f.holeLeft() + .001f
                    || b.x() >= f.holeRight() - .001f, "cutout " + f + " " + b);
            expect(b.left(f.density()) >= rightEdge, "overlap " + f + " " + b);
            rightEdge = b.right(f.density());
            if (f.immersive()) expect(b.slot() == Slot.PRIVACY, "full screen");
        }
        expect(p.shown() <= 5 && p.shown() + p.overflow() == content.notifications(), "notification budget");
        if (content.privacy() && f.width() >= 240)
            expect(p.first(Slot.PRIVACY).visible(), "privacy survives");
    }

    static void hostRails() {
        Signal cellular=new Signal(new Sim(5,Radio.G5,false,Flow.BOTH,false),
                new Sim(1,Radio.G4P,true,Flow.NONE,false),false,false,false);
        var labels=List.of(Mark.HD,Mark.VOLTE_PLUS,Mark.BLUETOOTH,Mark.PAIRED,Mark.NFC);
        int runs=0;
        for (boolean rtl:new boolean[]{false,true})
        for (float d:new float[]{1,2.625f,3.5f,4.25f})
        for (float width:new float[]{320,352,412,560})
        for (float carrier:new float[]{0,34,160})
        for (int step:new int[]{14,16,22})
        for (int ceiling:new int[]{0,1,4,8})
        for (int notices:new int[]{0,1,2,5,12})
        for (int shift:new int[]{0,36,64}) {
            Frame f=new Frame(width,38,d,0,0,width/2-10,width/2+10,rtl,false,false);
            var fixed=new ArrayList<Fixed>();
            fixed.add(new Fixed(Slot.PRIVACY,rtl?18:width-28,rtl?28:width-18));
            float from=width/2+26+shift;
            fixed.add(new Fixed(Slot.MARK,rtl?width-from-12:from,rtl?width-from:from+12));
            Content c=new Content(46,carrier,0,notices,false,labels,cellular,
                    new Wifi(3,7,true,Flow.IN,false,false),new Battery(9,Charge.NONE,true,Label.INSIDE));
            Rails rails=new Rails(fixed,rtl?width/2+12:76,rtl?width-76:width/2-12,step,ceiling);
            Plan p=layout(f,c,rails);
            geometry(f,c,p);
            expect(p.first(Slot.PRIVACY).reason()==Why.RESERVED,"physical privacy");
            expect(p.shown()<=ceiling,"user icon ceiling");
            for (Box b:p.boxes()) {
                if (b.slot()==Slot.MARK && (b.index()==Mark.HD.ordinal() || b.index()==Mark.BLUETOOTH.ordinal()))
                    expect(!b.visible() && b.reason()==Why.POLICY,"consolidated duplicate");
                if (b.visible() && (b.slot()==Slot.APP || b.slot()==Slot.MORE))
                    expect(b.x()>=rails.appLeft()-.001f && b.end()<=rails.appRight()+.001f,"physical app lane");
            }
            runs++;
        }
        System.out.println("Status host rails OK "+runs+" layouts");
    }

    static void liveType() {
        expect(Capsule.scale(16,80,20,90,22,1)==.875f,"14 fp with room");
        expect(Capsule.scale(16,80,20,60,22,1)==.75f,"12 fp at limit");
        expect(Capsule.scale(16,80,20,59,22,1)==1,"give back undersized slot");
        expect(Capsule.scale(14,80,20,90,18,1)==.9f,"height competes with width");
        for (float bad : new float[]{0,-1,Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY}) {
            expect(Capsule.scale(bad,80,20,90,22,1)==1,"invalid size");
            expect(Capsule.scale(16,bad,20,90,22,1)==1,"invalid layout");
            expect(Capsule.scale(16,80,bad,90,22,1)==1,"invalid height");
            expect(Capsule.scale(16,80,20,90,22,bad)==1,"invalid units");
        }
        for (float fp : new float[]{1,1.25f,2.625f,3.5f,4.5f})
        for (int size=9;size<=20;size++)
        for (int slot=1;slot<=160;slot++)
        for (int high : new int[]{14,18,22,28}) {
            float k=Capsule.scale(size*fp,80*fp,20*fp,slot*fp,high*fp,fp);
            if (k!=1) expect(size*k>=11.9999f && size*k<=14.0001f && k<=1.2f
                    && 80*k<=slot+.001f && 20*k<=high+.001f,"live type fits on both axes");
        }
    }

    public static void main(String[] args) throws Exception {
        liveType();
        hostRails();
        signals();
        battery();
        StringBuilder table = new StringBuilder("case\tmode\tslot\tindex\tx_px\ty_px\tw_px\th_px\treason\tstate\n");
        int runs = 0;
        for (float w : new float[]{168, 240, 280, 320, 360, 1280 / 3.5f, 412, 520, 800})
        for (float d : new float[]{1, 1.25f, 2.625f, 3.5f, 4.25f})
        for (boolean rtl : new boolean[]{false,true})
        for (float textScale : new float[]{.85f, 1f, 1.3f, 2f})
        for (float hole : new float[]{-1,0, .4f, .5f, .92f})
        for (Samples sample : Samples.values()) {
            float l = hole < 0 ? 0 : Math.max(w * hole - 12, 0);
            float r = hole < 0 ? 0 : Math.min(w, w * hole + 12);
            Frame frame = new Frame(w, sample == Samples.LOCKED ? 48 : 38, d, 0, 0, l, r, rtl,
                    sample == Samples.LOCKED, sample == Samples.IMMERSIVE);
            Content c = sample.status(42 * textScale, 188 * textScale);
            Plan p = StatusRules.layout(frame, c);
            geometry(frame, c, p);
            if (w == 1280 / 3.5f && d == 3.5f && !rtl && textScale == 1 && hole == .5f) {
                for (Box b : p.boxes()) {
                    String state = switch (b.slot()) {
                        case SIGNAL -> c.cellular().toString();
                        case WIFI -> c.wifi().toString();
                        case BATTERY -> c.battery().toString() + " step=" + c.battery().step();
                        case MARK -> Mark.values()[b.index()].glyph;
                        default -> "";
                    };
                    table.append(String.join("\t", sample.name(), p.mobile().mode().name(), b.slot().name(),
                            "" + b.index(), "" + b.left(d), "" + Math.round(b.y() * d),
                            "" + (b.right(d) - b.left(d)), "" + Math.round(b.h() * d),
                            b.reason().name(), state)).append('\n');
                }
            }
            runs++;
        }
        Path dir = Files.createDirectories(Path.of("work/reports"));
        Files.writeString(dir.resolve("status.tsv"), table);
        System.out.println("StatusTest PASS " + runs + " layouts, " + checks + " checks");
    }
}
