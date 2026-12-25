package com.ttmusic.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/** Optical material: one continuous, neutral 8% group for the visible content page. */
final class LibraryChrome {
    private LibraryChrome() {}
    static void title(LinearLayout parent,String legacyKicker,String label) {
        
        Context c=parent.getContext();
        TextView heading=Ui.pageTitle(c,label);
        heading.setTag("page-heading");
        if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        heading.setPadding(0,0,0,Ui.dp(c,16));
        parent.addView(heading,Ui.match());
    }
    /** Exactly one actual optical container on each visible content page. */
    static void group(View view) {
        
        Ui.panel(view,24,.08f,true);
        view.setElevation(0f);view.setTranslationZ(0f);
        // The rounded optical drawable owns the group edge and separate shadow.
        // Avoid extra native elevation or row-level glass surfaces.
    }
    static int dividerColor() {
        return Ui.STROKE;
    }
    static View divider(Context c) {
        
        View line=new View(c);
        line.setBackgroundColor(dividerColor());
        LinearLayout.LayoutParams lp=Ui.lp(-1,Ui.dp(c,1));
        lp.leftMargin=Ui.dp(c,16);lp.rightMargin=Ui.dp(c,16);
        line.setLayoutParams(lp);return line;
    }
    static void list(ListView list) {
        Ui.styleList(list,true);
        {
            Context c=list.getContext();
            // styleList owns the standard 24dp/8% material; content stays inside
            // it. The physical shadow belongs to GlassVisuals' optical overlay.
            list.setElevation(0f);list.setTranslationZ(0f);
            list.setDivider(new android.graphics.drawable.InsetDrawable(
                    new ColorDrawable(dividerColor()),Ui.dp(c,16),0,Ui.dp(c,16),0));
            list.setDividerHeight(Ui.dp(c,1));
            list.setPadding(0,Ui.dp(c,8),0,Ui.dp(c,8));
        }
    }
    static void songRow(LinearLayout row,boolean playlist) {
        
        Context c=row.getContext();
        row.setPadding(Ui.dp(c,16),Ui.dp(c,8),Ui.dp(c,8),Ui.dp(c,8));
        row.setMinimumHeight(Math.max(Ui.dp(c,Ui.target(c)),(CarUi.isEnabled(c)||playlist?Ui.rowCover(c,playlist):Ui.dp(c,44))+Ui.dp(c,16)));
    }
    static TextView more(Context c,String label) {
        TextView icon=Ui.icon(c,"more",label,Ui.MUTED,21);
        {
            Ui.glassRow(icon);
            icon.setElevation(0f);icon.setTranslationZ(0f);
            icon.setFocusable(true);
        }
        return icon;
    }
    static TextView info(Context c,String label) {
        TextView t=Ui.tv(c,label,14,Ui.MUTED,false);
        t.setPadding(0,Ui.dp(c,8),0,Ui.dp(c,8));
        t.setMaxLines(3);
        return t;
    }
    static LinearLayout state(Context c,String headline,String explanation, String retry,Runnable action) {
        LinearLayout panel=Ui.col(c);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(Ui.dp(c,16),Ui.dp(c,24),Ui.dp(c,16),Ui.dp(c,24));
        TextView title=Ui.tv(c,headline,24,Ui.TEXT,true);title.setGravity(Gravity.CENTER);
        panel.addView(title,Ui.match());
        TextView body=Ui.tv(c,explanation,14,Ui.MUTED,false);body.setGravity(Gravity.CENTER);
        body.setPadding(0,Ui.dp(c,8),0,Ui.dp(c,8));
        panel.addView(body,Ui.match());
        if(retry!=null&&action!=null){
            TextView button=Ui.action(c,retry,ActionColors.Role.TERTIARY,false);
            button.setOnClickListener(v->action.run());
            LinearLayout.LayoutParams lp=Ui.lp(-2,-2);lp.topMargin=Ui.dp(c,8);
            panel.addView(button,lp);
        }
        return panel;
    }
    static ImageView art(Context c,int sizeDp) {
        ImageView image=new ImageView(c);
        image.setLayoutParams(Ui.lp(Ui.dp(c,sizeDp),Ui.dp(c,sizeDp)));
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }
}


