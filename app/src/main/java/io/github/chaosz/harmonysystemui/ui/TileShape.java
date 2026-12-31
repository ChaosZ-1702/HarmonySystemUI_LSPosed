package io.github.chaosz.harmonysystemui.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import io.github.chaosz.harmonysystemui.core.Controls.Key;

/** Shared renderer. Coordinates are in a 24-unit square, centered at (12,12). */
public final class TileShape {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path(), solid = new Path();

    private Key key;
    private TileGlyph.Action transport;

    public TileShape(Key key) { set(key); }

    public TileShape(TileGlyph.Action action) {
        switch (action) {
            case EDIT -> {
                poly(4,16, 16.8f,3.2f, 20.8f,7.2f, 8,20, 3,21, 4,16);
                poly(14,6, 18,10); poly(13,20, 21,20);
            }
            case CLOSE -> { poly(5,5, 19,19); poly(5,19, 19,5); }
            case UNDO -> {
                poly(9,4,3,10,9,16);
                outline.moveTo(4,10); outline.lineTo(13,10); outline.quadTo(21,10,21,19);
            }
            case RESET -> {
                outline.addArc(4,4,20,20,196,313);
                poly(4,3,4,10,11,10); poly(12,8,12,13,15,15);
            }
            case DOWN -> poly(5,9, 12,16, 19,9);
            case UP -> poly(5,15, 12,8, 19,15);
            case PREV, PLAY, NEXT -> {
                transport = action;
                solid.moveTo(4,5);
                solid.quadTo(4,1.6f,7.2f,3.4f);
                solid.lineTo(19.6f,10.4f);
                solid.quadTo(22.2f,12,19.6f,13.6f);
                solid.lineTo(7.2f,20.6f);
                solid.quadTo(4,22.4f,4,19);
                solid.close();
            }
            case PAUSE -> { transport = action; bar(4,3,9.6f,21); bar(14.4f,3,20,21); }
            case ROUTE -> {
                outline.addRoundRect(2,4,22,16,3,3, Path.Direction.CW);
                fill(6,21, 12,13, 18,21);
            }
            case MORE -> { for (int x = 5; x < 22; x += 7) dot(x,12,1.8f); }
            case CLEAR -> { poly(4,6, 20,6); poly(9,3, 15,3); poly(6,9, 7,21, 17,21, 18,9);
                poly(10,10,10,17); poly(14,10,14,17); }
            case REPLY -> { poly(9,4, 3,10, 9,16); outline.moveTo(4,10); outline.quadTo(21,8,21,20); }
            case LOCK -> { box(5,10,19,21,3); outline.addArc(8,2,16,12,180,180);
                poly(8,7,8,10); poly(16,7,16,10); poly(12,14,12,17); }
            case CHECK -> poly(3,12, 9,18, 21,6);
            case PLUS -> { poly(4,12,20,12); poly(12,4,12,20); }
        }
    }

    {
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
        brush.setStrokeWidth(1.85f);
    }

    void set(Key key) {
        this.key = key;
        this.transport = null;
        outline.rewind();
        solid.rewind();
        switch (key) {
            case WIFI -> {
                for (int r = 8; r <= 18; r += 5) outline.addArc(12-r,21-r,12+r,21+r, -127,74);
                dot(12,18.3f,1.8f);
            }
            case BLUETOOTH -> poly(5,6, 17,17, 11,22, 11,2, 17,7, 5,18);
            case MEDIA -> { poly(9,17, 9,6, 20,3, 20,15); dot(6,17,3.5f); dot(17,15,3.5f); }
            case DEVICE -> { box(3,3,21,15,3); poly(8,20,16,20); poly(12,15,12,20); }
            case BRIGHTNESS -> {
                ring(12,12,5);
                for (int i = 0; i < 8; i++) {
                    float x = (float) Math.cos(i * Math.PI / 4), y = (float) Math.sin(i * Math.PI / 4);
                    poly(12+x*8,12+y*8,12+x*10,12+y*10);
                }
            }
            case VOLUME, RING -> {
                fill(3,9, 7,9, 13,4, 13,20, 7,15, 3,15);
                outline.addArc(9,7,18,17,-45,90);
                outline.addArc(5,3,22,21,-43,86);
            }
            case FLASH -> {
                poly(6,4, 18,4, 18,8, 15,12, 15,21, 9,21, 9,12, 6,8, 6,4);
                poly(6,8,18,8); poly(12,13,12,15);
            }
            case ROTATE -> {
                outline.addArc(2,2,22,22, 194,105); outline.addArc(2,2,22,22,14,105);
                poly(2,5,2,10,7,10); poly(17,14,22,14,22,19);
                poly(8,10,11,7,16,13,13,16,8,10);
            }
            case SCAN -> {
                poly(3,9,3,4,8,4); poly(16,4,21,4,21,9); poly(3,15,3,20,8,20);
                poly(16,20,21,20,21,15); poly(4,12,20,12);
            }
            case SHARE -> {
                ring(6,12,3); ring(17,5,3); ring(17,19,3);
                poly(8.5f,10.5f,14.5f,6.5f); poly(8.5f,13.5f,14.5f,17.5f);
            }
            case AIRPLANE -> fill(11,3,13,3,14,10,22,14,22,16,14,14,14,19,17,21,17,22,
                    12,21,7,22,7,21,10,19,10,14,2,16,2,14,10,10);
            case DATA -> { poly(7,20,7,4,3,8); poly(17,4,17,20,21,16); }
            case HOTSPOT -> {
                dot(12,12,2);
                for (int r = 6; r <= 10; r += 4) {
                    outline.addArc(12-r,12-r,12+r,12+r,-53,106);
                    outline.addArc(12-r,12-r,12+r,12+r,127,106);
                }
            }
            case SCREENSHOT -> {
                poly(6,2,6,15,7,17,22,17); poly(2,6,16,6,18,8,18,22);
                poly(11,13,14,10);
            }
            case RECORD -> { ring(12,12,9); dot(12,12,4); }
            case CAST -> {
                poly(3,8,3,4,21,4,21,19,16,19);
                outline.addArc(-3,14,9,26,-90,90); outline.addArc(-7,10,13,30,-90,90); dot(3,20,1.5f);
            }
            case LOCATION -> {
                outline.moveTo(12,22); outline.cubicTo(-14,-4,38,-4,12,22); ring(12,10,2.5f);
            }
            case NFC -> { box(3,3,21,21,5); poly(8,16,8,8,16,16,16,8); }
            case EYE -> { outline.moveTo(2,12); outline.quadTo(12,-2,22,12);
                outline.quadTo(12,26,2,12); ring(12,12,3.5f); }
            case DARK -> { ring(12,12,9); solid.addArc(3,3,21,21,-90,180); }
            case SAVE -> { box(2,6,20,18,4); poly(22,10,22,14); fill(12,7,7,13,10,13,10,17,15,11,12,11); }
            case DND -> { ring(12,12,9.5f); poly(7,12,17,12); }
            case READING -> { poly(3,4,12,6,21,4,21,18,12,20,3,18,3,4); poly(12,6,12,20); }
            case TIMER -> { ring(12,13.5f,8); poly(10,2,14,2); poly(12,13.5f,15,10); }
            case CALCULATOR -> {
                box(5,2,19,22,3); poly(8,7,16,7);
                for (int x = 9; x < 16; x += 6) for (int y = 12; y <= 17; y+=5) dot(x,y,1.3f);
            }
            case MEMO -> { poly(4,9,4,15); poly(8,5,8,19); poly(12,2,12,22); poly(16,7,16,17); poly(20,10,20,14); }
        }
    }

    private void box(float l, float t, float r, float b, float radius) {
        outline.addRoundRect(l,t,r,b,radius,radius,Path.Direction.CW);
    }
    private void bar(float l, float t, float r, float b) { solid.addRoundRect(l,t,r,b,1,1,Path.Direction.CW); }
    private void poly(float... pts) { trace(outline, pts); }
    private void fill(float... pts) { trace(solid, pts); solid.close(); }
    private static void trace(Path shape, float[] pts) {
        shape.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i+=2) shape.lineTo(pts[i], pts[i+1]);
    }
    private void ring(float x, float y, float r) { outline.addCircle(x,y,r,Path.Direction.CW); }
    private void dot(float x, float y, float r) { solid.addCircle(x,y,r,Path.Direction.CW); }

    public void draw(Canvas canvas, int color, boolean on, boolean dark) {
        paint(canvas, color, on, dark, null);
    }

    void paint(Canvas canvas, int color, boolean on, boolean dark, ToggleSymbols.Player player) {
        brush.setColor(color);
        if (transport != null) {
            brush.setStyle(Paint.Style.FILL);
            if (transport == TileGlyph.Action.PLAY || transport == TileGlyph.Action.PAUSE) {
                symbol(canvas, transport == TileGlyph.Action.PLAY ? "play_fill" : "pause_fill", 0, 0, 24);
            } else {
                // AnimationIconLocal, default phone center. The small triangle begins outside
                // the resting clip. Both triangles share the play symbol. Keep the native direction.
                int save = canvas.save();
                if (transport == TileGlyph.Action.PREV) canvas.rotate(180,12,12);
                canvas.scale(1.2f,1.2f,12,12);
                canvas.translate(1.75f,1.75f);
                canvas.clipRect(0,0,20.5f,20.5f);
                symbol(canvas,"play_fill",20.6f,7.85f,4.8f);
                symbol(canvas,"play_fill",3,2.25f,16);
                canvas.drawRoundRect(18,4.25f,20,16.25f,1,1,brush);
                canvas.restoreToCount(save);
            }
            return;
        }
        ToggleSymbols.Clip clip = ToggleSymbols.clip(key, on, dark);
        if (clip != null) {
            clip.paint(canvas,brush,player);
            return;
        }
        brush.setStyle(Paint.Style.STROKE);
        canvas.drawPath(outline, brush);
        brush.setStyle(Paint.Style.FILL);
        canvas.drawPath(solid, brush);
    }

    private void symbol(Canvas canvas, String name, float x, float y, float side) {
        int color = brush.getColor();
        if (Glyphs.draw(canvas,brush,name,false,x,y,side,side,color,color,1)) return;
        int save = canvas.save();
        canvas.translate(x,y);
        canvas.scale(side / 24,side / 24);
        canvas.drawPath(solid,brush);
        canvas.restoreToCount(save);
    }
}
