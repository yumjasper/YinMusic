package com.ttmusic.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.WindowInsetsController;

/** Native visual preferences. No ROM reflection, framework overrides or network access. */
final class SystemSkin {
    static final String[] KEYS={"glass","classic"};
    static final String[] LABELS={"液态玻璃","经典"};
    static final String[] APPEARANCE_KEYS={"system","light","dark"};
    static final String[] APPEARANCE_LABELS={"跟随系统","亮色","暗色"};
    private static boolean resolvedLight=true;
    private static String active="glass";
    private SystemSkin(){}

    private static void migrate(){
        if("220".equals(Prefs.get("skinMigration","")))return;
        String old=Prefs.get("systemSkin","glass"),oldMode=Prefs.get("glassAppearance","system");
        String existing=Prefs.get("uiAppearance","");
        // Keep the previous preference records; obsolete OEM visual types are not selectable.
        Prefs.put("legacySystemSkin220",old);
        Prefs.put("legacyGlassAppearance220",oldMode);
        Prefs.put("systemSkin",AppearancePolicy.skin(old));
        Prefs.put("uiAppearance",AppearancePolicy.migratedMode(old,oldMode,existing));
        Prefs.put("skinMigration","220");
    }
    static int choice(){migrate();return "classic".equals(Prefs.get("systemSkin","glass"))?1:0;}
    static String resolved(){return KEYS[choice()];}
    static String label(){return LABELS[choice()];}
    static void selectStyle(int i,Runnable changed){
        if(i<0||i>=KEYS.length||i==choice())return;
        Prefs.put("systemSkin",KEYS[i]);if(changed!=null)changed.run();
    }
    static void choose(Activity activity,Runnable changed){
        new MusicDialog(activity).setTitle("界面风格").setSingleChoiceItems(LABELS,choice(),(dialog,i)->{
            dialog.dismiss();selectStyle(i,changed);
        }).setNegativeButton("取消",null).show();
    }
    /** Both supported themes share one complete product layout. */
    static boolean sharedLayout(){return true;}
    /** Legacy name means common structure, NEVER permission to draw glass. */
    static boolean custom(){return sharedLayout();}
    static boolean glass(){return "glass".equals(active);}
    // Old method names remain source-compatible; these no longer resolve to playable visual skins.
    static boolean hyper(){return false;}
    static boolean colorOs(){return false;}
    static boolean light(){return resolvedLight;}
    static boolean glassLight(){return glass()&&light();}
    static int appearanceChoice(){
        migrate();String stored=AppearancePolicy.mode(Prefs.get("uiAppearance","system"));
        for(int i=0;i<APPEARANCE_KEYS.length;i++)if(APPEARANCE_KEYS[i].equals(stored))return i;
        return 0;
    }
    static String appearanceLabel(){int i=appearanceChoice();return i==0?APPEARANCE_LABELS[0]+" · "+(light()?APPEARANCE_LABELS[1]:APPEARANCE_LABELS[2]):APPEARANCE_LABELS[i];}
    static void selectAppearance(int i,Runnable changed){
        if(i<0||i>=APPEARANCE_KEYS.length||i==appearanceChoice())return;
        Prefs.put("uiAppearance",APPEARANCE_KEYS[i]);if(changed!=null)changed.run();
    }
    static void chooseAppearance(Activity activity,Runnable changed){
        new MusicDialog(activity).setTitle("昼夜外观").setSingleChoiceItems(APPEARANCE_LABELS,appearanceChoice(),(dialog,i)->{
            dialog.dismiss();selectAppearance(i,changed);
        }).setNegativeButton("取消",null).show();
    }
    static void resolve(Context context){
        active=resolved();resolvedLight=AppearancePolicy.light(APPEARANCE_KEYS[appearanceChoice()],CarUi.night(context));
    }
    /** User's 260-line optical contract. Raw moon-steel is structural; functional ink is contrast-safe. */
    static void apply(boolean night){
        if(light()){
            // Light is a separately balanced pearl/daylight design, not a color inversion.
            Ui.BG=0xffedf1f5;Ui.SURFACE=0xfff2f5f8;Ui.SURFACE2=0xffdce5ee;
            Ui.STROKE=0xff9cabc0;Ui.PRIMARY=0xff365675;Ui.TINT=0xffdce5ee;
            Ui.TEXT=0xff152334;Ui.MUTED=0xff3b526c;Ui.PRIMARY_DARK=Color.WHITE;
            Ui.DANGER=0xff303f50;Ui.WARN=0xff3b526c;Ui.BLUE=0xff365675;Ui.ROSE=0xffdce5ee;
            Ui.CTA=Ui.SURFACE2;Ui.ON_CTA=Ui.TEXT;
        }else{
            // Document Night Deep #060a13, Night #0b1322, Night Steel #16233a, Moon Steel #33517a.
            Ui.BG=0xff0b1322;Ui.SURFACE=0xff16233a;Ui.SURFACE2=0xff16233a;
            Ui.STROKE=0xff33517a;Ui.PRIMARY=0xffb7cce6;Ui.TINT=0xff243750;
            Ui.TEXT=Color.WHITE;Ui.MUTED=0xffb7cce6;Ui.PRIMARY_DARK=0xff060a13;
            Ui.DANGER=0xfff0f4fa;Ui.WARN=0xffb7cce6;Ui.BLUE=0xff7c9cc4;Ui.ROSE=0xff16233a;
            Ui.CTA=Ui.SURFACE2;Ui.ON_CTA=Ui.TEXT;
        }
    }
    static int cardRadius(){return 24;}
    static int controlRadius(int original){return original>=32?Math.min(36,original):16;}
    static int coverRadius(int original){return original>=24?24:Math.max(12,Math.min(16,original));}
    static int playFill(boolean night){return Ui.CTA;}
    static int playInk(boolean night){return Ui.ON_CTA;}
    /** Classic: one opaque solid actual-cover-derived color; no gradient,
     * dynamic shader, backdrop blur, lens or optical shadows. */
    static int classicPlayerBackground(Bitmap image){
        if(image==null||image.isRecycled())return Ui.BG;
        try{
            int[] palette=AlbumTheme.extract(image);
            if(palette==null||palette.length<2)return Ui.BG;
            return AlbumTheme.mix(Ui.BG,palette[1],light()?.23f:.34f)|0xff000000;
        }catch(RuntimeException|OutOfMemoryError unavailable){return Ui.BG;}
    }
    static GradientDrawable playerSurface(Bitmap image,boolean night){
        GradientDrawable d=new GradientDrawable();d.setColor(classicPlayerBackground(image));return d;
    }
    /** Public, app-local edge-to-edge setup; the background draws through both system bars. */
    static void glassWindow(Activity a) {
        android.view.Window w=a.getWindow();View decor=w.getDecorView();
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS|android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if(Build.VERSION.SDK_INT>=30)w.setDecorFitsSystemWindows(false);
        else decor.setSystemUiVisibility(decor.getSystemUiVisibility()|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        w.setStatusBarColor(Color.TRANSPARENT);w.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29){w.setStatusBarContrastEnforced(false);w.setNavigationBarContrastEnforced(false);}
        if(Build.VERSION.SDK_INT>=28){android.view.WindowManager.LayoutParams attrs=w.getAttributes();attrs.layoutInDisplayCutoutMode=android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;w.setAttributes(attrs);}
        bars(a,light());
    }
    static void glassInsets(Activity a,View root,int left,int top,int right,int bottom,boolean imeResize) {
        glassWindow(a);
        root.setFitsSystemWindows(false);root.setPadding(left,top,right,bottom);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int l,r,t,b;
            if(Build.VERSION.SDK_INT>=30) {
                android.graphics.Insets safe=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.mandatorySystemGestures());
                l=safe.left;t=safe.top;r=safe.right;b=safe.bottom;
                if(imeResize&&insets.isVisible(android.view.WindowInsets.Type.ime()))b=Math.max(b,insets.getInsets(android.view.WindowInsets.Type.ime()).bottom);
            } else {
                l=insets.getSystemWindowInsetLeft();t=insets.getSystemWindowInsetTop();r=insets.getSystemWindowInsetRight();
                // ADJUST_RESIZE handles the legacy IME window shrink. Do not add the keyboard a second time.
                int currentBottom=insets.getSystemWindowInsetBottom(),stable=insets.getStableInsetBottom();
                b=stable>0?Math.min(currentBottom,stable):imeResize&&currentBottom>Ui.dp(a,145)?0:currentBottom;
                if(Build.VERSION.SDK_INT>=28 && insets.getDisplayCutout()!=null) {android.view.DisplayCutout cut=insets.getDisplayCutout();l=Math.max(l,cut.getSafeInsetLeft());t=Math.max(t,cut.getSafeInsetTop());r=Math.max(r,cut.getSafeInsetRight());b=Math.max(b,cut.getSafeInsetBottom());}
                if(Build.VERSION.SDK_INT>=29) {android.graphics.Insets gs=insets.getMandatorySystemGestureInsets();l=Math.max(l,gs.left);t=Math.max(t,gs.top);r=Math.max(r,gs.right);b=Math.max(b,gs.bottom);}
            }
            v.setPadding(left+l,top+t,right+r,bottom+b);
            bars(a,light());
            // Padding is consumed at this one root. Its background itself remains edge-to-edge.
            if(Build.VERSION.SDK_INT>=30)return android.view.WindowInsets.CONSUMED;
            android.view.WindowInsets remaining=insets.consumeSystemWindowInsets();
            if(Build.VERSION.SDK_INT>=28)remaining=remaining.consumeDisplayCutout();
            return remaining;
        });
        if(root.isAttachedToWindow())root.requestApplyInsets();
        else root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View v){v.removeOnAttachStateChangeListener(this);v.requestApplyInsets();}
            @Override public void onViewDetachedFromWindow(View v){}
        });
    }
    static void bars(Activity a, boolean light) {
        int flags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        View decor=a.getWindow().getDecorView();
        WindowInsetsController controller=Build.VERSION.SDK_INT>=30 ? decor.getWindowInsetsController() : null;
        if(controller!=null) {
            int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(light?mask:0,mask);
        } else {
            decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~flags)|(light?flags:0));
        }
    }
}
