package io.github.chaosz.harmonysystemui.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import io.github.chaosz.harmonysystemui.core.Notices.Item;
import io.github.chaosz.harmonysystemui.core.Notices.Kind;
import static io.github.chaosz.harmonysystemui.ui.NoticeExamples.*;

/** Original local example icons. Real notifications keep their actual badge and origin. */
final class NoticeBadge extends View {
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Item item;
    private final LinearGradient gradient;
    private final Path line=new Path();
    private final int base;

    NoticeBadge(Context c, Item n) {
        super(c);
        item=n;
        setContentDescription(origin(c,n));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
        base=color(n);
        int start=switch(n.kind()) {
            case IMAGE -> 0xffff9155;
            case NORMAL, LONG, CUSTOM -> 0xff52bdff;
            case MEDIA -> 0xffff556c;
            case PROGRESS, ONGOING -> 0xff6fa5fa;
            case LIVE -> 0xffffcc41;
            case CALL, MESSAGE -> 0xff53d993;
        };
        gradient=new LinearGradient(6,0,21,34,start,base,Shader.TileMode.CLAMP);
        if(n.kind()==Kind.CALL) {
            line.moveTo(6,10);
            line.quadTo(5,7,10,6);
            line.lineTo(14,11);
            line.lineTo(11.5f,14);
            line.quadTo(12,17,18,20.5f);
            line.lineTo(21,18);
            line.lineTo(26,22);
            line.quadTo(25,28,20,26);
            line.quadTo(8,20,6,10);
            line.close();
        }
    }

    @Override protected void onDraw(Canvas c) {
        int save=c.save();
        c.scale(getWidth()/32f,getHeight()/32f);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(0xffffffff);
        brush.setShader(gradient);
        c.drawRoundRect(0,0,32,32,8,8,brush);
        brush.setShader(null);
        switch (item.kind()) {
            case CALL -> c.drawPath(line,brush);
            case MESSAGE -> {
                c.drawRoundRect(5,7,27,23,7,7,brush);
                c.drawArc(6,15,17,26,76,72,true,brush);
                brush.setColor(base);
                for(int x=11;x<=21;x+=5) c.drawCircle(x,15,1.45f,brush);
            }
            case IMAGE -> {
                for(int i=0;i<8;i++) {
                    brush.setColor(i%2==0?0xffffffff:0xc0ffffff);
                    c.drawOval(13.5f,5,18.5f,14,brush);
                    c.rotate(45,16,16);
                }
                c.drawCircle(16,16,2,brush);
            }
            case NORMAL -> {
                c.drawRoundRect(6,7,26,26,3,3,brush);
                brush.setColor(base);
                c.drawRect(6,11,26,13,brush);
                for(int y=16;y<23;y+=5) for(int x=11;x<=21;x+=5) c.drawCircle(x,y,1.5f,brush);
            }
            case LONG -> {
                c.drawCircle(16,14,8.5f,brush);
                c.drawArc(10,14,22,27,0,180,true,brush);
                brush.setColor(base);
                c.drawCircle(16,14,3.4f,brush);
            }
            case LIVE -> {
                brush.setStyle(Paint.Style.STROKE);
                brush.setStrokeWidth(2.3f);
                c.drawCircle(16,16,10,brush);
                c.drawLine(16,10,16,16,brush);
                c.drawLine(16,16,21,19,brush);
            }
            case MEDIA -> {
                c.drawOval(6,19,13,25,brush);
                c.drawOval(18,16,25,22,brush);
                brush.setStrokeWidth(2.4f);
                c.drawLine(12,10,12,22,brush);
                c.drawLine(24,7,24,19,brush);
                brush.setStrokeWidth(4);
                c.drawLine(13,10,23,7,brush);
            }
            case PROGRESS -> {
                c.drawRoundRect(5,8,15,18,2,2,brush);
                c.drawRoundRect(5,10,27,24,3,3,brush);
                brush.setColor(base);
                c.drawRoundRect(9,14,20,16,1,1,brush);
            }
            case ONGOING -> {
                brush.setStyle(Paint.Style.STROKE);
                brush.setStrokeWidth(2.6f);
                for(int r=6;r<18;r+=5) c.drawArc(16-r,24-r,16+r,24+r,228,84,false,brush);
                brush.setStyle(Paint.Style.FILL);
                c.drawCircle(16,24,2,brush);
            }
            case CUSTOM -> {
                c.drawRoundRect(7,6,25,23,4,4,brush);
                brush.setStrokeWidth(2.2f);
                c.drawLine(12,21,9,26,brush);
                c.drawLine(20,21,23,26,brush);
                brush.setColor(base);
                c.drawRoundRect(10,9,22,16,1,1,brush);
                c.drawCircle(11,19.5f,1.4f,brush);
                c.drawCircle(21,19.5f,1.4f,brush);
            }
        }
        c.restoreToCount(save);
    }
}
