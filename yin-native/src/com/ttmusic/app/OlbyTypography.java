package com.ttmusic.app;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.widget.TextView;

/** Reference typography metrics from the published Olbyine default theme.
 * Independent platform-native implementation using Android sans-serif and
 * its locale/OEM fallback. No packaged fonts or copied UI implementation. */
final class OlbyTypography {
    enum Role {
        DISPLAY_SMALL(34,40,700,-.6f),
        HEADLINE_MEDIUM(28,34,700,-.4f),
        HEADLINE_SMALL(24,30,700,-.3f),
        TITLE_LARGE(20,26,600,-.2f),
        TITLE_MEDIUM(16,22,600,0),
        TITLE_SMALL(15,20,500,0),
        BODY_LARGE(16,23,400,0),
        BODY_MEDIUM(14,20,400,0),
        BODY_SMALL(12.5f,17,400,0),
        LABEL_LARGE(14,18,600,0),
        LABEL_MEDIUM(12,16,500,.1f),
        LABEL_SMALL(11,14,600,.8f),
        OVERLINE(11,14,600,1.2f);

        final float size,line,tracking;
        final int weight;
        Role(float size,float line,int weight,float tracking){
            this.size=size;this.line=line;this.weight=weight;this.tracking=tracking;
        }
    }
    private OlbyTypography(){}
    static Role fromRequest(float size,boolean strong){
        if(size>=32)return Role.DISPLAY_SMALL;
        if(size>=28)return Role.HEADLINE_MEDIUM;
        if(size>=22)return Role.HEADLINE_SMALL;
        if(size>=19)return strong?Role.TITLE_LARGE:Role.BODY_LARGE;
        if(size>=16)return strong?Role.TITLE_MEDIUM:Role.BODY_LARGE;
        if(size>=15)return strong?Role.TITLE_SMALL:Role.BODY_MEDIUM;
        if(size>=13.5f)return strong?Role.LABEL_LARGE:Role.BODY_MEDIUM;
        if(size<=11f)return strong?Role.LABEL_SMALL:Role.BODY_SMALL;
        return strong?Role.LABEL_MEDIUM:Role.BODY_SMALL;
    }
    static Typeface typeface(int weight){
        Typeface face=Typeface.create("sans-serif",Typeface.NORMAL);
        if(Build.VERSION.SDK_INT>=28)return Typeface.create(face,weight,false);
        if(weight>=700)return Typeface.create("sans-serif",Typeface.BOLD);
        if(weight>=500)return Typeface.create("sans-serif-medium",Typeface.NORMAL);
        return face;
    }
    static void apply(TextView view,Role role){
        apply(view,role,0);
    }
    /** Keep car driving mode's existing legible physical text floor without
     * shrinking its touch target. SP remains Android font-scale aware. */
    static void apply(TextView view,Role role,float carMinSp){
        boolean car=CarUi.isEnabled(view.getContext());
        float size=car?Math.max(role.size,carMinSp):role.size;
        float line=role.line*size/role.size;
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);
        view.setTypeface(typeface(role.weight));
        view.setLetterSpacing(role.tracking/role.size);
        view.setIncludeFontPadding(false);
        int px=Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,line,view.getResources().getDisplayMetrics()));
        Paint.FontMetricsInt fm=view.getPaint().getFontMetricsInt();
        int natural=fm.descent-fm.ascent;
        // Fixed design line spacing must not clip OEM or CJK font fallback.
        int safe=Math.max(px,natural);
        if(Build.VERSION.SDK_INT>=28)view.setLineHeight(safe);
        else view.setLineSpacing(Math.max(0,safe-natural),1f);
    }
}