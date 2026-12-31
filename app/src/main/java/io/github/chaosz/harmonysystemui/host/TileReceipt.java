package io.github.chaosz.harmonysystemui.host;

import android.widget.ImageView;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.TileResources;

/** The view model and the icon that reached the ImageView must agree. Read only
 * SystemUI resource IDs. No network, device, app, or tile label is consulted. */
final class TileReceipt {
    private static final String IMPL = "com.android.systemui.qs.tileimpl.QSTileImpl$";
    private final Key key;
    private int tag, still, animation;
    private String imageName, motionName;

    TileReceipt(Key key) { this.key = key; }

    boolean confirms(ImageView image, Object model, boolean on) {
        TileResources expected = TileResources.forState(key, on);
        if (expected == null || Names.get(model,"iconSupplier") != null) return false;
        if (tag == 0) tag = Names.id(image,"qs_icon_tag");
        if (tag == 0) return false;
        Object requested = Names.get(model,"icon");
        Object drawn = image.getTag(tag);
        if (!matches(image, drawn, expected)) return false;
        // H reuses the drawable on an equal resource, even across an animation -> still change.
        return requested == drawn || matches(image, requested, expected);
    }

    private boolean matches(ImageView image, Object item, TileResources expected) {
        int res, anim = 0;
        if (RadioModels.is(item, IMPL + "AnimationIcon")) {
            res = Names.number(item,"mResId");
            anim = Names.number(item,"mAnimatedResId");
            if (anim <= 0 || expected.motion() == null) return false;
        } else if (RadioModels.is(item, IMPL + "ResourceIcon")) {
            res = Names.number(item,"mResId");
        } else if (key == Key.SCAN && RadioModels.is(item, IMPL + "DrawableIconWithRes")) {
            res = Names.number(item,"mId");
        } else return false;
        if (res <= 0) return false;
        if (still != res) {
            imageName = Names.drawable(image,res);
            still = res;
        }
        if (animation != anim) {
            motionName = anim == 0 ? null : Names.drawable(image,anim);
            animation = anim;
        }
        return expected.accepts(imageName,motionName);
    }
}
