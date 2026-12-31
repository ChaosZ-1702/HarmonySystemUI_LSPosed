package io.github.chaosz.harmonysystemui.host;

import android.animation.Animator;
import android.app.KeyguardManager;
import android.graphics.Rect;
import android.text.Layout;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;
import io.github.chaosz.harmonysystemui.core.StatusRules.Capsule;
import io.github.chaosz.harmonysystemui.ui.Ui;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.is;

/** Tint the rim and fit existing timer/text presentations inside the authorized, stable phone capsule. */
final class LiveCapsule implements Binding {
    static final String DIR=LiveCard.BASE+"view.";
    static final String COLOR=DIR+"statuscapsule.HnStatusCapsule";
    static final String LIVE=DIR+"dynamiccapsule.HnDynamicCapsuleLayout";
    private static final String GROUP=DIR+"dynamiccapsule.HnDynamicCapsuleSetLayout";
    private static final String[] COLOR_ANIM={"mAlphaAnimator","mTranslationAnimator","mShowAnimSet",
            "mDisappearAnimSet","mDismissAnimSet"};
    private static final String[] COLOR_SET={"mWidthChangeAnimator","mExpandCapsuleAnimatorSet",
            "mCollapseCapsuleAnimatorSet","mCapsuleAndStackScaleAnimator"};
    private static final String[] LIVE_ANIM={"mLeftTextChangeAnimator","mRightTextChangeAnimator"};
    private final View view;
    private final KeyguardManager lock;
    private final boolean colored;
    private final Rect clip=new Rect();
    private final Caption[] captions={new Caption(),new Caption(),new Caption()};
    private Style rim;
    private int width,height;

    LiveCapsule(View v) {
        view=v;
        lock=view.getContext().getSystemService(KeyguardManager.class);
        colored=is(view,COLOR);
    }

    private static boolean moving(Object target,String[] fields) {
        for (String name:fields) if (get(target,name) instanceof Animator a && a.isStarted()) return true;
        return false;
    }

    private static boolean stable(View v) {
        return v.getVisibility()==View.VISIBLE && v.getAlpha()==1 && v.getTransitionAlpha()==1
                && v.getScaleX()==1 && v.getScaleY()==1 && v.getAnimation()==null
                && !v.isPressed() && !v.isLayoutRequested() && v.getRotation()==0;
    }

    private boolean current() {
        if ((!colored && !is(view,LIVE)) || !LiveCard.primary(number(view,"mUserId"))
                || flag(view,"mIsControlCapsule") || !stable(view) || !view.getGlobalVisibleRect(clip)
                || clip.width()<view.getWidth() || clip.height()<view.getHeight()) return false;
        if (colored) {
            int id=number(view,"mPatternId");
            if (id<0 || id>9 || id==3 || flag(view,"mEndTextChangeAnimDoing") || moving(view,COLOR_ANIM))
                return false;
        } else if (!flag(view,"mIsFull") || flag(view,"mIsEmpty") || flag(view,"mIsChargeCapsule")
                || flag(view,"mIsChargeNewCapsule") || moving(view,LIVE_ANIM)
                || !(get(view,"mCapsuleType") instanceof Enum<?> kind) || "UNDEFINED".equals(kind.name()))
            return false;
        View child=view;
        for (int i=0;i<6 && child.getParent() instanceof View parent;i++) {
            if (!stable(parent)) return false;
            if (is(parent,colored ? COLOR+"Set" : GROUP)) {
                if (flag(parent,"mIsCapsuleHidedByUser")) return false;
                return colored ? get(parent,"mCurrentShowCapsule")==view && !moving(parent,COLOR_SET)
                        : !flag(parent,"mIsCapsuleInHidingStateByUser") && !flag(parent,"mIsCapsuleStretchAnim")
                        && !flag(parent,"mIsAppToCapsule") && call(parent,"getCurrentShowCapsule")==view;
            }
            child=parent;
        }
        return false;
    }

    private Object currentText(String field) {
        Object v=get(view,field);
        return is(v,COLOR+"TextView") ? get(v,"mCurrentTextView") : null;
    }

    @Override public void update() {
        if (!current() || !LiveCard.unlocked(view,lock)) { close(); return; }
        if (width!=view.getWidth() || height!=view.getHeight()) {
            close();
            width=view.getWidth();
            height=view.getHeight();
            if (height<=0 || width<height || Ui.highContrast(view.getContext())) return;
            rim=new Style();
            if (Math.abs(Ui.dp(view.getContext(),Capsule.HEIGHT)-height)<=Ui.dp(view.getContext(),4))
                Material.add(rim,view,Capsule.RADIUS,false,0,0x42ffffff);
        }
        if (rim==null) return;
        if (colored) {
            captions[0].fit(currentText("mStartCapsuleTextView"));
            captions[1].fit(currentText("mEndCapsuleTextView"));
            captions[2].fit(get(view,"mChronometer"));
        } else {
            captions[0].fit(get(view,"mLeftTextView"));
            captions[1].fit(get(view,"mRightTextView"));
            Object clock=get(view,"mRightClock");
            captions[2].fit(is(clock,DIR+"dynamiccapsule.HnCapsuleClockLayout")
                    ? get(clock,flag(clock,"mIsMmssFormat") ? "mClockMmss" : "mClockHhmmss") : null);
        }
    }

    private final class Caption {
        TextView text;
        float applied=1;
        void fit(Object candidate) {
            if (text!=candidate) release();
            if (!(candidate instanceof TextView t) || t.isPressed() || t.isClickable() || t.isFocusable()
                    || !t.isShown() || t.getAlpha()!=1 || t.getTransitionAlpha()!=1 || t.isPivotSet()
                    || t.getScaleX()!=applied || t.getScaleY()!=applied || t.isLayoutRequested()
                    || t.getAnimation()!=null || t.hasTransientState() || !belongs(t)) {
                release();
                return;
            }
            Layout l=t.getLayout();
            if (l==null || l.getLineCount()!=1 || l.getEllipsisCount(0)!=0) { release(); return; }
            float fontScale=t.getResources().getConfiguration().fontScale;
            if (fontScale<.5f || fontScale>1.15f) { release(); return; }
            var metrics=t.getResources().getDisplayMetrics();
            float fp=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,Capsule.TEXT,metrics)/Capsule.TEXT;
            float size=t.getTextSize(), used=l.getLineWidth(0);
            float w=t.getWidth()-t.getCompoundPaddingLeft()-t.getCompoundPaddingRight();
            float h=Math.min(t.getHeight()-t.getCompoundPaddingTop()-t.getCompoundPaddingBottom(),
                    Capsule.HEIGHT*metrics.density);
            float scale=Capsule.scale(size,used,l.getHeight(),w,h,fp);
            if (scale>1) {
                float cx=t.getWidth()/2f, cy=t.getHeight()/2f;
                float left=t.getCompoundPaddingLeft()+l.getLineLeft(0);
                float right=t.getCompoundPaddingLeft()+l.getLineRight(0);
                float top=t.getTotalPaddingTop(), bottom=top+l.getHeight();
                if (cx+(left-cx)*scale<0 || cx+(right-cx)*scale>2*cx
                        || cy+(top-cy)*scale<0 || cy+(bottom-cy)*scale>2*cy) scale=1;
            }
            if (scale==1) { release(); return; }
            if (applied==scale) return;
            text=t;
            applied=scale;
            t.setScaleX(scale);
            t.setScaleY(scale);
        }

        boolean belongs(TextView label) {
            View child=label;
            for (int i=0;i<6 && child.getParent() instanceof View parent;i++) {
                if (parent==view) return true;
                if (!stable(parent)) return false;
                child=parent;
            }
            return false;
        }

        void release() {
            if (text!=null) {
                if (text.getScaleX()==applied) text.setScaleX(1);
                if (text.getScaleY()==applied) text.setScaleY(1);
            }
            text=null;
            applied=1;
        }
    }

    @Override public void close() {
        Style last=rim;
        rim=null;
        width=height=0;
        for (Caption caption:captions) caption.release();
        if (last!=null) last.close();
    }
}
