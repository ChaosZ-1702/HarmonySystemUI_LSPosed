package io.github.chaosz.harmonysystemui.host;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import com.android.systemui.controllercenter.HnControlCenterContainer;
import com.android.systemui.controllercenter.HnControlCenterContainer$editStateListener$1;
import com.android.systemui.controllercenter.repository.EditState;
import com.android.systemui.controllercenter.views.*;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.qs.HnPluginFragment;
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.*;
import java.util.*;

final class ProjectionLab {
    private final Activity a;
    private final LabRunner lab;
    private HnControlCenterContainer grid;
    private HnPluginFragment plugin;
    private HnPluginFragment.Model repo;
    private GridBinding binding;
    private GridTilesResult nativePage;
    private final List<TileGridItemContainer> originals=new ArrayList<>();
    private TileGridItemContainer wifi,removed,vendor,location;
    private Order reloaded;
    private boolean rtl;

    ProjectionLab(Activity activity,LabRunner lab) { a=activity; this.lab=lab; }

    private TileGridItemContainer original(String spec) {
        var view=new TileGridItemContainer(a,spec,0,originals.size());
        QSTile tile=new QSTile(spec);
        view.tileViewModel=new TileViewModel(tile,view.spec,a);
        repo.borrowed.put(spec,tile);
        grid.addView(view);
        originals.add(view);
        return view;
    }

    private void setup(boolean reverse) {
        rtl=reverse;
        grid=new HnControlCenterContainer(a);
        plugin=new HnPluginFragment();
        plugin.controlCenterContainer=grid;
        grid.setLayoutDirection(reverse ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        grid.mTileChangedListener=new HnPluginFragment.Listener(plugin);
        repo=grid.qsPanelViewModel=new HnPluginFragment.Model(a);
        repo.denied.add("data");
        repo.unsupported.add("hishare");
        repo.borrowed.put("hotspot",new QSTile("hotspot"));
        repo.borrowed.get("hotspot").available=false;
        originals.clear();
        removed=original("sound");
        vendor=original("vendor-only");
        wifi=original("wifi");
        location=original("location");
        location.tileView.mLabel.setSingleLine(true);
        location.tileView.mLabel.setLayoutParams(new FrameLayout.LayoutParams(-1,-2));
        location.tileView.mLabel.setText("地理位置和权限");
        ArrayList<HnTileGridItem> source=new ArrayList<>();
        for (int i=0;i<originals.size();i++) source.add(new HnTileGridItem(originals.get(i),0,i));
        grid.gridTilesResult=plugin.gridTilesResult=nativePage=new GridTilesResult(1,4,List.copyOf(source));
        var edit=new Edit(Controls.DEFAULT);
        edit.remove(Key.RING);
        edit.add(Key.NFC);
        edit.add(Key.TIMER);
        edit.startDrag();
        edit.move(Key.NFC,0);
        edit.endDrag(true);
        reloaded=Order.read(edit.value().encode());
        binding=new GridBinding(grid,reloaded);
    }

    private HnTileGridItem find(String spec) {
        for (var n:grid.gridTilesResult.tiles())
            if (n.gridItemContainer().spec.baseKey().equals(spec)) return n;
        return null;
    }

    private void frame() { lab.frames(); lab.ui(binding::update); }

    private void inspect() {
        lab.check(plugin.gridTilesResult==nativePage && nativePage.tiles().size()==4,"fragment untouched");
        lab.check(grid.publishes==1 && grid.gridTilesResult.totalRow()>3,"one new scroll extent");
        lab.check(find("sound")==null && removed.getParent()==null && removed.cleanups==0,"actual removal");
        lab.check(find("vendor-only").gridItemContainer()==vendor,"platform-only control retained");
        lab.check(find("data")==null && find("recorder")==null && find("hishare")==null
                && find("hotspot")==null,"user, region, factory and controller gates");
        lab.check(repo.created.stream().noneMatch(t->t.id.startsWith("custom(")),"app service never started");
        var video=find("hncard(media)");
        lab.check(video!=null && video.row()==0 && video.col()==0
                && GridProjection.hasSize(video.gridItemContainer(),4),"two by two media");
        for (String name: List.of("hncard(brightness)","hncard(volume)")) {
            var slider=find(name);
            lab.check(slider!=null && GridProjection.hasSize(slider.gridItemContainer(),3),"physical slider travel");
        }
        var wide=find("wifi").gridItemContainer();
        lab.check(wide!=wifi && wide.tileViewModel.tile()==wifi.tileViewModel.tile()
                && wide.getWidth()==grid.mUnitWidth*2+grid.mMarginBetweenCol,"same endpoint, new face");
        lab.check(grid.getChildCount()==grid.gridTilesResult.tiles().size(),"no stale host children");
        int end=0;
        for (var n:grid.gridTilesResult.tiles()) {
            var v=n.gridItemContainer();
            lab.check(v.gridRow==n.row() && v.gridCol==n.col(),"a11y coordinates");
            int x=n.col()*(grid.mUnitWidth+grid.mMarginBetweenCol);
            lab.check((rtl?grid.getWidth()-v.getRight():v.getLeft())==x,"host hit map "+v.spec.baseKey());
            if (v.span.rowSpan()>1 || v.span.colSpan()>1) end=Math.max(end,n.row()+v.span.rowSpan());
            for (var other:grid.gridTilesResult.tiles()) {
                if (n==other) continue;
                var k=other.gridItemContainer();
                lab.check(v.getBottom()<=k.getTop() || v.getTop()>=k.getBottom()
                        || v.getRight()<=k.getLeft() || v.getLeft()>=k.getRight(),"no hit overlap");
            }
        }
        var selected=find("nfc");
        lab.check(selected.row()==end && selected.col()==0,"reloaded cross-row edit controls visible set");
        var nfc=selected.gridItemContainer();
        long now=SystemClock.uptimeMillis();
        for (int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
            MotionEvent event=MotionEvent.obtain(now,now+action*20,action,
                    nfc.getLeft()+nfc.getWidth()/2f,nfc.getTop()+nfc.getHeight()/2f,0);
            try { lab.check(grid.dispatchTouchEvent(event),"native tap accepted"); }
            finally { event.recycle(); }
        }
        lab.check(nfc.tileView.performLongClick() && nfc.tileViewModel.tile().longClicks==1,"native detail only");
        var label=location.tileView.mLabel;
        lab.check(!label.isSingleLine() && label.getMaxLines()==2 && label.getLineCount()==2,"real label wraps");
    }

    private void restored() {
        lab.check(grid.gridTilesResult.tiles().equals(nativePage.tiles()) && plugin.gridTilesResult==nativePage,
                "original order and model");
        lab.check(grid.getChildCount()==4 && grid.mUnitWidth==176 && grid.mMarginBetweenCol==20
                && grid.mUnitHeightWidthLabel==260 && grid.mMarginBetweenRowWidthLabel==14,"dimensions returned");
        for (int i=0;i<4;i++) {
            var v=originals.get(i);
            lab.check(grid.getChildAt(i)==v && v.cleanups==0 && v.gridRow==0 && v.gridCol==i,"borrowed identity");
        }
        lab.check(location.tileView.mLabel.isSingleLine(),"original label");
        for (var v:plugin.qsPlacementEx.built) lab.check(v.getParent()==null && v.cleanups==1,"temporary view released");
        for (var endpoint:repo.created) lab.check(endpoint.disposed==1,"owned endpoint released");
        for (var endpoint:repo.borrowed.values()) lab.check(endpoint.disposed==0,"host endpoint retained");
    }

    void run() {
        for (boolean reverse:new boolean[]{false,true}) {
            lab.ui(() -> {
                setup(reverse);
                FrameLayout holder=new FrameLayout(a);
                holder.addView(grid,764,-2);
                a.setContentView(holder);
            });
            lab.frames();
            lab.ui(() -> {
                grid.mQsExpansion=.5f;
                binding.update();
                lab.check(grid.publishes==0 && grid.getChildCount()==4,"wait for expansion");
                grid.mQsExpansion=1f;
            });
            frame();
            lab.ui(() -> lab.check(find("nfc")!=null && find("nfc").gridItemContainer().getWidth()>0,
                    "first publication has physical hit bounds"));
            frame(); frame();
            lab.ui(this::inspect);
            lab.frames();
            lab.ui(() -> {
                lab.check(find("nfc").gridItemContainer().tileViewModel.tile().clicks==1,"one native action");
                if (reverse) {
                    repo.mCurrentUser++;
                    binding.update();
                } else {
                    var value=grid.gridTilesResult;
                    lab.check(binding.releaseForHost(value)==nativePage,"label refresh cannot republish overlay");
                }
                binding.close(); binding.close();
                restored();
            });
        }
        for (int step=0;step<4;step++) {
            final int scenario=step;
            lab.ui(() -> {
                setup(false);
                FrameLayout holder=new FrameLayout(a);
                holder.addView(grid,764,-2);
                a.setContentView(holder);
                if (scenario==0) grid.failOnce=true;
                if (scenario==1) plugin.qsPlacementEx.reject="nfc";
                if (scenario==2) repo.mode=HnPluginFragment.Mode.EDU;
                if (scenario==3) plugin.mIsListening=false;
            });
            lab.frames();
            lab.ui(() -> {
                boolean failed=false;
                try { binding.update(); }
                catch (IllegalStateException expected) { failed=true; }
                lab.check(failed==(scenario<2),"guarded failure "+scenario);
                binding.close();
                restored();
            });
        }
        lab.ui(this::pencil);
    }

    void framework(FrameworkLab hook) {
        lab.ui(() -> {
            setup(false);
            a.addContentView(grid,new FrameLayout.LayoutParams(764,-2));
            hook.invokeWith(grid,"onAttachedToWindow",args -> null);
        });
        lab.frames(); lab.frames();
        lab.ui(() -> {
            lab.check(grid.publishes==1 && find("flashlight")!=null,"framework mounted edited grid");
            hook.invokeWith(grid,"updateGridResult",args -> {
                lab.check(args[0]==nativePage,"republish receives native page");
                grid.updateGridResult((GridTilesResult)args[0]);
                return null;
            },grid.gridTilesResult);
            restored();
        });
        lab.frames(); lab.frames();
        lab.ui(() -> {
            lab.check(grid.getChildCount()>4,"republished");
            var listener=new HnControlCenterContainer$editStateListener$1(grid);
            hook.invokeWith(listener,"onStateChanged",args -> {
                restored();
                listener.onStateChanged((EditState)args[0]);
                return null;
            },EditState.EDIT_LEVEL_1);
        });
        lab.frames();
        lab.ui(() -> {
            restored();
            ((ViewGroup)grid.getParent()).removeView(grid);
        });
    }

    public static final class Header extends FrameLayout {
        public final View mEditButton;
        public boolean isEditAllowed=true,locked,tracking;
        public Header mPanelViewControllerEx=this,mActivityStarter=this;
        int launches, taps;
        Intent last;
        Header(Activity a) {
            super(a);
            addView(mEditButton=new View(a),120,120);
            mEditButton.setOnClickListener(v->taps++);
        }
        public boolean isUnAvailableState() { return locked; }
        public boolean isPanelTracking() { return tracking; }
        public boolean isSwiping() { return false; }
        public boolean isSubPanelShow() { return false; }
        public void startActivity(Intent intent,boolean dismiss) { if (dismiss) { launches++; last=intent; } }
    }

    private void pencil() {
        Header h=new Header(a);
        a.setContentView(h);
        Style s=new Style();
        ControlEditorLink.attach(s,h);
        View pen=h.mEditButton;
        lab.check(pen.performClick() && h.taps==1,"ordinary system editor");
        h.locked=true;
        pen.performLongClick();
        h.locked=false; h.tracking=true;
        pen.performLongClick();
        h.tracking=false; h.isEditAllowed=false;
        pen.performLongClick();
        lab.check(h.launches==0,"locked, tracking, policy");
        h.isEditAllowed=true;
        lab.check(pen.performLongClick() && h.launches==1 && h.last.getExtras()==null
                && h.last.getComponent().getClassName().equals(a.getClass().getName())
                && Controls.EDIT_ACTION.equals(h.last.getAction()),"explicit editor, no data");
        s.close();
        lab.check(!pen.hasOnLongClickListeners() && !pen.isLongClickable() && pen.getStateDescription()==null,
                "pen returned");
    }
}
