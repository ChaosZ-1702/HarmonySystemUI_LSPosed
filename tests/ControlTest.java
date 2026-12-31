import io.github.chaosz.harmonysystemui.core.*;
import io.github.chaosz.harmonysystemui.core.Controls.*;
import io.github.chaosz.harmonysystemui.core.ControlReplay.*;
import static io.github.chaosz.harmonysystemui.core.Controls.*;
import static io.github.chaosz.harmonysystemui.core.Controls.Key.*;
import java.util.*;
import java.io.IOException;
import java.nio.file.*;

public final class ControlTest extends Checks {
    public static void main(String[] args) throws IOException {
        export();
        eq(12, DEFAULT.keys().size());
        eq(FLASH, DEFAULT.keys().get(0));
        eq(LOCATION, DEFAULT.keys().get(11));
        eq(DEFAULT,Order.read(null));
        eq(DEFAULT,Order.read("1:custom:"+PRESET));
        for (Key k : Key.values()) eq(k, identify(k.spec()+"#_#1"));
        eq(null, identify("wifi-private"));
        eq(null, identify("custom(com.invalid/service)"));
        for (String s : new String[]{"", "0:custom:"+PRESET, "2:custom:"+PRESET,
                "1:custom:"+PRESET+",", "1:custom:"+PRESET+",ring_mode",
                "1:custom:"+PRESET+"|mediaCard", "1:custom:flashlight",
                "1:custom:"+PRESET+",bluetooth_ui_extension", "1:custom:"+"f".repeat(513)}) {
            yes(Order.read(s).nativeOrder());
        }
        eq(List.of(FLASH, DATA, LOCATION, EYE),DEFAULT.resolve(List.of(LOCATION,DATA,EYE,FLASH,LOCATION)));
        eq(List.of(LOCATION,DATA,EYE,FLASH),DEFAULT.system(true).resolve(List.of(LOCATION,DATA,EYE,FLASH,LOCATION)));
        edit();
        placement();
        feedback();
        done("ControlTest");
    }

    private static void export() throws IOException {
        Path folder = Files.createDirectories(Path.of("work/reports"));
        try (var rows = Files.newBufferedWriter(folder.resolve("controls.tsv"))) {
            rows.write("key\tsource\tspec\n");
            for (Key k : Key.values()) rows.write(k+"\t"+k.source+"\t"+k.spec()+"\n");
        }
        try (var rows = Files.newBufferedWriter(folder.resolve("control-grid.tsv"))) {
            rows.write(MIN+"\t"+MAX+"\t"+TOP_ROWS+"\n");
            rows.write(DEFAULT.encode()+"\n");
            for (int size=1; size<=CARDS.size(); size++) {
                for (int media=-1; media<size; media++) {
                    if (size==CARDS.size() && media<0) continue;
                    ArrayList<Key> order = new ArrayList<>(CARDS);
                    order.remove(MEDIA);
                    order.add(media<0 ? order.size() : media, MEDIA);
                    List<Key> available=order.subList(0,size);
                    var slots=topLayout(available,new Order(DEFAULT.keys(),false,order));
                    StringJoiner seq=new StringJoiner(","), result=new StringJoiner(",");
                    int height = 0;
                    for (CardSlot s : slots) {
                        seq.add(s.key().source);
                        result.add(s.row()+":"+s.column()*2);
                        height = Math.max(height,s.row()+s.rows());
                    }
                    rows.write(seq+"\t"+height+"\t"+result+"\n");
                }
            }
        }
    }

    private static void edit() {
        Edit sequence = new Edit(DEFAULT);
        for (int i=0;i<41;i++) sequence.swap(0,1);
        sequence.startDrag();
        sequence.move(FLASH,7);
        var restored = new Edit(DEFAULT,sequence.stableValue(),sequence.history());
        sequence.endDrag(false);
        eq(32,restored.history().size());
        for(int i=0;i<32;i++) {
            eq(sequence.value(),restored.value());
            yes(restored.canUndo());
            sequence.undo();
            restored.undo();
        }
        yes(!restored.canUndo());
        var malformed=new Edit(DEFAULT,DEFAULT,java.util.List.of(DEFAULT.encode(),"not a saved order"));
        yes(!malformed.canUndo());
        Edit edit = new Edit(DEFAULT);
        eq(Outcome.UNAVAILABLE,edit.move(FLASH,-1));
        edit.startDrag();
        eq(Outcome.APPLIED,edit.move(FLASH,10));
        eq(CAST,edit.value().keys().get(9));
        eq(FLASH,edit.value().keys().get(10));
        eq(DEFAULT,edit.stableValue());
        edit.endDrag(false);
        eq(DEFAULT,edit.value());
        yes(!edit.canUndo());
        edit.startDrag();
        for (int i=1; i<=10; i++) edit.move(FLASH,i);
        edit.endDrag(true);
        yes(edit.changed());
        eq(edit.value(),Order.read(edit.value().encode()));
        edit.undo();
        eq(DEFAULT,edit.value());
        edit.swap(0,11);
        eq(LOCATION,edit.value().keys().get(0));
        eq(FLASH,edit.value().keys().get(11));
        edit.moveCard(WIFI, 0,true);
        eq(WIFI,edit.value().cards().get(0));
        edit.useSystem(true);
        yes(edit.value().nativeOrder());
        eq(edit.value(),Order.read(edit.value().encode()));
        edit.reset();
        eq(DEFAULT,edit.value());
        edit.undo();
        yes(edit.value().nativeOrder());
        edit.discard();
        eq(DEFAULT,edit.value());
        eq(Outcome.UNAVAILABLE,edit.add(WIFI));
        while (edit.value().keys().size() < MAX) eq(Outcome.APPLIED,edit.add(edit.available().get(0)));
        eq(Outcome.MAXIMUM,edit.add(edit.available().get(0)));
        eq(edit.value(),Order.read(edit.value().encode()));
        while (edit.value().keys().size() > MIN) eq(Outcome.APPLIED,edit.remove(edit.value().keys().get(0)));
        eq(Outcome.MINIMUM,edit.remove(edit.value().keys().get(0)));
        Edit rotation = new Edit(DEFAULT,edit.stableValue());
        eq(edit.value(),rotation.value());
        rotation.undo();
        eq(DEFAULT,rotation.value());
    }

    private static void placement() {
        List<Cell> sample = List.of(new Cell(LOCATION,0,0,160,200,0),new Cell(null,0,1,160,200,0),
                new Cell(FLASH,1,0,160,200,0), new Cell(RING,2,1,160,200,1),new Cell(SCAN,0,3,180,200,0));
        yes(Arrays.equals(new int[]{2,1,0,3,4},arrange(sample,DEFAULT)));
        yes(Arrays.equals(new int[]{0,1,2,3,4},arrange(sample,DEFAULT.system(true))));
        var top = topLayout(List.of(WIFI, MEDIA, BLUETOOTH, BRIGHTNESS, VOLUME),DEFAULT);
        eq(new CardSlot(MEDIA,0,0,2),top.get(0));
        eq(new CardSlot(WIFI,0,1,1),top.get(1));
        eq(new CardSlot(BLUETOOTH,1,1,1),top.get(2));
        eq(new CardSlot(VOLUME,2,1,1),top.get(4));
        Random r = new Random(127);
        for (int n = 0; n < 3000; n++) {
            List<Key> ks = new ArrayList<>(LIBRARY);
            Collections.shuffle(ks,r);
            List<Key> cards = new ArrayList<>(CARDS);
            Collections.shuffle(cards,r);
            Order pref = new Order(ks.subList(0,MIN+r.nextInt(MAX-MIN+1)),false,cards);
            eq(pref,Order.read(pref.encode()));
            Collections.shuffle(ks,r);
            int size = 1 + r.nextInt(ks.size());
            ArrayList<Cell> cells = new ArrayList<>();
            for (int i=0;i<size;i++) cells.add(new Cell(i%8 == 0 ? null : i%7 == 0 ? FLASH : ks.get(i),
                    i/4,i%4,r.nextBoolean()?100:200,r.nextInt(3)*100,i%11==0?-1:i/12));
            int[] moves = arrange(cells,pref);
            boolean[] seen = new boolean[size];
            for (int i=0;i<size;i++) {
                int next = moves[i];
                yes(!seen[next]);
                seen[next]=true;
                Cell a = cells.get(i), b = cells.get(next);
                eq(a.zone(),b.zone());
                eq(a.height(),b.height());
                eq(a.width(),b.width());
                if (a.key() == null || a.zone() < 0 || a.height()==0 || cells.stream().filter(x->x.key()==a.key()).count()>1)
                    eq(i,next);
            }
            Set<Integer> grid = new HashSet<>();
            for (var s : topLayout(CARDS,pref)) {
                for (int y=s.row(); y<s.row()+s.rows(); ++y) yes(grid.add(2*y+s.column()));
            }
            eq(8,grid.size());
        }
    }

    private static void feedback() {
        eq(State.PENDING,state(2,true,false));
        eq(State.POLICY,state(2,true,true));
        eq(State.NATIVE,state(7,false,false));
        eq(State.UNAVAILABLE,state(0,false,false));
        ControlReplay q = new ControlReplay();
        for (Key k:LIBRARY) {
            State stable = q.state(k);
            Request a = q.begin(k);
            eq(State.PENDING,q.state(k));
            eq(null,q.begin(k));
            yes(!q.finish(a,Response.FAILED));
            eq(stable,q.state(k));
            Request b = q.begin(k);
            yes(!q.finish(a,Response.ACK));
            eq(State.PENDING,q.state(k));
            yes(!q.finish(b,Response.DENIED));
            eq(stable,q.state(k));
            q.policy(k,true);
            eq(null,q.begin(k));
            eq(State.POLICY,q.state(k));
            q.policy(k,false);
        }
        Request stale = q.begin(WIFI);
        q.lock(true);
        eq(State.POLICY,q.state(WIFI));
        eq(null,q.begin(BLUETOOTH));
        q.lock(false);
        yes(!q.finish(stale,Response.ACK));
        eq(State.ON,q.state(WIFI));
        Request data = q.begin(DATA);
        yes(q.finish(q.begin(AIRPLANE),Response.ACK));
        eq(State.UNAVAILABLE,q.state(DATA));
        yes(!q.finish(data,Response.ACK));
        eq(null,q.begin(HOTSPOT));
        yes(q.finish(q.begin(AIRPLANE),Response.ACK));
        eq(State.ON,q.state(DATA));
        eq(null,q.begin(DEVICE));
        q.brightness(119);
        eq(100,q.brightness());
        q.auto(false); yes(!q.auto());
        yes(!q.route(Route.OFFLINE));
        eq(Route.PHONE,q.route());
        yes(q.route(Route.HEADSET));
        yes(!q.volume(92));
        yes(q.warning());
        eq(44,q.volume());
        q.confirm(false);
        eq(44,q.volume());
        q.volume(92); q.confirm(true);
        eq(92,q.volume());
        yes(q.finish(q.begin(BLUETOOTH),Response.ACK));
        eq(Route.PHONE,q.route());
        yes(!q.route(Route.HEADSET));
        q.session(Session.NONE);
        q.transport(0);
        yes(!q.playing());
        q.session(Session.MUSIC);
        Playback playing=q.requestTransport(0);
        yes(!q.playing() && q.pending() && !q.canTransport(1));
        eq(null,q.requestTransport(0));
        q.session(Session.TALK);
        q.session(Session.MUSIC);
        yes(!q.receive(playing,Response.ACK) && !q.playing() && !q.pending());
        yes(!q.receive(q.requestTransport(0),Response.FAILED) && !q.playing() && !q.pending());
        Playback skipped=q.requestTransport(1);
        q.lock(true);
        q.lock(false);
        yes(!q.receive(skipped,Response.ACK) && q.track()==0);
        Playback start=q.requestTransport(0);
        yes(q.receive(start,Response.ACK) && q.playing());
        yes(!q.receive(start,Response.ACK) && q.playing());
        q.transport(0);
        q.progress(36);
        q.transport(0);
        q.tick();
        eq(37,q.progress());
        q.session(Session.TALK);
        yes(!q.playing());
        eq(8,q.progress());
        q.session(Session.MUSIC);
        eq(37,q.progress());
        q.transport(-1);
        eq(2,q.track());
        q.session(Session.TALK);
        eq(0,q.track()); eq(8,q.progress());
        q.session(Session.MUSIC);
        eq(2,q.track());
        eq(0,q.progress());
        q.transport(0);
        q.progress(100); q.tick();
        eq(0,q.track());
        eq(0,q.progress());
    }
}
