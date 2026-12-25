package com.ttmusic.app;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** A mutable tint/size wrapper around official SVG-derived native vectors.
 * Each instance owns its own drawable state. No geometry is constructed here. */
final class UiIcon extends Drawable {
    private final String key;
    private final int size;
    private Drawable vector;
    private int ink, alpha=255;
    private ColorFilter filter;
    private ColorStateList stateColors;

    UiIcon(String key,int color,int size) {
        this.key=key; this.size=size; this.ink=color;
        if(App.get()!=null) vector=IconRegistry.drawable(App.get(),key);
        apply();
    }
    private void apply() {
        if(vector==null)return;
        vector.setTint(ink);
        vector.setAlpha(alpha);
        if(filter!=null)vector.setColorFilter(filter);
        vector.setBounds(getBounds());
    }
    String glyph(){return key;}
    int ink(){return ink;}
    void color(int value){
        if(ink==value)return;
        ink=value;
        if(vector!=null)vector.setTint(ink);
        invalidateSelf();
    }
    void stateColors(ColorStateList colors){stateColors=colors;onStateChange(getState());}
    @Override public boolean isStateful(){return stateColors!=null&&stateColors.isStateful();}
    @Override protected boolean onStateChange(int[] state){
        if(stateColors==null)return false;
        int next=stateColors.getColorForState(state,stateColors.getDefaultColor());
        if(next==ink)return false;
        color(next);return true;
    }
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    @Override public int getAlpha(){return alpha;}
    @Override public void setAlpha(int alpha){
        this.alpha=Math.max(0,Math.min(255,alpha));
        if(vector!=null)vector.setAlpha(this.alpha);
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter filter){
        this.filter=filter;
        if(vector!=null)vector.setColorFilter(filter);
        invalidateSelf();
    }
    @Override protected void onBoundsChange(Rect bounds){
        if(vector!=null)vector.setBounds(bounds);
    }
    @Override public void draw(Canvas canvas){
        if(vector==null && App.get()!=null){vector=IconRegistry.drawable(App.get(),key);apply();}
        if(vector!=null)vector.draw(canvas);
    }
}