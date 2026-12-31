package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.IdentityHashMap;
import static io.github.chaosz.harmonysystemui.host.Names.*;
import static io.github.chaosz.harmonysystemui.host.NoticeRow.*;

/** Only SystemUI-owned section labels and the empty state. Never descend into a notification. */
final class NoticeStack implements Binding {
    private final ViewGroup stack;
    private final IdentityHashMap<View,Style> attached = new IdentityHashMap<>();
    private int count = -1;
    private long signature;

    NoticeStack(ViewGroup stack) { this.stack = stack; }

    @Override public void update() {
        if (flag(stack,"mClearAllInProgress") || yes(stack,"onKeyguard")) {
            close();
            return;
        }
        int n = stack.getChildCount();
        long stamp = n;
        for (int i=0; i<n; i++) stamp = stamp*31 + System.identityHashCode(stack.getChildAt(i));
        if (count == n && signature == stamp) return;
        count = n;
        signature = stamp;
        var it = attached.entrySet().iterator();
        while (it.hasNext()) {
            var pair = it.next();
            if (pair.getKey().getParent() != stack) {
                it.remove();
                pair.getValue().close();
            }
        }
        for (int i=0; i<n; i++) {
            View child = stack.getChildAt(i);
            if (attached.containsKey(child)) continue;
            if (is(child,PREFIX+"stack.SectionHeaderView")) {
                var style = new Style();
                attached.put(child,style);
                style.font((TextView)get(child,"mLabelView"),600,false);
                style.font((TextView)get(child,"mExpandView"),500,true);
            } else if (is(child,PREFIX+"emptyshade.ui.view.EmptyShadeView")) {
                var style = new Style();
                attached.put(child,style);
                style.font((TextView)get(child,"mEmptyText"),500,false);
            }
        }
    }

    @Override public void close() {
        count = -1;
        if (attached.isEmpty()) return;
        var all = new Style();
        for (Style style : attached.values()) all.restore(style::close);
        attached.clear();
        all.close();
    }
}
