package com.android.systemui.statusbar.notification.stack;

import android.content.Context;
import android.widget.FrameLayout;
import android.widget.TextView;

public final class SectionHeaderView extends FrameLayout {
    public TextView mLabelView, mExpandView;
    public SectionHeaderView(Context c) {
        super(c);
        addView(mLabelView = new TextView(c));
        addView(mExpandView = new TextView(c));
    }
}
