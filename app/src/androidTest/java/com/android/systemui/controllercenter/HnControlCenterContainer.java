package com.android.systemui.controllercenter;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import com.android.systemui.controllercenter.views.*;
import com.android.systemui.qs.HnPluginFragment;
import java.util.List;

/** Measure and hit-test the actual attached child views in a synthetic four-column panel. */
public class HnControlCenterContainer extends FrameLayout {
    public boolean isEditMode,isResizing,isDragging,isDraggingIndicator,isTransitioning,mIsSwapFadeRunning;
    public int mUnitWidth=176,mMarginBetweenCol=20,mUnitHeight=182,mUnitHeightWidthLabel=260,
            mMarginBetweenRow=22,mMarginBetweenRowWidthLabel=14,dragLineIndicatorPosition=4,dragLineDisplayLines=12;
    public HnPluginFragment.Listener mTileChangedListener;
    public HnPluginFragment.Model qsPanelViewModel;
    public GridTilesResult gridTilesResult;
    public float mQsExpansion=1;
    public int publishes;
    public boolean failOnce;
    public HnControlCenterContainer(Context c) { super(c); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); }
    @Override protected void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); }
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) { return super.onInterceptTouchEvent(e); }
    @Override public boolean onTouchEvent(android.view.MotionEvent e) { return super.onTouchEvent(e); }
    public void clearAllChildViews() {}
    public void resetGridTilesResult() { gridTilesResult=null; }
    public void addChildViews(List<?> list) {}
    public void removeChildViews(List<?> list) {}
    public void updateGridResult(GridTilesResult page) {
        gridTilesResult=new GridTilesResult(page.totalRow(),page.maxColumns(),List.copyOf(page.tiles()));
        publishes++;
        if (failOnce) {
            failOnce=false;
            throw new IllegalStateException("simulated relayout interruption");
        }
        requestLayout();
    }
    @Override protected void onMeasure(int width,int height) {
        if (gridTilesResult==null) { super.onMeasure(width,height); return; }
        for (var n:gridTilesResult.tiles()) {
            var view=n.gridItemContainer();
            var span=view.span;
            int w=(mUnitWidth+mMarginBetweenCol)*span.colSpan()-mMarginBetweenCol;
            int h=span.rowSpan()==1 && span.colSpan()==1?mUnitHeightWidthLabel
                    :(mUnitHeight+mMarginBetweenRow)*span.rowSpan()-mMarginBetweenRow;
            view.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(MeasureSpec.getSize(width),gridTilesResult.totalRow()*(mUnitHeightWidthLabel+mMarginBetweenRow));
    }
    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
        if (gridTilesResult==null) { super.onLayout(changed,left,top,right,bottom); return; }
        for (var n:gridTilesResult.tiles()) {
            View v=n.gridItemContainer();
            int x=n.col()*(mUnitWidth+mMarginBetweenCol),y=n.row()*(mUnitHeightWidthLabel+mMarginBetweenRow);
            if (getLayoutDirection()==LAYOUT_DIRECTION_RTL) x=getWidth()-v.getMeasuredWidth()-x;
            v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
        }
    }
}
