import io.github.chaosz.harmonysystemui.core.NoticeReplay;
import static io.github.chaosz.harmonysystemui.core.Notices.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public final class NoticeTest {
    static int checks;
    static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("notice check " + checks);
    }
    static Item entry(int id, long version, int mask) {
        return new Item(new Id(mask >> 8, id), version, 5, 14, 0, id, id, Kind.MESSAGE,
                (mask&64)!=0 ? Category.LIVE : Category.NORMAL, Live.DEFAULT,
                (mask&128)!=0 ? Visibility.SECRET : Visibility.PRIVATE, (mask&1)!=0,
                (mask&2)!=0, (mask&4)!=0, (mask&8)!=0,(mask&16)==0,(mask&32)==0);
    }
    static Item ordered(int id, Category category, Live live, int group, long time) {
        return new Item(new Id(0,id),0,5,14,group,id,time,Kind.NORMAL,category,live,
                Visibility.PUBLIC,false,false,false,false,true,false);
    }
    public static void main(String[] args) throws Exception {
        privacy();
        groupsAndBounds();
        windows();
        races();
        gestures();
        export();
        System.out.println("Notification rules, privacy and update collisions: " + checks + " checks passed");
    }

    static void windows() {
        check(Window.of(25,1).equals(new Window(1,17,8,false)));
        check(Window.bindLimit(-1)==25 && Window.bindLimit(1)==49 && Window.bindLimit(Integer.MAX_VALUE)==97);
        for (int size=-1;size<=110;size++) {
            int end=0;
            for (int page=0;page<PREPARED_PAGES;page++) {
                Window w=Window.of(size,page);
                check(w.first()<=end && w.length()>=0 && w.length()<=MAX_GROUP);
                end=w.first()+w.length();
                if (!w.next()) break;
                check(w.length()==MAX_GROUP && end<Window.bindLimit(page));
            }
            check(end==Math.max(0,Math.min(MAX_GROUP*PREPARED_PAGES,size)));
        }
    }

    static void privacy() {
        for (int i=0; i<512; i++) {
            Item n=entry(1,0,i);
            boolean hidden=(i&257)!=0;
            boolean mask=(i&6)!=0;
            check(n.exposure(0,false)==(hidden||mask&&(i&128)!=0 ? Exposure.HIDDEN :
                    mask ? Exposure.MASK : Exposure.FULL));
            check(n.exposure(0,true)==(hidden||(i&128)!=0 ? Exposure.HIDDEN : Exposure.MASK));
            check(n.permits(Action.CLEAR,0,false)==(!hidden&&!mask&&(i&(8|16|64))==0));
            check(n.permits(Action.REPLY,0,false)==(!hidden&&!mask&&(i&32)==0));
            for (Action a:Action.values()) check(!n.permits(a,0,true));
            NoticeReplay r=new NoticeReplay();
            r.update(n);
            r.switchTo(0,true);
            check(!r.beginReply(n)&&r.stageAll()==0);
            r.switchTo(0,false);
            check(r.stageAll()==(n.permits(Action.CLEAR,0,false)?1:0));
        }
        var pub=ordered(0,Category.NORMAL,Live.DEFAULT,0,7);
        check(pub.exposure(0,true)==Exposure.FULL && !pub.permits(Action.VISIT,0,true));
    }

    static void groupsAndBounds() {
        for (int count=0;count<=100;count++) {
            var lists = new ArrayList<Item>();
            for (int j=0;j<count;j++) lists.add(entry(j,1,0));
            List<Group> result=groups(lists);
            check(result.size()==(count==0?0:1));
            check(overflow(lists,24).size()==Math.max(count-24,0));
            if (count==0) continue;
            Group g=result.get(0);
            check(g.page(false,false,24,false,1).size()==Math.min(count,3));
            check(g.page(false,true,24,false,1).size()==1);
            check(g.page(true,false,24,false,-2).get(0).rank()==count-1);
            for (boolean low:new boolean[]{false,true}) for (double limit:new double[]{-1,7,8,12.99,23,24,25,999}) {
                int max=low?5:Math.max(8,Math.min((int)limit,24));
                check(g.page(true,false,limit,low,0).size()==Math.min(count,max));
                var unique=new HashSet<Id>();
                for (int p=0;p<=(count-1)/max;p++)
                    for (var n:g.page(true,false,limit,low,p)) check(unique.add(n.id()));
                check(unique.size()==count);
                check(g.page(true,false,limit,low,Integer.MAX_VALUE).contains(lists.get(0)));
            }
        }
        var items=new ArrayList<Item>();
        int i=0;
        for (var category:Category.values()) {
            if (category==Category.LIVE) {
                for (Live cl:Live.values()) items.add(ordered(++i,category,cl,0,i));
            } else items.add(ordered(++i,category,Live.DEFAULT,0,i));
        }
        var before=List.copyOf(items);
        Collections.reverse(items);
        var group=groups(items);
        for (int j=0;j<before.size();j++) check(group.get(j).items().get(0)==before.get(j));
        for (int j=0;j<25;j++) items.add(ordered(++i,Category.EMERGENCY,Live.DEFAULT,0,i));
        check(groups(items).size()==group.size()+25);
        Item a=entry(0,1,16), b=entry(1,1,8), c=entry(2,1,0);
        check(overflow(List.of(a,b,c),2).equals(List.of(c)));
        check(overflow(List.of(b,c,a),1).equals(List.of(b,c)));
        check(groups(List.of(a,b,c,entry(0,1,256),ordered(4,Category.NORMAL,Live.DEFAULT,21,1))).size()==3);
    }

    static void races() {
        var r=new NoticeReplay();
        Item msg=entry(3,1,0), newer=entry(3,2,0), hidden=entry(3,3,4);
        check(r.update(msg)&&r.beginReply(msg));
        check(r.update(newer)&&r.replying().equals(msg.id()));
        check(r.dispatch(msg,Action.REPLY)==null);
        var sent=r.dispatch(newer,Action.REPLY);
        check(sent!=null&&!r.beginReply(newer));
        check(r.dispatch(newer,Action.VISIT)==null);
        check(r.receipt(sent,false)&&!r.receipt(sent,true)&&r.beginReply(newer));
        sent=r.dispatch(newer,Action.REPLY);
        check(r.receipt(sent,true)&&!r.beginReply(newer));
        check(r.receipt(r.dispatch(newer,Action.VISIT),true)&&!r.beginReply(newer));
        check(r.update(hidden)&&r.replying()==null&&!r.update(msg));
        check(r.stageAll()==0);
        check(r.remove(hidden.id(),4)&&!r.update(hidden));
        r.reset();
        for(int i=0;i<25;i++) r.update(entry(i,1,i==4?16:i==1?8:0));
        check(r.stageAll()==23 && r.visible().get(0).items().size()==2);
        r.undo();
        check(r.pending()==0&&r.visible().get(0).items().size()==25);
        r.stageAll();
        check(r.update(newer)&&!r.remove(newer.id(),1));
        check(r.remove(new Id(0,6),1)&&r.pending()==21);
        var ops=r.commit();
        check(ops.size()==21&&r.commit().isEmpty());
        check(!r.receipt(null,true));
        for(var op:ops) check(r.receipt(op,true)&&!r.receipt(op,true));
        check(r.visible().get(0).items().size()==3);
        check(r.beginReply(newer));
        r.update(hidden);
        check(r.replying()==null);
        r.reset();
        r.update(msg);
        var visit=r.dispatch(msg,Action.VISIT);
        check(r.dispatch(msg,Action.VISIT)==null);
        r.switchTo(0,true);
        check(!r.receipt(visit,true));
        r.switchTo(0,false);
        check(!r.can(msg,Action.VISIT) && r.can(msg,Action.CLEAR));
        check(r.stageAll()==1&&r.commit().size()==1);
        check(r.update(newer));
        r.stageAll();
        var clear=r.commit().get(0);
        check(r.update(hidden)&&!r.receipt(clear,true)&&r.current(hidden));
        r.switchTo(1,false);
        check(r.visible().isEmpty()&&r.pending()==0&&!r.update(msg));
        var other=entry(3,1,256);
        check(r.update(other)&&r.beginReply(other));
        r.switchTo(0,false);
        check(r.replying()==null&&r.dispatch(other,Action.REPLY)==null&&r.visible().isEmpty());
    }

    static void export() throws Exception {
        var folder=java.nio.file.Files.createDirectories(java.nio.file.Path.of("work/reports"));
        try(var file=java.nio.file.Files.newBufferedWriter(folder.resolve("notice-feedback.tsv"))) {
            file.write("landscape\tmenu\tbanner\tmask\tdx\tcue\n");
            for(boolean land:new boolean[]{false,true}) for(int menu:new int[]{54,110})
                for(boolean banner:new boolean[]{false,true}) for(int mask=0;mask<16;mask++) {
                    int threshold=menu+leftDistance(land);
                    boolean allowed=removable((mask&1)==0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0);
                    var cue=new DragFeedback();
                    for(int dx:new int[]{0,1-threshold,-threshold,-threshold-1,-threshold,1-threshold,-threshold,-1}) {
                        boolean fired=cue.move(dx,menu,land,allowed,banner);
                        file.write(land+"\t"+menu+"\t"+banner+"\t"+mask+"\t"+dx+"\t"+fired+"\n");
                    }
                }
        }
        try(var file=java.nio.file.Files.newBufferedWriter(folder.resolve("notification.tsv"))) {
            file.write("landscape\tmenu\topened\tmask\tdx\twidth\tchoice\n");
            for(boolean landscape:new boolean[]{false,true}) for(int menu:new int[]{54,110})
                for(boolean opened:new boolean[]{false,true}) for(int mask=0;mask<16;mask++) {
                    int limit=menu+leftDistance(landscape);
                    boolean allowed=removable((mask&1)==0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0);
                    for(int width:new int[]{300,363,370}) for(int dx:new int[]{-limit-1,-limit,-limit+1,
                            -menu-1,-menu,-menu+1,-13,-12,-11,-1,0,1,width/2-1,width/2,width/2+1,width}) {
                        var result=swipe(dx,0,width,menu,opened,landscape,allowed,false);
                        file.write(landscape+"\t"+menu+"\t"+opened+"\t"+mask+"\t"+dx+"\t"+width+"\t"+result+"\n");
                    }
                }
        }
    }

    static void gestures() {
        DragFeedback cue=new DragFeedback();
        check(!cue.move(-195.99f,96,false,true,false));
        check(cue.move(-196,96,false,true,false));
        check(!cue.move(-220,96,false,true,false));
        check(!cue.move(-196,96,false,true,false));
        check(!cue.move(-195,96,false,true,false));
        check(!cue.move(-196,96,false,false,false));
        check(!cue.move(-196,96,false,true,true));
        check(cue.move(-196,96,false,true,false));
        cue.reset();
        check(!cue.move(Float.NaN,96,false,true,false));
        check(cue.move(-316,96,true,true,false));
        for (boolean landscape:new boolean[]{false,true}) for (int dx=-400;dx<400;dx++) {
            int boundary=landscape?316:196;
            check(swipe(dx,0,330,96,false,landscape,true,false)==
                    (dx>=165 || dx<=-boundary?Swipe.REMOVE:dx<=-12?Swipe.MENU:Swipe.RESET));
            check(swipe(dx,1000,330,96,false,landscape,false,false)!=Swipe.REMOVE);
            check(swipe(dx,-1200,330,96,true,landscape,true,true)==Swipe.RESET);
        }
        check(swipe(11,750,300,90,false,false,true,false)==Swipe.REMOVE);
        check(swipe(11,749,300,90,false,false,true,false)==Swipe.RESET);
        check(swipe(-17,-751,300,90,false,false,true,false)==Swipe.MENU);
        check(swipe(-105,-751,300,90,true,false,true,false)==Swipe.REMOVE);
        check(swipe(14,750,300,90,true,false,true,false)==Swipe.RESET);
        check(swipe(Float.NaN,1000,300,90,false,false,true,false)==Swipe.RESET);
        check(exitDuration(600,10)==400&&exitDuration(-200,1000)==200);
        check(exitDuration(-200,-2000)==200&&exitDuration(100,750)==133);
    }
}
