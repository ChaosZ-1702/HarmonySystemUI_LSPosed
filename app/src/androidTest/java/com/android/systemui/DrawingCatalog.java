package com.android.systemui;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import java.util.ArrayList;

/** Resources local to synthetic UI trees. The system image is untouched. */
public final class DrawingCatalog {
    private DrawingCatalog() { }
    private static final String PACKAGE = "com.android.systemui";
    private static final int BASE = 0x6b000000;
    private static final ArrayList<String> entries = new ArrayList<>();
    public static int id(String key) {
        if (!entries.contains(key)) entries.add(key);
        return BASE + entries.indexOf(key);
    }

    @SuppressWarnings("deprecation")
    private static final class Catalog extends Resources {
        Catalog(Resources r) { super(r.getAssets(),r.getDisplayMetrics(),r.getConfiguration()); }
        @Override public int getIdentifier(String name,String type,String pkg) {
            if (PACKAGE.equals(pkg) && "id".equals(type)) return id(name);
            return super.getIdentifier(name,type,pkg);
        }
        private boolean ours(int value) { return value>=BASE && value-BASE<entries.size(); }
        @Override public String getResourcePackageName(int v) {
            return ours(v) ? PACKAGE : super.getResourcePackageName(v);
        }
        @Override public String getResourceTypeName(int v) {
            return ours(v) ? "drawable" : super.getResourceTypeName(v);
        }
        @Override public String getResourceEntryName(int v) {
            return ours(v) ? entries.get(v-BASE) : super.getResourceEntryName(v);
        }
    }

    public static Context synthetic(Context base) {
        var r = new Catalog(base.getResources());
        return new ContextWrapper(base) {
            @Override public Resources getResources() { return r; }
        };
    }
}
