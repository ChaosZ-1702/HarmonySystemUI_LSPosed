package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import io.github.chaosz.harmonysystemui.OrderActivity;
import io.github.chaosz.harmonysystemui.PreviewActivity;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.PanelRules.Page;
import io.github.chaosz.harmonysystemui.ui.*;
import static io.github.chaosz.harmonysystemui.ui.Ui.tr;

/** Drive real window re-creation and, when supported, two adjacent activities owned by this app. */
final class TransitionLab {
    private final Activity base;
    private final LabRunner lab;
    private final SampleLab sample;

    TransitionLab(Activity base,LabRunner lab) {
        this.base=base;
        this.lab=lab;
        sample=new SampleLab(lab);
    }

    private void rotate(int angle) {
        Activity old=sample.screen;
        lab.ui(() -> old.setRequestedOrientation(LabRunner.orientation(angle)));
        sample.screen = lab.resumed(old.getClass(),angle,old);
        lab.check(old.isDestroyed() && sample.screen!=old,"old activity destroyed");
    }

    private PanelDeck deck() { return (PanelDeck)sample.findType(PanelDeck.class); }
    private OrderEditor editor() { return (OrderEditor)sample.findType(OrderEditor.class); }
    private void choose(String cn,String en) {
        lab.check(((View)sample.label(editor(),cn,en).getParent()).performClick(),"choose "+en);
    }

    String rotation() {
        sample.launch(PreviewActivity.class);
        lab.ui(() -> deck().show(Page.CONTROLS,false));
        lab.frames();
        lab.ui(() -> {
            View tile=sample.desc(deck(),TileGlyph.label(sample.screen,Controls.Key.WIFI));
            lab.check(tile.performClick(),"sent sample change");
            lab.check(tr(sample.screen,"等待确认","Waiting").contentEquals(tile.getStateDescription()),"pending until receipt");
        });
        rotate(1);
        lab.frames();
        lab.ui(() -> {
            lab.check(deck().current()==Page.CONTROLS,"restore active controls");
            View tile=sample.desc(deck(),TileGlyph.label(sample.screen,Controls.Key.WIFI));
            lab.check(tr(sample.screen,"已开启","On").contentEquals(tile.getStateDescription()),"no stale application");
            deck().show(Page.NOTICES,false);
        });
        lab.frames();
        EditText[] old={null};
        lab.ui(() -> {
            sample.label(deck(),"回复","Reply").performClick();
            old[0]=(EditText)sample.findType(EditText.class);
            old[0].setText("synthetic");
        });
        lab.frames();
        rotate(0);
        lab.frames();
        lab.ui(() -> {
            lab.check(deck().current()==Page.NOTICES,"restore notification pane");
            lab.check(old[0].length()==0 && !old[0].isAttachedToWindow(),"detached editor cleared");
            lab.check(sample.findType(EditText.class)==null,"no reply restored without target");
            lab.check(!deck().getRootWindowInsets().isVisible(WindowInsets.Type.ime()),"IME released");
            sample.screen.finish();
        });
        lab.frames();
        sample.launch(OrderActivity.class);
        Controls.Order[] expected=new Controls.Order[3];
        lab.ui(() -> {
            expected[0]=editor().draft();
            sample.label(editor(),"编辑大卡","Edit cards").performClick();
            choose("媒体","Media"); choose("蓝牙","Bluetooth");
            expected[1]=editor().draft();
            choose("媒体","Media"); choose("音量","Volume");
            expected[2]=editor().draft();
            lab.check(!expected[0].equals(expected[1]) && !expected[1].equals(expected[2]),"two edits");
        });
        rotate(3);
        lab.ui(() -> {
            lab.check(editor().editingCards() && expected[2].equals(editor().draft()),"draft restored");
            for(int i=1;i>=0;i--) {
                sample.desc(editor(),tr(sample.screen,"撤销","Undo")).performClick();
                lab.check(expected[i].equals(editor().draft()),"retained undo "+i);
            }
            editor().abort();
        });
        lab.frames();
        lab.ui(base::finish);
        return "rotations=3 pending=cancelled editor=cleared undo=2";
    }

    String adjacent() {
        lab.ui(() -> base.startActivity(new Intent(base,PreviewActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT|Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK)));
        long end = SystemClock.uptimeMillis()+5500;
        Activity active;
        do {
            lab.frames();
            active=lab.preview();
        } while (!(active instanceof PreviewActivity && active.isInMultiWindowMode() && active.hasWindowFocus())
                && SystemClock.uptimeMillis()<end);
        if (!(active instanceof PreviewActivity)) throw new AssertionError("adjacent launch");
        sample.screen=active;
        var w=active.getWindow().getDecorView();
        String info = "split="+active.isInMultiWindowMode()+" width="+w.getWidth()+" height="+w.getHeight();
        lab.ui(() -> {
            lab.check(sample.screen.isInMultiWindowMode(),info);
            deck().show(Page.CONTROLS,false);
        });
        lab.frames();
        lab.ui(() -> {
            var light=sample.desc(deck(),TileGlyph.label(sample.screen,Controls.Key.BRIGHTNESS));
            lab.check(light.getWidth()>0 && light.getHeight()>0,"slider measured");
            sample.drag(light,.5f,.3f);
            lab.check(deck().current()==Page.CONTROLS,"split slider stays in panel");
            deck().show(Page.NOTICES,false);
        });
        lab.frames();
        lab.ui(() -> {
            lab.check(((NoticePane)sample.findType(NoticePane.class)).isShown(),"split notices");
            lab.check(deck().getHeight()>0 && deck().getWidth()<=w.getWidth(),"split bounded");
            sample.screen.finishAndRemoveTask();
        });
        lab.frames();
        lab.ui(() -> { if(lab.settings()!=null) lab.settings().finish(); });
        return info;
    }
}
