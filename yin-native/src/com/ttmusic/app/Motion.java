package com.ttmusic.app;

import android.animation.*;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Single timing curve, press feedback independent from page alpha and translation. */
final class Motion {
    static final PathInterpolator EASE=new PathInterpolator(.16f,1f,.3f,1f);
    private Motion() {}

    static <T extends View> T press(T v) {
        return attach(v,false);
    }
    static <T extends View> T pressRow(T v) { return attach(v,true); }
    private static <T extends View> T attach(T v,boolean row) {
        configure(v,row);
        v.setOnTouchListener((button,event)->{
            if (event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN) configure(button,row);
            return false; // ListView can still intercept scroll; clicks and long presses remain native.
        });
        return v;
    }

    private static void configure(View v,boolean row) {
        if (!Aura.motion()) {
            v.setStateListAnimator(null);
            v.setScaleX(1); v.setScaleY(1);
            return;
        }
        if(v.getStateListAnimator()!=null) return;
        StateListAnimator states=new StateListAnimator();
        states.addState(new int[]{android.R.attr.state_enabled,android.R.attr.state_pressed},scale(row?.995f:.985f,500));
        states.addState(new int[]{},scale(1,500));
        v.setStateListAnimator(states);
    }

    private static Animator scale(float to,long ms) {
        ObjectAnimator a=ObjectAnimator.ofPropertyValuesHolder((Object)null,
                PropertyValuesHolder.ofFloat(View.SCALE_X,to),PropertyValuesHolder.ofFloat(View.SCALE_Y,to));
        a.setInterpolator(EASE);
        a.setDuration(ms);
        return a;
    }

    static void page(View page,boolean selected,boolean animate,int direction) {
        page.animate().cancel();
        if(!animate || !Aura.motion()) {
            page.setVisibility(selected ? View.VISIBLE : View.GONE);
            page.setAlpha(1);
            page.setTranslationX(0);
            return;
        }
        if(selected) {
            if (page.getVisibility()!=View.VISIBLE) {
                page.setAlpha(0);
                page.setTranslationX(Ui.dp(page.getContext(),12)*direction);
            }
            page.setVisibility(View.VISIBLE);
            page.animate().alpha(1).translationX(0).setDuration(500).setInterpolator(EASE).start();
        } else if (page.getVisibility()==View.VISIBLE) {
            page.animate().alpha(0).translationX(-direction*Ui.dp(page.getContext(),7))
                    .setDuration(500).setInterpolator(EASE).withEndAction(()->{
                        page.setVisibility(View.GONE);
                        page.setAlpha(1);
                        page.setTranslationX(0);
                    }).start();
        }
    }
}
