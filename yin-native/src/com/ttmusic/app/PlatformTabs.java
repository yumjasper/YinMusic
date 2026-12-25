package com.ttmusic.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Underline follows the selected source without changing the label geometry. */
final class PlatformTabs extends LinearLayout {
    private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selected=-1;
    private float center;
    private ValueAnimator slide;
    PlatformTabs(Context c) {
        super(c);
        setBaselineAligned(false);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(0,0,0,Ui.dp(c,6));
    }

    static TextView label(Context c,String name,boolean active) {
        TextView t=Ui.tv(c,name,15,active?Ui.PRIMARY:Ui.MUTED,true);
        Ui.oneLine(t);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(c,Ui.target(c)));
        t.setMinWidth(Ui.dp(c,Ui.target(c)));
        t.setPadding(Ui.dp(c,6),0,Ui.dp(c,6),0);
        t.setFocusable(true);
        Ui.styleAction(t,active?ActionColors.Role.ACCENT_TEXT:ActionColors.Role.SUBTLE);
        t.setSelected(active);
        return Motion.press(t);
    }

    static void select(TextView t,boolean active) {
        t.setSelected(active);
        Ui.styleAction(t,active?ActionColors.Role.ACCENT_TEXT:ActionColors.Role.SUBTLE);
        if(active && t.getParent() instanceof PlatformTabs) {
            PlatformTabs parent=(PlatformTabs)t.getParent();
            parent.move(parent.indexOfChild(t));
        }
    }

    private float target() {
        View v=getChildAt(selected);
        return v==null?0:(v.getLeft()+v.getRight())*.5f;
    }

    private void move(int index) {
        if(index==selected) {revealSelected();return;}
        selected=index;revealSelected();
        if(slide!=null) slide.cancel();
        if(!isLaidOut() || !isShown() || !Aura.motion()) {
            center=target();
            invalidate();
            return;
        }
        slide=ValueAnimator.ofFloat(center,target());
        slide.setDuration(245);
        slide.setInterpolator(Motion.EASE);
        slide.addUpdateListener(a->{center=(float)a.getAnimatedValue();invalidate();});
        slide.start();
    }

    private void revealSelected() {
        if(!(getParent() instanceof android.widget.HorizontalScrollView)||selected<0)return;
        android.widget.HorizontalScrollView host=(android.widget.HorizontalScrollView)getParent();
        post(()->{
            View v=getChildAt(selected);
            if(v==null)return;
            int x=v.getLeft(),r=v.getRight(),scroll=host.getScrollX();
            if(x<scroll)host.scrollTo(x,0);
            else if(r>scroll+host.getWidth())host.scrollTo(r-host.getWidth(),0);
        });
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
        super.onLayout(changed,l,t,r,b);
        for(int i=0;i<getChildCount();i++) if(getChildAt(i).isSelected()) selected=i;
        if(changed || slide==null || !slide.isRunning()) center=target();
        if(changed)revealSelected();
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if(selected<0) return;
        int half=Ui.dp(getContext(),12),height=Ui.dp(getContext(),3);
        float y=getHeight()-Ui.dp(getContext(),9);
        line.setColor(Ui.PRIMARY);
        c.drawRoundRect(center-half,y,center+half,y+height,height,height,line);
    }
}
