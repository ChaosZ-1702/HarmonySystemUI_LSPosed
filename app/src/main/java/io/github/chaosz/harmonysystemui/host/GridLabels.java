package io.github.chaosz.harmonysystemui.host;

import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Do not read, copy or replace a tile's label, policy icon or accessibility description. */
final class GridLabels {
    private GridLabels() {}

    static void apply(Style lease,View face,View item) {
        boolean small=GridProjection.hasSize(item,0);
        if (small) {
            wrap(lease,Names.get(face,"mLabel"),12,2);
        } else {
            wrap(lease,Names.get(face,"mNormalTextView"),14,2);
            wrap(lease,Names.get(face,"mLargeTextView"),14,2);
        }
    }

    private static void wrap(Style lease,Object candidate,int sp,int lines) {
        if (!(candidate instanceof TextView v) || v.getMaxLines()<1 || v.getMinLines()<0) return;
        int before=v.getMaxLines(), minimum=v.getMinLines();
        float px=v.getTextSize();
        var trim=v.getEllipsize();
        boolean single=v.isSingleLine();
        var transform=v.getTransformationMethod();
        float size=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,sp,v.getResources().getDisplayMetrics());
        lease.restore(() -> {
            if (v.getTextSize()==size) v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px);
            if (v.getEllipsize()==TextUtils.TruncateAt.END) v.setEllipsize(trim);
            if (v.getMaxLines()!=lines) return;
            if (single) {
                v.setSingleLine(true);
                v.setTransformationMethod(transform);
                v.setMinLines(minimum);
            }
            v.setMaxLines(before);
        });
        if (single) v.setSingleLine(false);
        v.setMaxLines(lines);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);
    }
}
