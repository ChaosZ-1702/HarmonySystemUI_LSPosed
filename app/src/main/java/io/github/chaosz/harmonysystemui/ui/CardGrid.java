package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import io.github.chaosz.harmonysystemui.core.Controls.CardSlot;
import java.util.Arrays;
import java.util.List;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** Two half-width columns. Keep the first two rows as tall as a combined card and its label. */
final class CardGrid extends ViewGroup {
    private final List<CardSlot> slots;
    private final int[] rows;
    private final int space;
    private boolean single;

    CardGrid(Context c, List<CardSlot> slots) {
        super(c);
        this.slots = slots;
        this.rows = new int[slots.size()+1];
        this.space = dp(c,16);
    }

    private int row(int i) { return single ? i : slots.get(i).row(); }
    private int span(int i) { return single ? 1 : slots.get(i).rows(); }
    private int column(int i) { return single ? 0 : slots.get(i).column(); }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        // All three transport buttons need 48dp, including in a split or zoomed viewport.
        single = PanelUi.reflow(getContext()) || width < 6*dp(getContext(),48) + space;
        int cell = single ? width : Math.max(1,(width-space)/2);
        int spec = MeasureSpec.makeMeasureSpec(cell, MeasureSpec.EXACTLY);
        Arrays.fill(rows,0);
        int total = 0;
        for (int i=0;i<getChildCount();i++) {
            View v = getChildAt(i);
            int r = row(i);
            int n = span(i);
            v.measure(spec,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            int needed = (v.getMeasuredHeight()-(n-1)*space+n-1)/n;
            for (int j=0;j<n;j++) rows[r+j]=Math.max(rows[r+j],Math.max(dp(getContext(),64),needed));
            total = Math.max(total,r+n);
        }
        int height = 0;
        for (int i=0;i<total;i++) height += rows[i] + (i==0?0:space);
        for (int i=0;i<getChildCount();i++) {
            int r = row(i);
            getChildAt(i).measure(spec,MeasureSpec.makeMeasureSpec(rows[r] +
                    (span(i)==2 ? rows[r+1]+space : 0),MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(width,resolveSize(height,h));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i=0;i<getChildCount();i++) {
            View item=getChildAt(i);
            int top=0;
            for (int j=0;j<row(i);j++) top += rows[j]+space;
            int left = column(i)*(item.getMeasuredWidth()+space);
            if (getLayoutDirection()==LAYOUT_DIRECTION_RTL) left=getWidth()-item.getMeasuredWidth()-left;
            item.layout(left,top,left+item.getMeasuredWidth(),top+item.getMeasuredHeight());
        }
    }
}
