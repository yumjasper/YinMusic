package com.ttmusic.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.widget.ImageView;

/** The shared rounded album-art surface; optical material is owned by the surrounding UI. */
final class Turntable extends ImageView {
    private final Path squareClip=new Path();
    private final RectF squareBounds=new RectF();
    private int squareWidth=-1,squareHeight=-1;
    private float squareRadius=-1,squareInset=-1;
    Turntable(Context c){
        super(c);
        setTag(R.drawable.ic_note,Boolean.TRUE);
    }
    void play(boolean on){invalidate();}
    @Override protected void onDraw(Canvas c){
        if(Math.min(getWidth(),getHeight())<2)return;
        float inset=Ui.dp(getContext(),4),radius=Ui.dp(getContext(),24);
        if(squareWidth!=getWidth()||squareHeight!=getHeight()||squareRadius!=radius||squareInset!=inset){
            squareWidth=getWidth();squareHeight=getHeight();squareRadius=radius;squareInset=inset;
            squareBounds.set(inset,inset,getWidth()-inset,getHeight()-inset);
            squareClip.reset();squareClip.addRoundRect(squareBounds,radius,radius,Path.Direction.CW);
        }
        if(squareBounds.width()<=0||squareBounds.height()<=0)return;
        c.save();c.clipPath(squareClip);c.drawColor(Ui.SURFACE2);super.onDraw(c);c.restore();
    }
}
