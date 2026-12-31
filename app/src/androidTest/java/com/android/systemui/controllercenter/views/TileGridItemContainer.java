package com.android.systemui.controllercenter.views;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.ImageView;
import android.graphics.drawable.ColorDrawable;
import com.android.systemui.qs.tileimpl.QSTileImpl$ResourceIcon;
import com.android.systemui.qs.tileimpl.QSTileImpl$DrawableIconWithRes;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.TileResources;
import static com.android.systemui.DrawingCatalog.id;
import static com.android.systemui.DrawingCatalog.synthetic;

/** Test doubles for the fields the module consumes. No OS code is packaged. */
public final class TileGridItemContainer extends FrameLayout {
    public int gridRow, gridCol, clicked, held;
    public boolean isEditing, isResizing, mIsTileDragging, mIsAnimatingSnap;
    public com.android.systemui.qs.pipeline.shared.TileSpec spec;
    public com.android.systemui.qs.panels.ui.viewmodel.TileViewModel tileViewModel;
    public View hnCardView;
    public int cleanups;
    public void cleanup() { cleanups++; }
    public record Span(int colSpan, int rowSpan) {}
    public Span span=new Span(1,1);
    public Face tileView;
    public static class Spec extends com.android.systemui.qs.pipeline.shared.TileSpec {
        public Spec(String id) { super(id); }
    }
    public static final class State {
        public boolean isTransient, disabledByPolicy;
        public int state;
        public String spec;
        public Object slash, sideViewCustomDrawable, icon, iconSupplier;
        public boolean inAnim;
    }
    public static final class Icon extends FrameLayout {
        public final State stateRecord = new State();
        public final ImageView mIcon;
        Icon(Context c) {
            super(c);
            mIcon = new ImageView(synthetic(c));
            mIcon.setImageDrawable(new ColorDrawable(0xff0a83f2));
            addView(mIcon,-1,-1);
        }
    }
    public static class Base extends FrameLayout {
        public final State mState = new State();
        public final FrameLayout mIconFrame;
        public final Icon mIcon;
        Base(Context c) {
            super(c);
            mIconFrame = new FrameLayout(c);
            mIcon = new Icon(c);
            mIconFrame.addView(mIcon,-1,-1);
        }
    }
    public static final class Face extends Base {
        public int mState;
        public boolean mIsCustomTile, mIsDownPress;
        public Object mTransitionAnimator;
        public TextView mLabel, mLargeTextView, mNormalTextView, mSubLabel, mNormalSubLabel, mLargeSubLabel;
        public View mActiveBg, mBigActiveBg, mTileBlurBg, mBlurBg;
        Face(Context c) {
            super(c);
            mActiveBg = new View(c);
            mActiveBg.setBackgroundColor(0xff532144);
            addView(mActiveBg,-1,-1);
            addView(mIconFrame,new FrameLayout.LayoutParams(88,88,android.view.Gravity.CENTER));
            mLabel = new TextView(c);
            mLabel.setText("A");
            addView(mLabel,70,70);
        }
        public State report(int value) {
            mIcon.stateRecord.spec = super.mState.spec;
            mIcon.stateRecord.state = super.mState.state = mState = value;
            Controls.Key key = Controls.identify(super.mState.spec);
            TileResources picture = TileResources.forState(key, value == 2);
            super.mState.icon = picture == null ? null : key == Controls.Key.SCAN
                    ? new QSTileImpl$DrawableIconWithRes(id(picture.still()))
                    : new QSTileImpl$ResourceIcon(id(picture.still()));
            mIcon.mIcon.setTag(id("qs_icon_tag"),super.mState.icon);
            mActiveBg.setAlpha(value == 2 && mBigActiveBg == null ? 1 : 0);
            if (mBigActiveBg != null) mBigActiveBg.setAlpha(value == 2 ? 1 : 0);
            return super.mState;
        }
    }

    public TileGridItemContainer(Context c, String id, int row, int col) {
        super(c);
        gridRow = row;
        gridCol = col;
        spec = new Spec(id);
        tileView = new Face(c);
        ((Base)tileView).mState.spec = id;
        tileView.report(2);
        addView(tileView,-1,-1);
        tileView.setOnClickListener(v -> clicked++);
        tileView.setOnLongClickListener(v -> { held++; return true; });
    }
}
