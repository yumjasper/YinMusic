package com.ttmusic.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Official MingCute line/fill geometry with transparent tab selection feedback. */
final class BottomNavIcon extends View {
    private static final int HOME=0, SEARCH=1, CHARTS=2, PLAYLISTS=3, MINE=4;
    private final int destination, sizePx;
    private final Drawable outline, selectedShape;
    private int inactiveColor = 0xff626973;
    private int activeColor = 0xff235db8;
    private float selection = 0f;
    private boolean active;
    private ValueAnimator animator;

    BottomNavIcon(Context context, String key, int sizeDp) {
        super(context);
        destination = destination(key);
        sizePx = Math.max(1, Math.round(sizeDp * context.getResources().getDisplayMetrics().density));
        String name;
        switch(destination){
            case SEARCH:name="search";break;
            case CHARTS:name="chart";break;
            case PLAYLISTS:name="albums";break;
            case MINE:name="person";break;
            default:name="home";
        }
        outline=IconRegistry.drawable(context,name);
        selectedShape=IconRegistry.drawable(context,name+"-fill");
        setDuplicateParentStateEnabled(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static int destination(String key) {
        if ("search".equals(key)) return SEARCH;
        if ("charts".equals(key) || "chart".equals(key)) return CHARTS;
        if ("playlists".equals(key) || "albums".equals(key)) return PLAYLISTS;
        if ("mine".equals(key) || "person".equals(key)) return MINE;
        return HOME;
    }

    void setColors(int inactive, int active) {
        if (inactiveColor == inactive && activeColor == active) return;
        inactiveColor = inactive;
        activeColor = active;
        invalidate();
    }

    void setColor(int color) { setColors(color,color); }

    @Override public void setSelected(boolean selected) {
        setSelected(selected, true);
    }

    void setSelectedState(boolean selected, boolean animate) {
        setSelected(selected, animate);
    }

    void setSelected(boolean selected, boolean animate) {
        super.setSelected(selected);
        boolean motion = animate && isLaidOut() && isShown()
                && ValueAnimator.areAnimatorsEnabled()
                && !"off".equals(Prefs.get("motion","on"));
        if (active == selected && (animator != null || selection == (selected ? 1f : 0f))) {
            if (!motion && animator != null) {
                animator.cancel();
                animator = null;
                selection = selected ? 1f : 0f;
                invalidate();
            }
            return;
        }
        active = selected;
        if (animator != null) { animator.cancel(); animator = null; }
        float target = selected ? 1f : 0f;
        if (!motion || Math.abs(selection-target)<.001f) {
            selection = target;
            invalidate();
            return;
        }
        animator=ValueAnimator.ofFloat(selection,target);
        animator.setDuration(500L);
        animator.setInterpolator(Motion.EASE);
        animator.addUpdateListener(a -> {
            selection=(float)a.getAnimatedValue();
            if (a.getAnimatedFraction()>=1f) animator=null;
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) { animator.cancel(); animator = null; }
        selection=active ? 1f : 0f;
        super.onDetachedFromWindow();
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize(sizePx+getPaddingLeft()+getPaddingRight(),widthMeasureSpec),
                resolveSize(sizePx+getPaddingTop()+getPaddingBottom(),heightMeasureSpec));
    }

    private static int mix(int from,int to,float t) {
        return Color.argb(
                Math.round(Color.alpha(from)+(Color.alpha(to)-Color.alpha(from))*t),
                Math.round(Color.red(from)+(Color.red(to)-Color.red(from))*t),
                Math.round(Color.green(from)+(Color.green(to)-Color.green(from))*t),
                Math.round(Color.blue(from)+(Color.blue(to)-Color.blue(from))*t));
    }

    private static void glyph(Canvas canvas,Drawable drawable,int color,float opacity,int x,int y,int edge) {
        if(drawable==null||opacity<=0f)return;
        drawable.setTint(color);
        drawable.setAlpha(Math.round(255f*opacity));
        drawable.setBounds(x,y,x+edge,y+edge);
        drawable.draw(canvas);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width=getWidth()-getPaddingLeft()-getPaddingRight();
        float height=getHeight()-getPaddingTop()-getPaddingBottom();
        if(width<=0||height<=0)return;
        boolean motion=ValueAnimator.areAnimatorsEnabled()&&!"off".equals(Prefs.get("motion","on"));
        float scale=motion?1f+.025f*selection:1f;
        if(motion&&(isPressed() || (getParent() instanceof View && ((View)getParent()).isPressed())))scale*=.95f;
        int edge=Math.max(1,Math.round(Math.min(sizePx,Math.min(width,height))*scale));
        int x=Math.round(getPaddingLeft()+(width-edge)/2f);
        int y=Math.round(getPaddingTop()+(height-edge)/2f);
        int color=mix(inactiveColor,activeColor,selection);
        glyph(canvas,outline,color,1f-selection,x,y,edge);
        glyph(canvas,selectedShape,color,selection,x,y,edge);
    }
}