package io.github.chaosz.harmonysystemui.host;

import android.app.KeyguardManager;
import android.content.Intent;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.ui.Ui;

/** Hold the host pencil to open the companion editor. A tap still runs the OEM editor. */
final class ControlEditorLink {
    private ControlEditorLink() {}

    static void attach(Style lease,View header) {
        if (!(Names.get(header,"mEditButton") instanceof View pencil)
                || pencil.hasOnLongClickListeners() || pencil.isLongClickable() || pencil.getTooltipText()!=null)
            return;
        CharSequence description = Ui.tr(header.getContext(),"长按编辑移植布局","Hold to edit the Harmony layout");
        if (pencil.getStateDescription()==null) {
            lease.restore(() -> {
                if (description.equals(pencil.getStateDescription())) pencil.setStateDescription(null);
            });
            pencil.setStateDescription(description);
        }
        lease.restore(() -> {
            pencil.setOnLongClickListener(null);
            pencil.setLongClickable(false);
        });
        pencil.setOnLongClickListener(v -> {
            try {
                if (!v.isShown() || !v.isEnabled() || !Names.flag(header,"isEditAllowed")
                        || (boolean) Names.call(header,"isUnAvailableState")) return false;
                KeyguardManager lock = v.getContext().getSystemService(KeyguardManager.class);
                Object panel=Names.get(header,"mPanelViewControllerEx");
                if (lock==null || lock.isKeyguardLocked() || panel==null
                        || (boolean) Names.call(panel,"isSubPanelShow")
                        || (boolean) Names.call(panel,"isPanelTracking")
                        || (boolean) Names.call(panel,"isSwiping")) return false;
                String pkg="io.github.chaosz.harmonysystemui";
                Intent launch = new Intent(Controls.EDIT_ACTION).setClassName(pkg,pkg+".SettingsActivity")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                Names.call(Names.get(header,"mActivityStarter"),"startActivity",
                        new Class<?>[]{Intent.class,boolean.class},launch,true);
                return true;
            } catch (RuntimeException unavailable) { return false; }
        });
    }
}
