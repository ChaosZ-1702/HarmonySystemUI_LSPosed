package com.android.systemui.qs;

import android.content.Context;
import android.view.View;
import com.android.systemui.controllercenter.HnControlCenterContainer;
import com.android.systemui.controllercenter.views.*;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.qs.panels.ui.viewmodel.TileViewModel;
import java.util.*;

public final class HnPluginFragment {
    public record Listener(HnPluginFragment this$0) {}
    public HnControlCenterContainer controlCenterContainer;
    public GridTilesResult gridTilesResult;
    public boolean mIsListening=true;
    public Mode mLastHnMode=Mode.DEFAULT_MODE;
    public final Placement qsPlacementEx = new Placement();
    public void onDestroyView() {}
    public void setListening(boolean value) { mIsListening=value; }

    public enum Mode { DEFAULT_MODE, EDU }
    public static final class Model {
        public Context mContext;
        public Model(Context context) { mContext=context; }
        public int user, mCurrentUser;
        public final Model mHost=this, tilesInter=this, hnCurrentTilesInteractorEx=this, mHnCardFactory=this;
        public Mode mode=Mode.DEFAULT_MODE;
        public Mode getHnMode() { return mode; }
        public int getUserId() { return user; }
        public final Map<String,QSTile> borrowed=new HashMap<>();
        public final List<QSTile> created=new ArrayList<>();
        public final Set<String> denied=new HashSet<>(), unsupported=new HashSet<>();
        public Map<String,QSTile> getAllTilesMap() { return borrowed; }
        public boolean isSpecAvailable(String spec) { return !denied.contains(spec); }
        public boolean isBlacklistTile(String spec) { return "recorder".equals(spec); }
        public QSTile createTile(String spec) {
            if (unsupported.contains(spec)) return null;
            QSTile tile=new QSTile(spec);
            created.add(tile);
            return tile;
        }
        public QSTile getCardViewController(String spec) {
            if (unsupported.contains(spec)) return null;
            return borrowed.computeIfAbsent(spec,QSTile::new);
        }
    }

    public static final class Placement {
        public final List<TileGridItemContainer> built=new ArrayList<>();
        public String reject;
        public TileGridItemContainer createTileGridItemContainerBySpec(Context c, TileViewModel model) {
            String spec=model.spec().baseKey();
            if (spec.equals(reject)) throw new IllegalStateException("simulated host rejection");
            var tile=new TileGridItemContainer(c,spec,0,0);
            tile.tileViewModel=model;
            tile.spec=model.spec();
            int size=model.spec().size();
            tile.span=new TileGridItemContainer.Span(size==1||size==4?2:1,size==3||size==4?2:1);
            View face=tile.tileView;
            if (spec.startsWith("hncard(")) {
                tile.hnCardView=face;
                tile.tileView=null;
            }
            face.setOnClickListener(v -> model.tile().clicks++);
            face.setOnLongClickListener(v -> { model.tile().longClicks++; return true; });
            built.add(tile);
            return tile;
        }
    }
}
