package com.android.systemui.statusbar;

// Signature fixture only. No OEM code or services.
public final class HwSystemIconParentView extends android.widget.LinearLayout {
    public final HnMoreIconLayout mIconAreaMore, mNetWorkAreaMore;
    public HwSystemIconParentView(android.content.Context c) {
        super(c);
        addView(mIconAreaMore = new HnMoreIconLayout(c),new LayoutParams(0,-1,1));
        addView(mNetWorkAreaMore = new HnMoreIconLayout(c),new LayoutParams(0,-1,1));
    }
}
