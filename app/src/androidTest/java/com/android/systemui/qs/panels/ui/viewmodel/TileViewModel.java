package com.android.systemui.qs.panels.ui.viewmodel;

import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.qs.pipeline.shared.TileSpec;
public record TileViewModel(QSTile tile,TileSpec spec,android.content.Context context) {}
