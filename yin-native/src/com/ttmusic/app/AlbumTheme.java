package com.ttmusic.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

/** One palette for Android views, the media session, the record stage and lyrics. */
final class AlbumTheme {
    private static final WeakHashMap<Activity,WeakReference<View>> roots=new WeakHashMap<>();
    private static final WeakHashMap<View,Boolean> listExtras=new WeakHashMap<>();
    static void trackListExtra(View v) { listExtras.put(v,true); }
    private static ValueAnimator transition;
    private static Bitmap current;
    private static int[] sampled;
    private static int selection=-1;
    private static final int[] FIXED={0xfff44457,0xff239fb9,0xffed8d32};
    private AlbumTheme() {}

    static void attach(Activity owner,View root) {
        roots.put(owner,new WeakReference<>(root));
    }

    // Quantize chromatic pixels into hue bins, discounting very bright, dark and gray areas.
    static int[] extract(Bitmap image) {
        int[] counts=new int[24];
        float[] hsv=new float[3],sat=new float[24],val=new float[24];
        int dominant=0;
        float gray=0;
        for(int y=0;y<24;y++) for(int x=0;x<24;x++) {
            int c=image.getPixel((2*x+1)*image.getWidth()/48,(2*y+1)*image.getHeight()/48);
            Color.colorToHSV(c,hsv);
            gray+=hsv[2];
            if(Color.alpha(c)<160 || hsv[1]<.12f || hsv[2]<.13f) continue;
            int i=Math.round(hsv[0]/15)%24;
            int weight=1+(int)(8*hsv[1]*hsv[2]);
            counts[i]+=weight;
            sat[i]+=hsv[1]*weight;
            val[i]+=hsv[2]*weight;
            if(counts[i]>counts[dominant]) dominant=i;
        }
        int n=counts[dominant];
        if(n<20) {
            int mid=gray/576>.5f?0xffb1aba4:0xff808797;
            return new int[]{0xff121215,mid,0xffc6c8cd,0xff888991,0xff5a5861};
        }
        int second=dominant;
        for(int i=0;i<24;i++){
            int diff=Math.abs(i-dominant);
            if(diff>2 && diff<22 && counts[i]>n*.1f &&
                    (second==dominant || counts[i]>counts[second])) second=i;
        }
        float h=dominant*15,s=Math.min(.9f,Math.max(.34f,sat[dominant]/n));
        float h2=second==dominant?(h+24)%360:second*15;
        return new int[]{hsv(h,s*.6f,.17f),hsv(h,s,Math.max(.76f,val[dominant]/n)),
                hsv(h2,s*.78f,.89f),hsv(h,s*.42f,.98f),hsv(h2,s,.62f)};
    }

    private static int hsv(float h,float s,float v) {
        return Color.HSVToColor(new float[]{h,s,v});
    }

    static int mix(int a,int b,float ratio) {
        float t=1-ratio;
        return Color.rgb(Math.round(Color.red(a)*t+Color.red(b)*ratio),
                Math.round(Color.green(a)*t+Color.green(b)*ratio),
                Math.round(Color.blue(a)*t+Color.blue(b)*ratio));
    }

    static void applyPalette(boolean dark) {
        if(selection<0 || (selection==3 && sampled==null)) return;
        int seed=selection==3?sampled[1]:FIXED[selection];
        float[] v=new float[3];
        Color.colorToHSV(seed,v);
        float hue=v[0],sat=Math.max(.14f,Math.min(.84f,v[1]));
        int pigment=hsv(hue,sat,.94f);
        Ui.BG=dark?hsv(hue,sat*.54f,.118f):hsv(hue,sat*.125f,.99f);
        Ui.SURFACE=dark?hsv(hue,sat*.42f,.174f):mix(Color.WHITE,pigment,.033f);
        Ui.SURFACE2=dark?hsv(hue,sat*.34f,.226f):hsv(hue,sat*.19f,.957f);
        Ui.TINT=dark?hsv(hue,sat*.75f,.31f):hsv(hue,sat*.31f,.98f);
        Ui.PRIMARY=dark?hsv(hue,sat*.60f,1):hsv(hue,Math.min(.94f,sat*1.22f),.72f);
        // Keep text and inverse button labels readable even for yellow and cyan albums.
        if(!dark) while(Color.luminance(Ui.PRIMARY)>.128) Ui.PRIMARY=mix(Ui.PRIMARY,Color.BLACK,.045f);
        if(dark) while(Color.luminance(Ui.PRIMARY)<.49) Ui.PRIMARY=mix(Ui.PRIMARY,Color.WHITE,.055f);
    }

    static void refresh() { set(current); }

    static void set(Bitmap image) {
        int selected=Aura.choice();
        if(current==image && selection==selected) return;
        if(transition!=null) transition.end();
        int[] before=roles();
        current=image;
        sampled=image==null?null:extract(image);
        selection=selected;
        Ui.palette(App.ctx());
        int[] after=roles();
        if(java.util.Arrays.equals(before,after)) return;
        ArrayList<Tint> targets=new ArrayList<>();
        for(Activity activity:roots.keySet()) {
            if(activity==null || activity.isDestroyed()) continue;
            WeakReference<View> ref=roots.get(activity);
            View view=ref==null?null:ref.get();
            if(view==null) continue;
            collect(view,before,targets);
            targets.add(colors->{
                activity.getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);activity.getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);SystemSkin.bars(activity,SystemSkin.light());
            });
        }
        for(View header:listExtras.keySet())
            if(header!=null && header.getParent()==null) collect(header,before,targets);
        if(!Aura.motion() || targets.isEmpty()) {
            for(Tint target:targets) target.apply(after);
            return;
        }
        int[] frame=after.clone();
        transition=ValueAnimator.ofFloat(0,1);
        transition.setDuration(540);
        transition.addUpdateListener(anim->{
            float t=(float)anim.getAnimatedValue();
            for(int i=0;i<frame.length;i++) frame[i]=mix(before[i],after[i],t);
            for(Tint target:targets) target.apply(frame);
            if(t>=1) {
                targets.clear();
                transition=null;
            }
        });
        transition.start();
    }

    private interface Tint { void apply(int[] colors); }
    private static int[] roles() { return Ui.actionPalette(); }
    private static int role(int color,int[] tokens) {
        for(int i=0;i<Math.min(5,tokens.length);i++) if(color==tokens[i]) return i;
        return -1;
    }

    private static void retint(Drawable d,int[] old,ArrayList<Tint> targets) {
        if(d instanceof Ui.Skin) {
            Ui.Skin skin=(Ui.Skin)d;
            retint(skin.rest,old,targets);
            skin.focus.setStroke(Ui.dp(App.ctx(),2),Ui.PRIMARY);
            retint(skin.focus,old,targets);
            skin.setColor(Ui.rippleColors());
        } else if(d instanceof GradientDrawable) {
            GradientDrawable shape=(GradientDrawable)d;
            if(shape.getColor()==null) return;
            int slot=role(shape.getColor().getDefaultColor(),old);
            if(slot>=0) targets.add(colors->shape.setColor(colors[slot]));
        } else if(d instanceof ColorDrawable) {
            ColorDrawable bg=(ColorDrawable)d;
            int slot=role(bg.getColor(),old);
            if(slot>=0) targets.add(colors->bg.setColor(colors[slot]));
        }
    }

    private static void collect(View v,int[] old,ArrayList<Tint> targets) {
        if(Ui.isAction(v)) {targets.add(colors->Ui.recolorAction((TextView)v,colors));return;}
        if(v instanceof android.widget.Switch) targets.add(colors->Ui.tintSwitch((android.widget.Switch)v,colors));
        if(v instanceof BottomNavIcon) {
            targets.add(colors->((BottomNavIcon)v).setColors(ActionColors.on(colors[ActionColors.SURFACE],colors[ActionColors.MUTED],4.5),
                    ActionColors.on(colors[ActionColors.SURFACE],colors[ActionColors.ACCENT],4.5)));
            return;
        }
        if(v instanceof TextView && "bottom-nav-label".equals(v.getTag())) {
            TextView t=(TextView)v;
            targets.add(colors->t.setTextColor(ActionColors.on(colors[ActionColors.SURFACE],
                    v.getParent() instanceof View && ((View)v.getParent()).isSelected()?colors[ActionColors.ACCENT]:colors[ActionColors.MUTED],4.5)));
            return;
        }
        retint(v.getBackground(),old,targets);
        if(v instanceof TextView) {
            TextView t=(TextView)v;
            if(t.getCurrentTextColor()==old[4]) targets.add(colors->t.setTextColor(colors[4]));
            if(t instanceof Ui.GlyphView) {
                UiIcon icon=((Ui.GlyphView)t).icon;
                if(icon!=null && icon.ink()==old[4]) targets.add(colors->{icon.color(colors[4]);t.invalidate();});
            }
            for(Drawable d:t.getCompoundDrawables()) {
                if(d instanceof UiIcon && ((UiIcon)d).ink()==old[4])
                    targets.add(colors->((UiIcon)d).color(colors[4]));
            }
        }
        if(v instanceof RecordArt) v.invalidate();
        if(v instanceof Aura.Meter) ((Aura.Meter)v).tint(Ui.PRIMARY);
        if(v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++) collect(group.getChildAt(i),old,targets);
        }
    }
}
