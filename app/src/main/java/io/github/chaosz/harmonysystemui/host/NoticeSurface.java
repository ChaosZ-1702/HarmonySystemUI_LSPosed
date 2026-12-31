package io.github.chaosz.harmonysystemui.host;

import android.graphics.drawable.GradientDrawable;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Effects;
import io.github.chaosz.harmonysystemui.ui.Ui;
import static io.github.chaosz.harmonysystemui.host.Names.*;

/**
 * A non-interactive edge on the notification BACKGROUND, below RemoteViews and ripples on the row.
 * No row content, bitmap, wallpaper or blur session is sampled. Unknown geometry yields immediately.
 */
final class NoticeSurface implements AutoCloseable {
    static final String TYPE = NoticeRow.PREFIX + "row.NotificationBackgroundView";
    private final View background;
    private final boolean banner;
    private final GradientDrawable edge = new GradientDrawable();
    private int width, height;
    private float top, bottom;
    private boolean drawn;

    private NoticeSurface(View v, boolean banner) {
        background = v;
        this.banner = banner;
        boolean night = Ui.dark(v.getContext());
        int stroke = Math.max(1,Ui.dp(v.getContext(),.6f));
        edge.setStroke(stroke,night ? Effects.NOTICE_EDGE_NIGHT : Effects.NOTICE_EDGE);
        // The host already composes the base material. Only a small highlight is added over it.
        edge.setColor(night ? 0 : Effects.NOTICE_DAY & 0x0fffffff);
    }

    static NoticeSurface bind(Style style, Object child, boolean banner) {
        if (!(child instanceof View view) || !NoticeRow.is(view, TYPE)
                || Ui.highContrast(view.getContext())) return null;
        NoticeSurface surface = new NoticeSurface(view, banner);
        style.restore(surface::close);
        return surface;
    }

    void update() {
        View v = background;
        if (!v.isAttachedToWindow() || !v.isShown() || v.getAlpha() != 1 || v.getWidth() <= 0
                || !banner && !flag(v,"mIsFromNotificationCenter") || banner != flag(v,"mIsHeadsUpShowing")
                || flag(v,"mBgIsColorized") || flag(v,"mIsCustomColor")
                || flag(v,"mExpandAnimationRunning") || flag(v,"mIsInteractionDynamicCard")
                || flag(v,"mIsShowCardFooter") || flag(v,"mPressed")
                || decimal(v,"mHwDrawableAlpha") != 1 || number(v,"mDrawableAlpha") != 255
                || number(v,"mClipBottomAmount") != 0 || number(v,"mClipTopAmount") != 0
                || number(v,"mTopOverlap") != 0 || number(v,"mBottomOverlap") != 0) {
            close();
            return;
        }
        int w = number(v,"mActualWidth"), h = number(v,"mActualHeight");
        if (w == -1) w = v.getWidth();
        if (h == -1) h = v.getHeight();
        float a = decimal(v,"mTopRadius"), b = decimal(v,"mBottomRadius");
        if (w != v.getWidth() || h > v.getHeight() || h <= 0 || !(a > 0 && b > 0)
                || !Float.isFinite(a+b) || a+b > h || Math.max(a,b) * 2 > w) {
            close();
            return;
        }
        if (w != width || h != height || top != a || bottom != b) {
            width = w;
            height = h;
            top = a;
            bottom = b;
            edge.setBounds(0,0,w,h);
            edge.setCornerRadii(new float[]{a,a,a,a,b,b,b,b});
        }
        if (!drawn) {
            drawn = true;
            v.getOverlay().add(edge);
        }
    }

    @Override public void close() {
        if (drawn) {
            drawn = false;
            background.getOverlay().remove(edge);
        }
    }
}
