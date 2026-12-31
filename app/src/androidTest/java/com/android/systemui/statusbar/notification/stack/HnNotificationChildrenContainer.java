package com.android.systemui.statusbar.notification.stack;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import com.android.systemui.statusbar.notification.row.HnExpandableNotificationRow;

/** Host-shaped test ViewGroup. Native path measures and lays out only eight rows. */
public class HnNotificationChildrenContainer extends NotificationChildrenContainer {
    public HnExpandableNotificationRow mContainingNotification;
    public final ArrayList<View> mAttachedChildren = new ArrayList<>(), mDividers = new ArrayList<>();
    public View mGroupHeader, mCurrentHeader;
    public Object mGroupHeaderWrapper, hnGroupExpandAndTimeWrapper;
    public View hnGroupCollapsedIcons, hnGroupExpandAndTime;
    public int mCollapsedHeaderMargin;
    public boolean mChildrenExpanded, mIsMinimized, mUserLocked, bundle;
    public int mRealHeight, mUntruncatedChildCount, mDividerHeight=5, mHnDividerHeight=2;
    public int mNotificationLeftPadding=8, mNotificationRightPadding=11;
    public Runnable extraLayout;
    public interface Measure { void extra(int w,int h); }
    public Measure extraMeasure;
    public HnNotificationChildrenContainer(Context c) { super(c); }
    public boolean isBundle() { return bundle; }
    public boolean showingAsLowPriority() { return mIsMinimized; }

    public void add() {
        var v = new HnExpandableNotificationRow(getContext());
        v.mNotificationParent = mContainingNotification;
        v.setMinimumHeight(60);
        View d = new View(getContext());
        mAttachedChildren.add(v);
        mDividers.add(d);
        addView(v);
        addView(d);
        mUntruncatedChildCount++;
    }
    @Override protected void onMeasure(int w,int h) {
        mRealHeight = mCollapsedHeaderMargin;
        if (mGroupHeader != null) mGroupHeader.measure(w,MeasureSpec.makeMeasureSpec(mCollapsedHeaderMargin,MeasureSpec.EXACTLY));
        if (hnGroupExpandAndTime!=null)
            hnGroupExpandAndTime.measure(w,MeasureSpec.makeMeasureSpec(mCollapsedHeaderMargin,MeasureSpec.EXACTLY));
        for (int i=0;i<Math.min(mAttachedChildren.size(),8);i++) {
            View v = mAttachedChildren.get(i);
            v.measure(w,MeasureSpec.makeMeasureSpec(60,MeasureSpec.EXACTLY));
            mDividers.get(i).measure(w,MeasureSpec.makeMeasureSpec(2,MeasureSpec.EXACTLY));
            mRealHeight += 65;
        }
        setMeasuredDimension(MeasureSpec.getSize(w),Math.min(mRealHeight,MeasureSpec.getSize(h)));
        if (extraMeasure != null) extraMeasure.extra(w,h);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        for (int i=0;i<Math.min(mAttachedChildren.size(),8);i++) {
            mAttachedChildren.get(i).layout(0,0,r-l,60);
            mDividers.get(i).layout(8,0,r-l-11,2);
        }
        if (mGroupHeader != null) mGroupHeader.layout(0,0,r-l,mCollapsedHeaderMargin);
        if (hnGroupExpandAndTime!=null) hnGroupExpandAndTime.layout(0,0,r-l,mCollapsedHeaderMargin);
        if (extraLayout != null) extraLayout.run();
    }
}
