package io.github.chaosz.harmonysystemui.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Effects;
import java.util.HashSet;
import java.util.function.BiConsumer;

public final class ToggleLab {
    public static void run(Activity ctx, BiConsumer<Boolean,String> check) {
        boolean local;
        try (var input = ctx.getAssets().open("toggles.bin")) { local = input.read() != -1; }
        catch (java.io.IOException e) { local = false; }
        check.accept(ToggleSymbols.count()==(local ? 24 : 0),"toggle catalog size");
        Bitmap sample = Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sample);
        canvas.scale(4,4);
        Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
        var seen = new HashSet<ToggleSymbols.Clip>();
        int frames = 0;
        for (Key key : Key.values()) {
            TileShape shape = new TileShape(key);
            for (int i = 0; i < 4; i++) {
                boolean dark = i>=2, on = (i&1)!=0;
                sample.eraseColor(0);
                int ink = on ? 0xffffffff : 0xff101318;
                shape.draw(canvas,ink,on,dark);
                int count = 0;
                for (int x=0;x<96;x++) for (int y=0;y<96;y++) if (sample.getPixel(x,y)==ink) count++;
                check.accept(count>32, "visible fallback or mask "+key+"/"+i+" pixels "+count);
                var clip = ToggleSymbols.clip(key,on,dark);
                if (clip==null || !seen.add(clip)) continue;
                check.accept(Effects.feedbackMs(key,on,dark)==Math.round(clip.length()*(1000f/60)),"clip duration");
                var player = new ToggleSymbols.Player(clip);
                Bitmap out = Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);
                Canvas timeline = new Canvas(out);
                timeline.scale(4,4);
                brush.setColor(ink);
                boolean changed=false;
                try (player) {
                    for(int f=0;f<clip.length();++f) {
                        check.accept(player.seek((f+.5f)/clip.length()), "valid alpha frame");
                        out.eraseColor(0);
                        clip.paint(timeline,brush,player);
                        if (!out.sameAs(sample)) changed=true;
                        frames++;
                    }
                    check.accept(out.sameAs(sample),"animation finishes on stable frame");
                    check.accept(changed,"animation has distinct frames");
                }
                check.accept(!player.seek(0), "cancel releases frame decoder");
                out.recycle();
            }
        }
        sample.recycle();
        check.accept(seen.size()==ToggleSymbols.count() && frames==(local ? 1060 : 0),"unique frames");
    }
}
