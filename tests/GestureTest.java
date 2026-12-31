import io.github.chaosz.harmonysystemui.core.PanelRules;
import static io.github.chaosz.harmonysystemui.core.PanelRules.*;
import static io.github.chaosz.harmonysystemui.core.PanelRules.Page.*;

public final class GestureTest extends Checks {
    public static void main(String[] args) {
        closeTo(240f, split(360, 0, true, false));
        closeTo(200f, split(360, 40, true, false));
        closeTo(480f, split(720, 40, false, false));
        eq(NOTICES, start(200f, 200f, true));
        eq(CONTROLS, start(200.1f, 200f, true));
        eq(NOTICES, start(330f, 200f, false));
        yes(!switchPage(-200, 1000));
        yes(switchPage(-201, 1000));
        yes(!switchPage(30, 100));
        yes(switchPage(31, 100));
        yes(!switchPage(5, 0));
        for (Page origin : new Page[]{NOTICES,CONTROLS}) {
            int sign = origin == NOTICES ? 1 : -1;
            Slide first=slide(origin,-95*sign,365);
            yes(first.forward());
            closeTo(0,first.sourceX());
            closeTo(.5f,first.sourceOpacity());
            closeTo(.95f,first.sourceScale());
            closeTo(265*sign,first.incomingX());
            closeTo(1,first.incomingOpacity());
            Slide full=slide(origin,-250*sign,200);
            closeTo(0,full.incomingX());
            closeTo(0,full.sourceOpacity());
            closeTo(.9f,full.sourceScale());
            Slide opposite=slide(origin,75*sign,365);
            yes(!opposite.forward());
            closeTo(1,opposite.sourceOpacity());
            closeTo(1,opposite.sourceScale());
            closeTo(0,opposite.incomingOpacity());
            yes(opposite.sourceX()*sign>0 && opposite.sourceX()*sign<70);
        }
        eq(Owner.TRACKING, direction(4.99f, 0));
        eq(Owner.TRACKING, direction(5, 5));
        eq(Owner.VERTICAL, direction(4, 5));
        eq(Owner.HORIZONTAL, direction(5, 4));
        yes(expand(100, 0));
        yes(!expand(99.999f, 0));
        yes(!expand(95, 0));
        yes(expand(39, 230, 290));
        yes(!expand(85, -230, 290));
        closeTo(.5f, progress(52.5f));
        yes(!showsTarget(52.5f));
        yes(showsTarget(52.501f));
        closeTo(3f, overscroll(103));
        yes(!expand(94.9f, 250));
        yes(expand(10, 251));
        yes(!expand(1, 2200));
        closeTo(1, progress(140));
        closeTo(0, progress(-1));
        yes(stretch(10, 10, 800) > stretch(100, 10, 800));
        yes(stretch(100, -10, 800) < 0);
        Drag g = new Drag();
        for (Page page : Page.values()) {
            for (int distance = -500; distance <= 500; distance += 5) {
                g.down(page, 2, 334, 0, 300, 200, true, false);
                g.move(2, 334 + distance, distance);
                eq(page, g.cancel());
                yes(!g.tracking());
                closeTo(0, g.dy());
                closeTo(0, g.dx());
                eq(page, g.up(2, 400));
            }
        }
        g.down(CLOSED, 1, 240, 0, 200, 200, true, false);
        g.move(1, 240, 100);
        eq(CONTROLS, g.up(1, 1000));
        g.down(CONTROLS, 2, 100, 300, 1000, 200, true, false);
        g.move(2, 245, 300);
        eq(NOTICES, g.up(2, 1150));
        g.down(NOTICES, 2, 100, 300, 2000, 200, true, true);
        g.move(2, -200, 310);
        eq(Owner.CHILD, g.owner());
        eq(NOTICES, g.up(2, 2080));
        g.down(NOTICES, 2, 100, 300, 2000, 200, true, false);
        g.move(2, 90, 295);
        g.move(2, 110, 292);
        eq(NOTICES, g.up(2, 2100));
        g.down(CLOSED, 7, 100, 0, 3000, 200, true, false);
        g.move(3, 110, 150);
        eq(CLOSED, g.up(7, 3300));
        g.down(NOTICES, 1, 200, 50, 3500, 200, false, false);
        g.move(1, -40, 60);
        eq(NOTICES, g.up(1, 3650));
        g.down(CLOSED, 1, 310, 0, 4000, 190, true, false);
        g.move(1, 311, 140);
        g.move(1, 311, 134);
        eq(CLOSED, g.up(1, 4200, -30));
        g.down(CLOSED, 1, 310, 0, 5000, 190, true, false);
        g.move(1, 311, 50);
        eq(CONTROLS, g.up(1, 5080, 630));
        g.down(CONTROLS, 1, 310, 200, 5500, 190, true, false);
        g.move(1, 310, 180);
        eq(CLOSED, g.up(1, 5550, -355));
        g.down(CLOSED, 2, 35, 0, 6000, 190, true, false);
        g.move(2, 45, 2);
        g.move(2, 80, 200);
        eq(Owner.CHILD, g.owner());
        eq(CLOSED, g.up(2, 6300));
        for (float x : new float[]{-300,-20,0,50,240,500}) {
            for(int ms : new int[]{0,15,60,350,1000}) {
                float initial=springSpeed(x,ms);
                yes(initial>=20 && initial<=25);
                closeTo(0,horizontal(0, initial));
                closeTo(1,horizontal(1, initial));
                for (int i=1;i<=60;i++) {
                    float progress=horizontal(i/60f,initial);
                    yes(progress>0 && progress<1.098f);
                }
            }
        }
        for (Page from : new Page[]{CONTROLS, NOTICES}) {
            float left = from==CONTROLS ? 29 : 328;
            Page other = from==CONTROLS ? NOTICES : CONTROLS;
            for (boolean header : new boolean[]{false,true}) {
                g.down(from,1,left,3,1000,210,true,false,header);
                g.move(1,left,104);
                eq(header,g.switchingFromTop());
                eq(header?other:from,g.up(1,1500));
                g.down(from,1,left,3,2000,210,true,false,header);
                g.move(1,left,103);
                eq(from,g.up(1,2350,250));
                g.down(from,1,left,3,2500,210,true,false,header);
                g.move(1,left,58);
                eq(header?other:from,g.up(1,2600,251));
                g.down(from,1,left,3,2700,210,true,false,header);
                g.move(1,left,155);
                eq(from,g.up(1,2870,-1001));
            }
        }
        g.down(CLOSED,1,27,2,3000,210,true,false,true);
        g.move(1,30,148); g.move(1,29,112);
        eq(NOTICES,g.up(1,3400,-30)); // Peak withdrawal in the desktop branch is independent.
        done("P3 panel ownership and cancellation");
    }
}
