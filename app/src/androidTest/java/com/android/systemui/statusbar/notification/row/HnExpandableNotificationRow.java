package com.android.systemui.statusbar.notification.row;

import android.app.Notification;
import com.android.systemui.statusbar.notification.collection.HnNotificationEntry;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import android.widget.FrameLayout;
import com.android.systemui.statusbar.notification.stack.HnNotificationChildrenContainer;

@SuppressWarnings("deprecation")
public class HnExpandableNotificationRow extends ExpandableNotificationRow {
    public HnNotificationChildrenContainer mChildrenContainer;
    public HnExpandableNotificationRow mNotificationParent;
    public boolean mOnKeyguard, mShowingPublic, mHideSensitiveForIntrinsicHeight, mRemoved, mIsHeadsUp;
    public boolean expanded, blocked, allowed=true, appLock, bundled, changing, heads, guts;
    public com.hihonor.uikit.phone.hnswipelayout.widget.HnSwipeLayout mSwipeLayout;
    public int mClipTopAmount, mClipBottomAmount, mTopOverlap, mBottomOverlap;
    public boolean moving;
    public boolean isChangingPosition() { return moving; }
    public enum State { NORMAL, DELETING }
    public State mNotificationViewStatus = State.NORMAL;
    public final HnNotificationEntry mEntry = new HnNotificationEntry(this);
    public int hits, changed, radiusUpdates;
    public NotificationBackgroundView mBackgroundNormal;
    public float maxRadius = 11;

    public boolean pinned=true, animatingAway, transition, panel;
    public boolean isPinned() { return pinned; }
    public boolean isOnlyHeadsUp() { return mIsHeadsUp && !panel && !mOnKeyguard; }
    public boolean isHeadsUpAnimatingAway() { return animatingAway; }
    public boolean isHeadsUpTransitionRunning() { return transition; }

    public HnExpandableNotificationRow(Context c) {
        super(c);
        update(0);
        setOnClickListener(v -> hits++);
    }

    public void onNotificationUpdated() {}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) { return super.dispatchTouchEvent(e); }

    public void update(int flags) {
        var n = new Notification();
        n.flags = flags;
        mEntry.mSbn = new StatusBarNotification("test.local","test.local",1,"test",123,123,0,
                n,android.os.Process.myUserHandle(),100);
    }

    public boolean isShadeExpanded() { return true; }
    public boolean isMenuClose() { return true; }
    public int getActualHeight() { return getHeight(); }
    public boolean isRemoved() { return mRemoved; }
    public boolean isDismissed() { return false; }
    public boolean isHeadsUpState() { return mIsHeadsUp || animatingAway || heads; }
    public boolean areGutsExposed() { return guts; }
    public boolean shouldShowPublic() { return appLock; }
    public boolean isUserLocked() { return changing; }
    public boolean isSummaryWithChildren() { return mChildrenContainer != null; }
    public boolean isChildInGroup() { return mNotificationParent != null; }
    public boolean isBundle() { return bundled; }
    public boolean hasFinishedInitialization() { return true; }
    public boolean canViewBeCleared() { return mEntry.mSbn.isClearable(); }
    public boolean canViewBeDismissed() { return allowed; }
    public boolean areChildrenExpanded() { return expanded; }
    public boolean isExpanded(boolean ignored) { return expanded; }
    public int getMaxExpandHeight() { return 90; }
    public int getMinHeight(boolean ignored) { return 60; }
    public NotificationContentView mPrivateLayout;
    public boolean sensitive,launching,concealed;
    public boolean isSensitive() { return sensitive; }
    public boolean isExpandAnimationRunning() { return launching; }
    public Object getShowingLayout() { return mPrivateLayout==null || concealed ? this : mPrivateLayout; }
    public HnExpandableNotificationRow getRoundableState() { return this; }
    public void setMaxRadius(float radius) { maxRadius = radius; radiusUpdates++; }
    public void notifyHeightChanged(boolean ignored) { changed++; }
}
