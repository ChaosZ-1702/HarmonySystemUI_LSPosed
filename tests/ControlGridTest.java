import io.github.chaosz.harmonysystemui.core.ControlGrid;
import io.github.chaosz.harmonysystemui.core.Controls;
import java.util.*;
import static io.github.chaosz.harmonysystemui.core.Controls.*;
import static io.github.chaosz.harmonysystemui.core.ControlGrid.*;

public final class ControlGridTest {
    static int permutations,checks;
    static void check(boolean value) {
        if (!value) throw new AssertionError("plan "+permutations+" check "+checks);
        checks++;
    }
    static void layouts(List<Key> top) {
        Edit edit=new Edit(new Order(DEFAULT.keys(),false,top));
        edit.remove(Key.RING);
        edit.add(Key.NFC);
        edit.startDrag();
        edit.move(Key.NFC,0);
        edit.endDrag(false);
        check(edit.value().keys().get(0)!=Key.NFC);
        edit.startDrag();
        edit.move(Key.NFC,0);
        edit.endDrag(true);
        Order order=Order.read(edit.value().encode());
        check(order.keys().get(0)==Key.NFC);
        for (boolean portraitSliders : List.of(false,true)) {
            var input=new ArrayList<Item>();
            for (Key k:CARDS) {
                boolean slide=portraitSliders && (k==Key.VOLUME || k==Key.BRIGHTNESS);
                input.add(new Item(input.size(),k,Section.TOP,slide?1:2,slide||k==Key.MEDIA?2:1));
            }
            for (Key k:LIBRARY) if (k!=Key.SCAN) input.add(new Item(input.size(),k,Section.TOGGLE,1,1));
            input.add(new Item(input.size(),null,Section.HOST,2,1));
            input.add(new Item(input.size(),null,Section.HOST,1,2));
            Plan plan=ControlGrid.plan(order,input);
            check(plan.equals(ControlGrid.plan(order,input)));
            boolean[][] hits=new boolean[plan.rows()][COLUMNS];
            List<Key> toggles=new ArrayList<>();
            for (Place p:plan.positions()) {
                Item t=p.item();
                check(t.section()==Section.TOP == (p.row()<plan.toggleStart()));
                if (t.section()==Section.TOGGLE) toggles.add(t.key());
                for (int i=0;i<t.rows();i++) for (int j=0;j<t.columns();j++) {
                    check(!hits[p.row()+i][p.column()+j]);
                    hits[p.row()+i][p.column()+j]=true;
                }
            }
            check(toggles.equals(order.keys().stream().filter(k->k!=Key.SCAN).toList()));
            check(plan.positions().size()==top.size()+toggles.size()+2);
            if (!portraitSliders) for (var p:Controls.topLayout(top,order)) {
                check(plan.positions().stream().anyMatch(q->p.key()==q.item().key() && q.row()==p.row()
                        && p.column()*2==q.column() && q.item().rows()==p.rows()));
            }
        }
        permutations++;
    }
    static void permute(List<Key> items,int i) {
        if (i==items.size()) { layouts(items); return; }
        for (int j=i;j<items.size();j++) {
            Collections.swap(items,i,j);
            permute(items,i+1);
            Collections.swap(items,i,j);
        }
    }
    public static void main(String[] args) {
        permute(new ArrayList<>(CARDS),0);
        check(permutations==5040);
        for (int n=1;n<=256;n*=2) {
            var list=new ArrayList<Item>();
            for (int i=0;i<n;i++) list.add(new Item(i,null,Section.HOST,4,2));
            check(plan(DEFAULT,list).rows()==2*n);
        }
        System.out.println("Control grid OK "+permutations+" orders, "+checks+" checks");
    }
}
