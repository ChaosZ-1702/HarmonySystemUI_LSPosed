package io.github.chaosz.harmonysystemui.host;

import android.graphics.Rect;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import io.github.chaosz.harmonysystemui.core.StatusRules;
import io.github.chaosz.harmonysystemui.core.StatusRules.*;
import io.github.chaosz.harmonysystemui.ui.StatusPainter;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import static io.github.chaosz.harmonysystemui.host.OverlaySlot.visible;

/** One phone-layout pass over the settled SystemUI tree. Reserve foreign pixels before
 * placing any of ours. Native views still own state, hit testing and accessibility. */
final class StatusStrip implements AutoCloseable {
    private record Icon(View target, BarBinding.Picture key, float localWidth,
                        OverlaySlot.Renderer local, Slot kind, int index) {}
    private final ViewGroup bar;
    private final android.view.accessibility.AccessibilityManager accessibility;
    private final Rect visibleRect=new Rect();
    private final SlotPool pool;
    private final StatusPainter painter;
    private final BarBudget budget;
    private final BarPlacement clock = new BarPlacement(), carrier = new BarPlacement(),
            apps = new BarPlacement();
    private final IdentityHashMap<View, Icon> claims = new IdentityHashMap<>();
    private final ArrayList<Icon> icons = new ArrayList<>();
    private final ArrayList<Fixed> fixed = new ArrayList<>();
    private final ArrayList<Mark> marks = new ArrayList<>();
    private final int[] xy = new int[2];
    private float density;
    private int origin, visits;
    private boolean rtl, enabled;
    private View time, operator, band;
    private BarBudget.Shelf shelf;
    private Battery battery;
    private Signal signal;
    private Wifi wifi;
    private Frame frame;
    private Content content;
    private Rails rails;
    private Plan plan;

    StatusStrip(ViewGroup root, SlotPool pool, StatusPainter painter, BarBudget budget) {
        bar = root;
        accessibility=root.getContext().getSystemService(android.view.accessibility.AccessibilityManager.class);
        this.pool = pool;
        this.painter = painter;
        this.budget = budget;
    }

    Plan positions() { return plan; }

    void begin(View zone, float scale, boolean reverse, boolean uniform) {
        density = scale;
        rtl = reverse;
        band = zone;
        // A whole-window animation, independently tinted display regions or an unmeasured
        // container can never serve as a single coordinate system.
        enabled = uniform && (accessibility==null || !accessibility.isTouchExplorationEnabled())
                && bar.getWidth() >= 160*density && bar.getHeight() >= 16*density
                && bar.getHeight() <= 120*density && stable(bar) && bar.getTransitionAlpha()==1;
        signal = null;
        wifi = null;
        battery = null;
        marks.clear();
        claims.clear();
        icons.clear();
    }

    private static boolean stable(View view) {
        return visible(view) && view.getScaleX()==1 && view.getScaleY()==1
                && view.getRotation()==0 && view.getRotationX()==0 && view.getRotationY()==0
                && view.getAnimation()==null && view.getClipBounds()==null;
    }

    /** A positioned glyph cannot steal a separate interactive target or escape a clipping
     * animation. Unknown, composite or actionable slots stay where the host put them. */
    private boolean movable(View v) {
        if (!enabled || !stable(v) || v.isClickable() || v.isLongClickable() || v.isFocusable()
                || !(v.getParent() instanceof ViewGroup parent) || !pool.slot(v).stable(v,parent)) return false;
        for (View p=parent;p!=bar;) {
            if (!stable(p) || p.getTransitionAlpha()!=1 || p.getTranslationX()!=0 || p.getTranslationY()!=0
                    || p.getScrollX()!=0 || !(p.getParent() instanceof View next)) return false;
            p=next;
        }
        return v.getTranslationX()==0 && v.getTranslationY()==0 && v.getGlobalVisibleRect(visibleRect)
                && visibleRect.width()==v.getWidth() && visibleRect.height()==v.getHeight();
    }

    void offer(View v, BarBinding.Picture key, float w, OverlaySlot.Renderer local) {
        Object model = key.item();
        Slot slot = null;
        int index = 0;
        if (movable(v)) {
            if (model instanceof Battery b && key.flags()!=2 && battery==null && b.width()==w) {
                battery=b;
                slot=Slot.BATTERY;
            } else if (model instanceof Signal s && signal==null) {
                signal=s;
                slot=Slot.SIGNAL;
            } else if (model instanceof Wifi f && (key.flags()==0 && wifi==null || key.flags()==1 && wifi!=null)) {
                if (key.flags()==0) wifi=f;
                slot=Slot.WIFI;
            } else if (model instanceof Mark m) {
                if ((m==Mark.NO_SIM || m==Mark.AIRPLANE) && signal==null) {
                    slot=Slot.SIGNAL;
                    signal=new Signal(null,null,m==Mark.NO_SIM,m==Mark.AIRPLANE,false);
                } else if (m!=Mark.LOCATION && m!=Mark.VPN && m!=Mark.PRIVACY && m!=Mark.OVERFLOW
                        && m!=Mark.NO_SIM && m!=Mark.AIRPLANE && !marks.contains(m)) {
                    slot=Slot.MARK;
                    marks.add(m);
                    index=m.ordinal();
                }
            }
        }
        if (slot==null) {
            if (model instanceof Wifi && key.flags()==1 && wifi!=null) enabled=false;
            if (w>0) pool.draw(v,key,w,16,local);
            return;
        }
        Icon icon=new Icon(v,key,w,local,slot,index);
        claims.put(v,icon);
        icons.add(icon);
    }

    private void reserve(Slot kind, int left, int right) {
        left=Math.max(0,left);
        right=Math.min(bar.getWidth(),right);
        if (right>left) fixed.add(new Fixed(kind,left/density,right/density));
    }

    /** Only the verified status strip is walked. Do not descend into any app notification.
     * Unrecognized glyphs, badges and privacy indicators are exclusion zones. */
    private boolean boundaries(View v, int depth) {
        if (v==time || v==operator || claims.containsKey(v) || shelf!=null && v==shelf.area()) return true;
        if (v.getVisibility()!=View.VISIBLE || v.getWidth()==0 || v.getHeight()==0 || v.getAlpha()==0) return true;
        if (++visits>192 || depth>16 || !stable(v)) return false;
        int id=v.getId();
        if (id>0 && (id==Names.id(bar,"privacy_dot") || id==Names.id(bar,"privacy_chip"))) {
            v.getLocationInWindow(xy);
            reserve(Slot.PRIVACY,xy[0]-origin,xy[0]-origin+v.getWidth());
            return true;
        }
        if (v instanceof ViewGroup group && group.getChildCount()>0 && v.getBackground()==null
                && v.getForeground()==null && !v.isClickable() && !v.isFocusable()) {
            for (int i=0;i<group.getChildCount();i++) if (!boundaries(group.getChildAt(i),depth+1)) return false;
            return true;
        }
        // Do not allow a clickable ancestor to mask a claimed subtree.
        if (v instanceof ViewGroup group && group.getChildCount()>0) {
            for (Icon icon:icons) {
                for (View p=icon.target; p!=bar && p.getParent() instanceof View next;p=next)
                    if (next==v) return false;
            }
        }
        if (v.getClass()==View.class && v.getBackground()==null && v.getForeground()==null
                && !v.isClickable()) return true;
        v.getLocationInWindow(xy);
        reserve(Slot.MARK,xy[0]-origin,xy[0]-origin+v.getWidth());
        return true;
    }

    private View shelfTarget() {
        if (shelf==null) return null;
        View area=shelf.area();
        if (!(band instanceof ViewGroup zone) || area.getParent()!=zone || zone.getParent()!=bar
                || zone.isClickable() || zone.getBackground()!=null || zone.getForeground()!=null) return area;
        for (int i=0;i<zone.getChildCount();i++) {
            View child=zone.getChildAt(i);
            if (child!=area && child.getVisibility()==View.VISIBLE && child.getWidth()>0) return area;
        }
        return zone;
    }

    private boolean position(CapsuleBoundary capsule, boolean locked) {
        if (!enabled) return false;
        View t=(View)Names.get(bar,"mClockArea"), op=(View)Names.get(bar,"mOperatorNameArea");
        time=visible(t)?t:null;
        operator=visible(op)?op:null;
        shelf=BarBudget.shelf(band);
        View lane=shelfTarget();
        if (!clock.available(time) || !carrier.available(operator) || !apps.available(lane))
            return false;
        fixed.clear();
        visits=0;
        bar.getLocationInWindow(xy);
        origin=xy[0];
        int y=xy[1], w=bar.getWidth(), h=bar.getHeight();
        WindowInsets wi=bar.getRootWindowInsets();
        DisplayCutout cut=wi==null?null:wi.getDisplayCutout();
        int a=0,b=0;
        int left=bar.getPaddingLeft(), right=bar.getPaddingRight();
        if (cut!=null) {
            left=Math.max(left,cut.getSafeInsetLeft()-origin);
            right=Math.max(right,cut.getSafeInsetRight()-(bar.getRootView().getWidth()-origin-w));
            Rect hole=cut.getBoundingRectTop();
            if (hole.bottom>y && hole.top<y+h && hole.right>origin && hole.left<origin+w) {
                a=Math.max(0,hole.left-origin);
                b=Math.min(w,hole.right-origin);
            }
        }
        if (capsule.end()>capsule.start()) {
            reserve(Slot.CAPSULE,capsule.start(),capsule.end());
            a=a==b ? capsule.start() : Math.min(a,capsule.start());
            b=Math.max(b,capsule.end());
        }
        for (int i=0;i<bar.getChildCount();i++) if (!boundaries(bar.getChildAt(i),1)) return false;
        int lo=0,hi=0,count=0,step=0,max=0;
        if (shelf!=null && shelf.icons().getChildCount()>0) {
            View area=shelf.area(), child=shelf.icons();
            int x=BarPlacement.origin(area,bar);
            if (lane==band) {
                if (x==Integer.MIN_VALUE || area.getTranslationX()!=0) return false;
                x-=Math.round(band.getTranslationX());
            }
            if (x<0 || x>=w) return false;
            lo=x+area.getPaddingLeft()+child.getPaddingLeft();
            hi=Math.min(w,x+area.getWidth()-area.getPaddingRight()-child.getPaddingRight());
            if (lo>=hi) return false;
            count=shelf.icons().getChildCount();
            step=shelf.step();
            max=shelf.maximum();
        }
        Frame nextFrame=new Frame(w/density,h/density,density,left/density,right/density,
                a/density,b/density,rtl,locked,false);
        Content nextContent=new Content(clock.width(time)/density,carrier.width(operator)/density,
                0,count,false,marks,signal,wifi,battery);
        Rails nextRails=new Rails(fixed,lo/density,hi/density,step/density,max,lane!=null && lane==band);
        Plan next=nextFrame.equals(frame) && nextContent.equals(content) && nextRails.equals(rails)
                ? plan : StatusRules.layout(nextFrame,nextContent,nextRails);
        if (!canPosition(time,next.first(Slot.CLOCK)) || !canPosition(operator,next.first(Slot.OPERATOR)))
            return false;
        for (Icon i:icons) {
            Box box=find(next,i);
            if (box==null || !box.visible()) {
                // Never suppress a real link state, battery, privacy indicator or user action.
                if (i.kind!=Slot.MARK) return false;
            } else if (box.left(density)<0 || box.right(density)>w) return false;
        }
        int cells=0, areaX=0;
        if (count>0) {
            Box dot=next.first(Slot.MORE);
            cells=next.shown()+(dot!=null && dot.visible()?1:0);
            if (cells==0) {
                if (!budget.canHide(shelf)) return false;
            } else {
                Box first=next.shown()==0 ? dot : next.first(Slot.APP);
                int center=Math.round((first.x()+first.w()/2)*density);
                int begin=rtl? center+(step/2)-cells*step : center-step/2;
                if (begin<0 || begin+cells*step>w || cells*step>hi-lo+1
                        || lane!=band && (begin<lo-1 || begin+cells*step>hi+1)) return false;
                areaX=BarPlacement.origin(lane,bar)+(rtl ? begin+cells*step-hi : begin-lo);
            }
        }
        // All bounds have been approved. If painting fails the owner closes every lease
        // in this traversal before the frame is submitted.
        for (Icon i:icons) paint(i,find(next,i),next.mobile());
        align(clock,time,next.first(Slot.CLOCK),false);
        align(carrier,operator,next.first(Slot.OPERATOR),true);
        if (cells>0) apps.position(lane,bar,areaX,lane.getWidth(),false);
        else apps.close();
        if (count>0 && cells==0) budget.hide(shelf);
        else budget.apply(shelf,cells);
        frame=nextFrame;
        content=nextContent;
        rails=nextRails;
        plan=next;
        return true;
    }

    private Box find(Plan next, Icon icon) {
        for (Box box:next.boxes()) if (box.slot()==icon.kind && box.index()==icon.index) return box;
        return null;
    }

    private void paint(Icon i, Box box, Mobile mobile) {
        OverlaySlot slot=pool.slot(i.target);
        if (box==null || !box.visible()) { slot.omit(i.target); return; }
        BarBinding.Picture key=i.key;
        OverlaySlot.Renderer draw=i.local;
        if (key.item() instanceof Signal s) {
            int ink=key.color();
            key=new BarBinding.Picture(s,ink,rtl,mobile.mode().ordinal());
            draw=c -> painter.network(c,s,mobile,ink,rtl);
        }
        int x=box.left(density), y=Math.round(box.y()*density);
        slot.show(i.target,key,box.w(),box.h(),draw,bar,x,y,
                box.right(density)-x,Math.round((box.y()+box.h())*density)-y);
        if (!slot.covers(i.target)) throw new IllegalStateException("unstable status slot");
    }

    private boolean canPosition(View v, Box b) {
        return v==null || b!=null && b.visible() &&
                BarPlacement.fits(v,bar,b.left(density),b.right(density));
    }

    private void align(BarPlacement lease, View v, Box b, boolean constrain) {
        if (v==null) lease.close();
        else lease.position(v,bar,b.left(density),b.right(density)-b.left(density),constrain);
    }

    boolean finish(CapsuleBoundary capsule, boolean locked) {
        boolean placed=position(capsule,locked);
        if (!placed) {
            release();
            for (Icon i:icons) if (i.localWidth>0) pool.draw(i.target,i.key,i.localWidth,16,i.local);
        }
        claims.clear();
        icons.clear();
        time=operator=band=null;
        shelf=null;
        return placed;
    }

    private void release() {
        plan=null;
        frame=null;
        content=null;
        rails=null;
        try { apps.close(); }
        finally { try { clock.close(); } finally { carrier.close(); } }
    }

    @Override public void close() {
        claims.clear();
        icons.clear();
        time=operator=band=null;
        shelf=null;
        release();
    }
}
