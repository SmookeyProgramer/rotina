package br.com.rotina.android;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Traços vetoriais em uma grade de 24 unidades. */
final class Emblem extends Drawable {
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int symbol;
    Emblem(int symbol, int color, int size) {
        this.symbol=symbol;
        pen.setStrokeWidth(1.5f);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setColor(color);
        pen.setStyle(Paint.Style.STROKE);
        setBounds(0,0,size,size);
    }
    @Override public void draw(Canvas c){
        Rect r=getBounds();
        c.save();
        c.translate(r.left,r.top);
        c.scale(r.width()/24f,r.height()/24f);
        switch(symbol){
            case 0:
                c.drawRoundRect(3,5,21,21,3,3,pen);
                c.drawLines(new float[]{7,3,7,7,17,3,17,7,3,10,21,10,8,15,11,15},pen);
                break;
            case 1:
                c.drawLines(new float[]{4,20,4,12,10,20,10,4,16,20,16,10,22,20,22,7},pen);
                break;
            case 2:
                for(int y:new int[]{7,17}) c.drawLines(new float[]{2,y,4,y+2,4,y+2,8,y-3,12,y,22,y},pen);
                break;
            case 3:
                c.drawCircle(12,12,9,pen);
                c.drawLines(new float[]{12,6,12,12,12,12,16,14},pen);
                break;
            case 4:
                for(int i=5;i<=19;i+=7)c.drawCircle(i,12,1,pen);
                break;
            default:
                c.drawLines(new float[]{4,2,20,2,4,22,20,22,6,4.5f,18,4.5f,6,19.5f,18,19.5f},pen);
                Path glass=new Path();
                glass.moveTo(6,5);glass.cubicTo(6,9,11,10,11,12);glass.cubicTo(11,14,6,15,6,19);
                glass.moveTo(18,5);glass.cubicTo(18,9,13,10,13,12);glass.cubicTo(13,14,18,15,18,19);
                c.drawPath(glass,pen);
                c.drawLines(new float[]{10,7,14,7,10,17,14,17},pen);
        }
        c.restore();
    }
    @Override public void setAlpha(int alpha){pen.setAlpha(alpha);}
    @Override public void setColorFilter(ColorFilter filter){pen.setColorFilter(filter);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
