package com.android.systemui.operatorname;

// Signature fixture only. No OEM code or services.
public final class HwOperatorNameParentView extends android.widget.LinearLayout {
    public final android.widget.TextView mOperatorName1, mOperatorName2, mOperatorNameVSim, mSatelliteName;
    public HwOperatorNameParentView(android.content.Context c) {
        super(c);
        addView(mOperatorName1=new android.widget.TextView(c));
        addView(mOperatorName2=new android.widget.TextView(c));
        addView(mOperatorNameVSim=new android.widget.TextView(c));
        addView(mSatelliteName=new android.widget.TextView(c));
    }
}
