import io.github.chaosz.harmonysystemui.core.CardPlacement;
import io.github.chaosz.harmonysystemui.core.Controls;
import java.util.*;
import static io.github.chaosz.harmonysystemui.core.CardPlacement.*;
import static io.github.chaosz.harmonysystemui.core.Controls.*;
import static io.github.chaosz.harmonysystemui.core.Controls.Key.*;

/** Cover the default phone area, all edit orders, both reading directions and irregular hosts. */
public final class CardPlacementTest {
    static int checks, edits, exchanged;
    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }
    static Slot slot(Key key,int row,int col,int rows,int cols,int zone,boolean rtl) {
        int w=76*cols-14;
        return new Slot(new Cell(key,row,col,w,76*rows-14,zone),rtl?290-col*76-w:col*76,row*76,cols,rows);
    }
    static List<Slot> source(boolean rtl) {
        return new ArrayList<>(List.of(slot(WIFI,0,0,1,2,0,rtl),slot(BLUETOOTH,0,2,1,2,0,rtl),
                slot(MEDIA,1,0,2,2,0,rtl),slot(BRIGHTNESS,1,2,2,1,0,rtl),slot(VOLUME,1,3,2,1,0,rtl),
                slot(DEVICE,3,0,1,4,0,rtl),slot(null,4,0,1,1,1,rtl),slot(LOCATION,4,1,1,1,1,rtl),
                slot(FLASH,4,2,1,1,1,rtl)));
    }
    static Grid grid(boolean rtl) { return new Grid(290,366,4,62,62,14,14,rtl); }
    static Position here(Slot s) { return new Position(s.left(),s.top()); }
    static void checkPlan(boolean rtl, List<Slot> src, Order o) {
        Position[] result=plan(grid(rtl),src,o);
        check(Arrays.equals(result,plan(grid(rtl),src,o)),"determinism");
        long covered=0;
        for(int i=0;i<result.length;i++){
            Slot s=src.get(i);
            int l=result[i].left(), t=result[i].top();
            check(l>=0 && t>=0 && l+s.cell().width()<=290 && t+s.cell().height()<=366,"viewport");
            check(t%76==0 && l%76==0,"cell edge");
            for(int r=t/76; r<t/76+s.rows(); r++) for(int c=l/76;c<l/76+s.columns();c++){
                long bit=1L<<(r*4+c);
                check((covered&bit)==0,"no overlap");
                covered |= bit;
            }
        }
        check(covered==(rtl ? 0xeffffL : 0x7ffffL),"coverage with hole");
        check(result[6].equals(here(src.get(6))),"private slot");
        check(result[8].equals(here(src.get(7))) && result[7].equals(here(src.get(8))),"small order retained");
        if(!result[2].equals(here(src.get(2)))) exchanged++;
        if(o.cards().equals(CARDS))
            check(result[2].equals(new Position(rtl?152:0,0)),"first media card");
        edits++;
    }
    static void orders(ArrayList<Key> cards, int index) {
        if(index==cards.size()){
            Order o=new Order(Controls.DEFAULT.keys(),false,cards);
            checkPlan(true,source(true),o);
            checkPlan(false,source(false),o);
            return;
        }
        for(int i=index;i<cards.size();i++){
            Collections.swap(cards,i,index);
            orders(cards,index+1);
            Collections.swap(cards,i,index);
        }
    }
    public static void main(String[] args) {
        orders(new ArrayList<>(CARDS),0);
        check(edits==10080 && exchanged>3000,"mixed-span exercise");
        for(boolean rtl:new boolean[]{true,false}){
            var src=source(rtl);
            var g=grid(rtl);
            var disabled=plan(g,src,DEFAULT.system(true));
            for(int i=0;i<disabled.length;i++) check(disabled[i].equals(here(src.get(i))),"native");
            src.set(2,slot(MEDIA,1,0,2,2,-1,rtl));
            check(plan(g,src,DEFAULT)[2].equals(here(src.get(2))),"fold boundary");
            src=source(rtl);
            src.set(0,slot(WIFI,0,0,1,2,1,rtl));
            check(plan(g,src,DEFAULT)[0].equals(here(src.get(0))),"other zone");
            src=source(rtl);
            src.set(1,slot(WIFI,0,2,1,2,0,rtl));
            var pair=plan(g,src,DEFAULT);
            check(pair[0].equals(here(src.get(0))) && pair[1].equals(here(src.get(1))),"duplicate");
            src=source(rtl);
            var old=src.get(0);
            src.set(0,new Slot(old.cell(),old.left(),1,2,1));
            check(plan(g,src,DEFAULT)[2].equals(here(src.get(2))),"irregular label height");
            src=source(rtl);
            src.add(slot(null,0,0,1,1,-1,rtl));
            var locked=plan(g,src,DEFAULT);
            for(int i=0;i<locked.length;i++) check(locked[i].equals(here(src.get(i))),"overlap aborts all");
            src=source(rtl);
            src.set(1,slot(BLUETOOTH,0,2,1,2,-1,rtl));
            var partial=plan(g,src,DEFAULT);
            check(partial[1].equals(here(src.get(1))),"blocked area");
            src=source(rtl);
            src.set(1,slot(BLUETOOTH,0,2,1,2,0,rtl));
            check(plan(new Grid(290,366,0,0,0,0,0,rtl),src,DEFAULT)[2].equals(here(src.get(2))),
                    "unready metrics");
        }
        System.out.println("Card placement OK ("+edits+" orders/directions, "+exchanged+
                " media moves, "+checks+" checks)");
    }
}
