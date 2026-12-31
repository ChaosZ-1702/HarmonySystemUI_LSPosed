package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.controllercenter.views.TileGridItemContainer;
import com.android.systemui.qs.tileimpl.QSTileImpl$AnimationIcon;
import com.android.systemui.qs.tileimpl.QSTileImpl$ResourceIcon;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Controls.State;
import io.github.chaosz.harmonysystemui.core.TileResources;
import static com.android.systemui.DrawingCatalog.id;

/** Use a real attached ImageView. A matching integer alone is never confirmation. */
final class ReceiptLab {
    private final Activity activity;
    private final LabRunner lab;
    private TileGridItemContainer.Face face;
    private TileGridItemContainer.State model;
    private final int tag = id("qs_icon_tag");
    private TileIcon icon;

    ReceiptLab(Activity activity, LabRunner lab) { this.activity = activity; this.lab = lab; }

    void run() {
        lab.ui(() -> {
            var item = new TileGridItemContainer(activity,"wifi",0,0);
            face = item.tileView;
            face.mBigActiveBg = new View(activity);
            face.addView(face.mBigActiveBg,0,new FrameLayout.LayoutParams(-1,-1));
            model = face.report(2);
            var host = new FrameLayout(activity);
            host.addView(item,220,220);
            activity.setContentView(host);
        });
        lab.frames();
        lab.ui(() -> {
            int branches = 0;
            for (Key key : Key.values()) {
                model.spec = key.spec();
                icon = new TileIcon(face,key,face.mActiveBg,face.mBigActiveBg);
                for (boolean on : new boolean[]{false,true}) {
                    var asset = TileResources.forState(key,on);
                    face.report(on ? 2 : 1);
                    if (asset == null) {
                        check(on,false,key+" native");
                        continue;
                    }
                    branches++;
                    check(on,true,key+" settled");
                    Object actual = model.icon;
                    model.iconSupplier = new Object();
                    check(on,false,key+" external supplier");
                    model.iconSupplier = null;
                    check(on,true,key+" recover supplier");
                    model.icon = new Object();
                    check(on,false,key+" request mismatch");
                    model.icon = actual;
                    bind(new Object());
                    check(on,false,key+" icon mismatch");
                    bind(new QSTileImpl$ResourceIcon(android.R.drawable.ic_delete));
                    check(on,false,key+" outside host");
                    bind(new QSTileImpl$ResourceIcon(0));
                    check(on,false,key+" missing id");
                    bind(new QSTileImpl$ResourceIcon(id("ic_wifi_tile_process")));
                    check(on,false,key+" progress even if transient flag is false");
                    bind(new QSTileImpl$ResourceIcon(id("ic_wifi_tile_disable")));
                    check(on,false,key+" unavailable");
                    bind(new QSTileImpl$AnimationIcon(id("other"),id(asset.still())));
                    check(on,false,key+" unmatched animation");
                    if (asset.motion() != null) {
                        Object transition = new QSTileImpl$AnimationIcon(id(asset.motion()),id(asset.still()));
                        bind(transition);
                        check(on,true,key+" equal animation and static resource");
                        model.icon = transition;
                        face.mIcon.stateRecord.inAnim = true;
                        check(on,false,key+" playing");
                        face.mIcon.stateRecord.inAnim = false;
                        check(on,true,key+" end");
                        bind(actual);
                        check(on,true,key+" same resource still");
                        var opposite = TileResources.forState(key,!on);
                        bind(new QSTileImpl$ResourceIcon(id(opposite.still())));
                        check(on,false,key+" feedback reversal");
                    }
                    bind(actual);
                    model.icon = actual;
                    face.mActiveBg.setAlpha(.25f);
                    check(on,false,key+" fading background");
                    face.mActiveBg.setAlpha(0);
                    check(on,true,key+" release");
                    icon.close();
                    lab.check(face.mIcon.mIcon.getImageAlpha()==255,key+" release all");
                }
                icon.close();
            }
            lab.check(branches==30,"all stationary action and switch states");
        });
    }

    private void bind(Object v) { face.mIcon.mIcon.setTag(tag,v); }

    private void check(boolean on, boolean decorated, String name) {
        State requested = on ? State.ON : State.OFF;
        State result = icon.apply(requested,model);
        lab.check(result == (decorated ? requested : State.NATIVE)
                && face.mIcon.mIcon.getImageAlpha()==(decorated ? 0 : 255), name);
    }
}
