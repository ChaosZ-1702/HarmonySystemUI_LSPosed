package com.android.systemui.controllercenter;

import com.android.systemui.controllercenter.repository.EditState;
public record HnControlCenterContainer$editStateListener$1(HnControlCenterContainer this$0) {
    public void onStateChanged(EditState state) { this$0.isEditMode=state==EditState.EDIT_LEVEL_1; }
}
