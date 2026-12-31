package io.github.chaosz.harmonysystemui.host;

import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.NoticeMetrics;
import java.util.ArrayList;

/** Size only a known 13 sp stock label. The phone branch uses 14 fp for both title and body.
 * Observe numeric measurements only. Failed fit is final for this binding (no resize loop). */
final class NoticeLabels implements AutoCloseable {
    private static final int SP=TypedValue.COMPLEX_UNIT_SP, PX=TypedValue.COMPLEX_UNIT_PX;
    private final ArrayList<Label> active=new ArrayList<>(4);
    private final Style edits = new Style();

    private static final class Label {
        final TextView view;
        final View template;
        final int lines, unit, id;
        final String field;
        final float original, target;
        boolean ours=true;

        Label(TextView view,View template,String field,int lines,int unit,float target,float original) {
            this.view=view;
            this.template=template;
            this.field=field;
            id=view.getId();
            this.lines=lines;
            this.unit=unit;
            this.target=target;
            this.original=original;
        }

        void release() {
            if (!ours) return;
            ours=false;
            if (view.getTextSize()==target && view.getTextSizeUnit()==SP) {
                view.setTextSize(unit,original);
            }
        }

        boolean fits(Object wrapper) {
            if (view.getTextSize()!=target || view.getTextSizeUnit()!=SP
                    || Names.get(wrapper,field)!=view || !NoticeTemplate.part(template,view,id)
                    || view.isTextSelectable() || view.isFocusable()
                    || view.getAutoSizeTextType()!=TextView.AUTO_SIZE_TEXT_TYPE_NONE) return false;
            if (view.isLayoutRequested() || template.isLayoutRequested()) return true;
            Layout layout=view.getLayout();
            if (layout==null || layout.getLineCount()>lines || !complete(layout)
                    || layout.getHeight()>view.getHeight()-view.getCompoundPaddingTop()-view.getCompoundPaddingBottom())
                return false;
            View child=view;
            for (int depth=0; depth<14 && child.getParent() instanceof View parent; depth++) {
                if (child.getTop()<0 || child.getBottom()>parent.getHeight()) return false;
                if (parent==template) return true;
                child=parent;
            }
            return false;
        }
    }

    private static boolean complete(Layout layout) {
        for (int i=0; i<layout.getLineCount(); i++) if (layout.getEllipsisCount(i)>0) return false;
        return layout.getLineCount()>0;
    }

    private static int room(TextView label) {
        int available=label.getWidth();
        // The title of a contracted standard template is wrap_content and alone on its line.
        if (label.getLayoutParams().width==ViewGroup.LayoutParams.WRAP_CONTENT
                && label.getParent() instanceof LinearLayout line && line.getOrientation()==LinearLayout.HORIZONTAL
                && line.getChildCount()<=4) {
            boolean alone=true;
            for (int i=0; i<line.getChildCount(); i++) {
                View v=line.getChildAt(i);
                if (label!=v && v.getVisibility()!=View.GONE) alone=false;
            }
            if (alone && label.getLayoutParams() instanceof ViewGroup.MarginLayoutParams m)
                available=line.getWidth()-line.getPaddingLeft()-line.getPaddingRight()-m.leftMargin-m.rightMargin;
        }
        return available-label.getCompoundPaddingLeft()-label.getCompoundPaddingRight();
    }

    void add(View template, Object wrapper, String field, int id, int limit) {
        Object candidate = Names.get(wrapper,field);
        if (!(candidate instanceof TextView view) || !NoticeTemplate.part(template,view,id)
                || view.getClass()!=TextView.class && !NoticeRow.is(view,"com.android.internal.widget.ImageFloatingTextView")
                || view.isTextSelectable() || view.isFocusable() || view.isLayoutRequested()
                || view.getLayoutParams().height!=ViewGroup.LayoutParams.WRAP_CONTENT
                || view.getAutoSizeTextType()!=TextView.AUTO_SIZE_TEXT_TYPE_NONE) return;
        int unit=view.getTextSizeUnit();
        if (unit!=PX && unit!=SP) return;
        var resources=view.getResources();
        var dm=resources.getDisplayMetrics();
        float old=view.getTextSize();
        float host=TypedValue.applyDimension(SP,NoticeMetrics.HOST_TEXT,dm);
        float target=TypedValue.applyDimension(SP,NoticeMetrics.TEXT,dm);
        if (!NoticeMetrics.canGrow(old,host,target,resources.getConfiguration().fontScale)) return;
        float original = old;
        if (unit==SP) {
            original = NoticeMetrics.HOST_TEXT;
            if (old!=host) {
                // XML can quantize 13 sp to whole pixels. Accept that exact conversion only
                // when the original size AND its SP unit can be restored without rounding drift.
                if (old!=Math.round(host) || android.os.Build.VERSION.SDK_INT < 34) return;
                original = TypedValue.deriveDimension(SP,old,dm);
                if (TypedValue.applyDimension(SP,original,dm)!=old) return;
            }
        }
        Layout layout=view.getLayout();
        if (layout==null || layout.getLineCount()>limit || !complete(layout)) return;
        int available=room(view);
        for (int i=0; i<layout.getLineCount(); i++)
            if (!NoticeMetrics.space(layout.getLineWidth(i),available,old,target)) return;
        var label=new Label(view,template,field,layout.getLineCount(),unit,target,original);
        active.add(label);
        edits.restore(label::release);
        view.setTextSize(SP,NoticeMetrics.TEXT);
    }

    void verify(Object wrapper) {
        for (int i=active.size()-1; i>=0; i--) {
            Label label=active.get(i);
            if (!label.fits(wrapper)) {
                active.remove(i);
                label.release();
            }
        }
    }

    @Override public void close() { active.clear(); edits.close(); }
}
