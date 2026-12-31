package com.android.systemui.time;

// Signature fixture only. No OEM code or services.
public final class HwStatusBarClock extends android.widget.TextView {
    public final TimeManagerImpl mTimeManager = new TimeManagerImpl();
    public boolean mAggregatedVisible=true, mShowSeconds;
    public int updates, feedback;
    public boolean fault;
    public HwStatusBarClock(android.content.Context c) { super(c); }
    public void updateCurrentTime() {
        updates++;
        if (fault) { fault=false; throw new IllegalStateException("synthetic failure"); }
        setText(mShowSeconds ? "10:08:42" : "10:08");
    }
    @Override public boolean performHapticFeedback(int constant) {
        if (constant == android.view.HapticFeedbackConstants.LONG_PRESS) feedback++;
        return true;
    }
}
