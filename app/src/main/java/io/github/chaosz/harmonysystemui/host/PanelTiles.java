package io.github.chaosz.harmonysystemui.host;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import io.github.chaosz.harmonysystemui.core.Controls;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;

/** A view factory for one active user, in the normal phone layout only. No tile spec is persisted. */
final class PanelTiles {
    static final String FRAGMENT = "com.android.systemui.qs.HnPluginFragment";
    static final String VIEWS = "com.android.systemui.controllercenter.views.";
    private static final Class<?>[] STRING = { String.class };
    private static final String MODEL = "com.android.systemui.qs.panels.ui.viewmodel.TileViewModel";
    private static final String SPEC = "com.android.systemui.qs.pipeline.shared.TileSpec";
    private static final String TILE = "com.android.systemui.plugins.qs.QSTile";
    private final Object placement, interactor, host, fragment, listener;
    private final ViewGroup root;
    private final Context context;
    private final int user;
    private final Method spec, build;
    private final Constructor<?> viewModel, node, result;
    private final Style resources;

    PanelTiles(ViewGroup root, Object listener, Style resources) throws ReflectiveOperationException {
        this.root = root;
        this.resources = resources;
        this.listener = listener;
        fragment = Names.get(listener,"this$0");
        placement = Names.get(fragment,"qsPlacementEx");
        Object panel = Names.get(root,"qsPanelViewModel");
        host = Names.get(panel,"mHost");
        context = (Context) Names.get(panel,"mContext");
        interactor = Names.get(Names.get(panel,"tilesInter"),"hnCurrentTilesInteractorEx");
        user = Names.number(interactor,"mCurrentUser");
        ClassLoader loader = root.getClass().getClassLoader();
        Class<?> type = Class.forName(MODEL,false,loader);
        spec = Class.forName("com.android.systemui.qs.pipeline.shared.TileSpec$Companion",false,loader).getMethod("create",String.class);
        viewModel = type.getConstructor(Class.forName(TILE,false,loader),
                Class.forName(SPEC,false,loader),Context.class);
        build = placement.getClass().getMethod("createTileGridItemContainerBySpec",Context.class,type);
        node = Class.forName(VIEWS+"HnTileGridItem",false,loader).getConstructor(
                Class.forName(GridBinding.ITEM,false,loader),int.class,int.class);
        result = Class.forName(VIEWS+"GridTilesResult",false,loader).getConstructor(
                int.class,int.class,java.util.List.class);
    }

    boolean active() {
        Object mode=Names.get(fragment,"mLastHnMode");
        return (mode==null || mode instanceof Enum<?> kind && "DEFAULT_MODE".equals(kind.name()))
                && Names.get(root,"mTileChangedListener") == listener
                && Names.get(fragment,"controlCenterContainer") == root
                && Names.flag(fragment,"mIsListening")
                && user == Names.number(interactor,"mCurrentUser")
                && user == (int) Names.call(host,"getUserId");
    }

    boolean normal() {
        return active() && Names.call(interactor,"getHnMode") instanceof Enum<?> mode
                && "DEFAULT_MODE".equals(mode.name());
    }

    Object position(View view, int row, int column) throws ReflectiveOperationException {
        return node.newInstance(view,row,column);
    }

    Object page(int rows, java.util.List<Object> positions) throws ReflectiveOperationException {
        return result.newInstance(rows,Controls.COLUMNS,positions);
    }

    /** Borrow controllers, never their existing views. Only newly created platform tiles are owned. */
    View create(Key key, View source, int size) throws ReflectiveOperationException {
        Object original = source == null ? null : Names.get(source,"tileViewModel");
        String id = original == null ? key.spec() : (String) Names.call(Names.get(original,"spec"),"baseKey");
        if (Controls.identify(id) != key || (boolean) Names.call(interactor,"isBlacklistTile",STRING,id)
                || !(boolean) Names.call(interactor,"isSpecAvailable",STRING,id)) return null;
        boolean card = id.startsWith("hncard(");
        Object controller = original == null
                ? ((Map<?,?>) Names.call(interactor,"getAllTilesMap")).get(id) : Names.get(original,"tile");
        if (controller == null) {
            // Never start an app's QS service merely because the companion lists its type.
            if (id.startsWith("custom(")) return null;
            if (card) {
                controller = Names.call(Names.get(interactor,"mHnCardFactory"),"getCardViewController",STRING,id);
            } else {
                controller = Names.call(interactor,"createTile",STRING,id);
                if (controller == null) return null;
                Object owned = controller;
                resources.restore(() -> {
                    if (((Map<?,?>) Names.call(interactor,"getAllTilesMap")).get(id) != owned)
                        Names.call(owned,"destroy");
                });
                Names.call(owned,"setTileSpec",STRING,id);
            }
        }
        if (controller == null || !(boolean) Names.call(controller,"isAvailable")) return null;
        String value = size == 0 ? id : id+"#_#"+size;
        Object description = spec.invoke(null,value);
        if (!id.equals(Names.call(description,"baseKey"))) return null;
        Object model = viewModel.newInstance(controller,description,context);
        // The factory wires the native falsing, detail, click, long-click and state flow callbacks.
        View tile = (View) build.invoke(placement,root.getContext(),model);
        if (tile == null || tile.getParent() != null) return null;
        resources.restore(() -> Names.call(tile,"cleanup"));
        if (Names.get(tile,"tileViewModel") != model || Names.get(tile,"spec") != description
                || !(Names.get(tile,card ? "hnCardView" : "tileView") instanceof View)
                || !GridProjection.hasSize(tile,size)) return null;
        return tile;
    }
}
