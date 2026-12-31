package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import static io.github.chaosz.harmonysystemui.ui.Ui.*;

/** The synthetic large-picture sample never reads a photo or grants storage access. */
final class NoticeArt extends View {
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mountains=new Path();
    private LinearGradient sky;
    NoticeArt(Context c) {
        super(c);
        setContentDescription(tr(c,"插画，湖面的夕阳","Illustration of sunset on a lake"));
        setBackground(round(c,10,0xffffffff));
        setClipToOutline(true);
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        sky=new LinearGradient(0,0,0,h,new int[]{0xff758dd6,0xffffc790,0xffffad78,0xff448ac0},
                new float[]{0,.5f,.56f,1},Shader.TileMode.CLAMP);
        mountains.reset();
        mountains.moveTo(-2,h*.23f);
        mountains.quadTo(w*.15f,h*.17f,w*.31f,h*.44f);
        mountains.quadTo(w*.42f,h*.37f,w*.56f,h*.52f);
        mountains.lineTo(w*.77f,h*.48f);
        mountains.quadTo(w*.84f,h*.32f,w,h*.30f);
        mountains.lineTo(w,h*.55f);
        mountains.lineTo(-2,h*.55f);
        mountains.close();
    }

    @Override protected void onDraw(Canvas c) {
        float w=getWidth(),h=getHeight();
        brush.setShader(sky);
        c.drawRect(0,0,w,h,brush);
        brush.setShader(null);
        brush.setColor(0xffffebbd);
        c.drawCircle(w*.66f,h*.42f,h*.155f,brush);
        brush.setColor(0xff415987);
        c.drawPath(mountains,brush);
        brush.setColor(0xceffdb9a);
        brush.setStrokeWidth(Math.max(h*.014f,1));
        brush.setStrokeCap(Paint.Cap.ROUND);
        for (int i=0;i<8;i++) {
            float center=w*.66f+(float)Math.sin(i*3.7)*h*.04f;
            float half=(11-i)*h*.012f;
            c.drawLine(center-half,h*(.59f+i*.044f),center+half,h*(.59f+i*.044f),brush);
        }
        brush.setColor(0xff24496e);
        c.drawOval(-w*.4f,h*.68f,w*.27f,h*1.58f,brush);
        c.drawOval(w*.79f,h*.82f,w*1.15f,h*1.23f,brush);
    }
}
