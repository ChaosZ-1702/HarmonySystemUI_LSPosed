package com.android.systemui.statusbar.notification.collection.render;

// Signature fixture only. No OEM code or services.
import android.view.View;

public class NodeSpecImpl {
    public final java.util.ArrayList<NodeSpecImpl> children = new java.util.ArrayList<>();
    public final NodeSpecImpl parent;
    public final Controller controller;
    public NodeSpecImpl(NodeSpecImpl parent, View view) {
        this.parent=parent;
        controller=new Controller(view);
    }
    public record Controller(View view) {
        public View getView() { return view; }
    }
}
