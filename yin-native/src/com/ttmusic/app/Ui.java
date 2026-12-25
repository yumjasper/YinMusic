package com.ttmusic.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Ui {
    static int BG, SURFACE, SURFACE2, STROKE, PRIMARY, PRIMARY_DARK, TEXT, MUTED,
            DANGER, WARN, BLUE, TINT, ROSE, CTA, ON_CTA;
    static boolean dark;

    static void palette(Context c) {
        SystemSkin.resolve(c);
        dark = !SystemSkin.light();
        BG = dark ? 0xFF101013 : 0xFFF6F6F8;
        SURFACE = dark ? 0xFF1D1C22 : 0xFFFFFFFF;
        SURFACE2 = dark ? 0xFF2B2A31 : 0xFFEAE9EF;
        STROKE = dark ? 0xFF324048 : 0xFFDDE6E8;
        PRIMARY = dark ? 0xFFFF8099 : 0xFFBB2144;
        PRIMARY_DARK = dark ? 0xFF2B0710 : 0xFFFFFFFF;
        TEXT = dark ? 0xFFF9F8FC : 0xFF141417;
        MUTED = dark ? 0xFFB8B7C2 : 0xFF5D5C66;
        DANGER = dark ? 0xFFFFA09B : 0xFFAB2D43;
        WARN = dark ? 0xFFFFCD82 : 0xFF854A0D;
        BLUE = dark ? 0xFF98C7FF : 0xFF275C98;
        TINT = dark ? 0xFF432431 : 0xFFFFE3EA;
        ROSE = dark ? 0xFF44252B : 0xFFFBE6EA;
        SystemSkin.apply(dark);
        PRIMARY_DARK=ActionColors.on(PRIMARY,PRIMARY_DARK,4.5);
        ON_CTA=ActionColors.on(CTA,ON_CTA,4.5);
    }

    static int pageGutter(Context c) {int w=c.getResources().getConfiguration().screenWidthDp;return dp(c,CarUi.isEnabled(c)||w>=720?24:16);}
    static int pageTop(Context c) {return dp(c,16);}
    static int pageBottom(Context c) {return dp(c,24);}
    static int sectionGap(Context c) {return dp(c,24);}
    static int target(Context c) {
        return CarUi.isEnabled(c) ? CarUi.PRIMARY_TARGET_DP : 48;
    }

    static void oneLine(TextView t) {
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static int sp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable round(int fill, int radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        return g;
    }

    public static GradientDrawable roundStroke(int fill, int radiusPx, int strokeColor, int strokeWidthPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        g.setStroke(strokeWidthPx, strokeColor);
        return g;
    }

    public static GradientDrawable circle(int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        return g;
    }

    static boolean latinUppercase(String text) {
        return text!=null&&text.matches("(?=.*[A-Z])[A-Z0-9 .·_:/-]+");
    }
    static void glassType(TextView t,float requested,boolean strong){
        OlbyTypography.apply(t,OlbyTypography.fromRequest(requested,strong),
                Math.max(16,requested+(requested<20?3:0)));
    }
    static TextView typed(Context c,String text,int color,OlbyTypography.Role role,float carMinSp){
        TextView t=new TextView(c);t.setText(text);t.setTextColor(color);
        OlbyTypography.apply(t,role,carMinSp);return t;
    }
    public static TextView tv(Context c,String text,float sizeSp,int color,boolean bold) {
        return typed(c,text,color,OlbyTypography.fromRequest(sizeSp,bold),
                Math.max(12,sizeSp)+(sizeSp<20?3:0));
    }
    public static TextView pageTitle(Context c,String title) {
        TextView t=typed(c,title,TEXT,OlbyTypography.Role.DISPLAY_SMALL,32);
        t.setTag("page-heading");return t;
    }
    public static void pageHeading(LinearLayout parent, String kicker, String title) {
        Context c = parent.getContext();
        if(kicker!=null && !kicker.isEmpty()) {
            TextView eyebrow=typed(c,kicker,MUTED,OlbyTypography.Role.OVERLINE,15);oneLine(eyebrow);
            eyebrow.setPadding(0,0,0,dp(c,8));parent.addView(eyebrow);
        }
        TextView heading = pageTitle(c,title);
        heading.setTag("page-heading");
        heading.setPadding(0, dp(c, 2), 0, dp(c, 14));
        parent.addView(heading);
    }

    static final class Skin extends android.graphics.drawable.RippleDrawable {
        final GradientDrawable focus,rest;
        Skin(Context c,int color,int r) {
            super(rippleColors(), new android.graphics.drawable.StateListDrawable(),round(Color.WHITE,r));
            android.graphics.drawable.StateListDrawable states=(android.graphics.drawable.StateListDrawable)getDrawable(0);
            focus=roundStroke(color,r,PRIMARY,dp(c,2));
            rest=round(color,r);
            states.addState(new int[]{android.R.attr.state_focused},focus);
            states.addState(new int[]{},rest);
        }
    }

    static android.content.res.ColorStateList rippleColors() {
        int hue=PRIMARY&0xffffff;
        return new android.content.res.ColorStateList(new int[][]{
            {android.R.attr.state_pressed},{android.R.attr.state_focused},{android.R.attr.state_hovered},{}},
            new int[]{0x28000000|hue,0x18000000|hue,0x14000000|hue,0});
    }

    /** One stadium shape for both actual material and ripple mask, independently of theme card radius. */
    static android.graphics.drawable.Drawable pill(Context c,int color) { return new Skin(c,SystemSkin.glass()?glassFillFor(color):classicFillFor(color),dp(c,16)); }
    private static int classicFillFor(int color){return color==0?0:ActionColors.composite(color,SURFACE);}
    private static int glassFillFor(int color) {return color==0?0:color==CTA?(SystemSkin.glassLight()?0x14152234:0x20ffffff):color==TINT?(SystemSkin.glassLight()?0x14152234:0x20ffffff):0x0dffffff;}
    static int rowGap(Context c) { return dp(c,8); }
    static int rowCover(Context c,boolean large) { return dp(c,CarUi.isEnabled(c)?(large?72:64):(large?56:48)); }
    static void roundClip(View v) {clipRadius(v,16);}
    static void clipRadius(View v,int radiusDp) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline out) {
                if(view.getWidth()>0 && view.getHeight()>0)
                    out.setRoundRect(0,0,view.getWidth(),view.getHeight(),Math.min(dp(view.getContext(),radiusDp),Math.min(view.getWidth(),view.getHeight())*.5f));
                else out.setEmpty();
            }
        });
        v.setClipToOutline(true);
    }
    static void bindPill(View v,int fill,boolean selected) {
        // Set ONLY the shaped material. Never put a rectangular color behind rounded corners.
        android.graphics.drawable.Drawable background=v.getBackground();
        if(!(background instanceof Skin) || ((Skin)background).rest.getColor()==null ||
                ((Skin)background).rest.getColor().getDefaultColor()!=fill) v.setBackground(pill(v.getContext(),fill));
        v.setSelected(selected);
    }
    static void scene(View root) {if(SystemSkin.glass()) GlassVisuals.scene(root);else root.setBackgroundColor(BG);}
    static void pageClear(View v) {v.setBackgroundColor(Color.TRANSPARENT);}
    static void panel(View v,int radius,float fill,boolean elevated) {
        if(SystemSkin.glass()) GlassVisuals.panel(v,radius,fill,elevated);
        else {v.setBackground(round(SURFACE,dp(v.getContext(),radius)));v.setElevation(0f);v.setTranslationZ(0f);clipRadius(v,radius);}
    }
    static void floating(View v,int radius,float fill) {
        if(SystemSkin.glass())GlassVisuals.floating(v,radius,fill);
        else{v.setBackground(round(SURFACE,dp(v.getContext(),radius)));v.setElevation(0f);v.setTranslationZ(0f);clipRadius(v,radius);}
    }
    static void dialog(android.view.Window window){
        if(window==null)return;
        if(SystemSkin.glass())GlassVisuals.dialog(window);
        else window.setBackgroundDrawable(round(SURFACE,dp(window.getContext(),32)));
    }
    static void inputSurface(View v){
        if(SystemSkin.glass()){GlassVisuals.input(v);return;}
        Context c=v.getContext();int radius=dp(c,14);
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.Drawable focus=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                roundStroke(SURFACE2,radius,PRIMARY,dp(c,1)),
                new android.graphics.drawable.InsetDrawable(roundStroke(Color.TRANSPARENT,Math.max(0,radius-dp(c,2)),0x28000000|(PRIMARY&0xffffff),dp(c,3)),dp(c,2))});
        states.addState(new int[]{android.R.attr.state_focused},focus);
        states.addState(new int[]{},roundStroke(SURFACE2,radius,STROKE,dp(c,1)));
        v.setBackground(states);v.setElevation(0f);v.setTranslationZ(0f);clipRadius(v,14);
    }
    static LinearLayout segmented(Context c,String[] labels,int selected,java.util.function.IntConsumer onChoose) {
        LinearLayout strip=row(c);strip.setPadding(dp(c,3),dp(c,3),dp(c,3),dp(c,3));
        if(SystemSkin.glass())strip.setBackground(roundStroke(Color.TRANSPARENT,dp(c,16),STROKE,dp(c,1)));
        else strip.setBackground(round(SURFACE2,dp(c,16)));
        for(int i=0;i<labels.length;i++){
            final int index=i;TextView item=action(c,labels[i],i==selected?ActionColors.Role.SELECTED:ActionColors.Role.ICON,true);
            item.setSelected(i==selected);item.setMinHeight(dp(c,target(c)));item.setGravity(Gravity.CENTER);
            item.setPadding(dp(c,6),dp(c,4),dp(c,6),dp(c,4));
            item.setOnClickListener(v->{for(int j=0;j<strip.getChildCount();j++){
                TextView txt=(TextView)strip.getChildAt(j);txt.setSelected(j==index);
                styleAction(txt,j==index?ActionColors.Role.SELECTED:ActionColors.Role.ICON);
            }onChoose.accept(index);});
            strip.addView(item,lp(0,-2,1));
        }
        return strip;
    }
    static View separator(Context c) {View line=new View(c);line.setBackgroundColor(STROKE);line.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(c,1)));return line;}
    static void glassRow(View v) {
        if(SystemSkin.glass())GlassVisuals.rowRipple(v);
        else bindListRow(v,0,v.isSelected());
        // Keyboard/DPAD focus is a transient outline only, not another filled row card.
        android.graphics.drawable.StateListDrawable focus=new android.graphics.drawable.StateListDrawable();
        focus.addState(new int[]{android.R.attr.state_focused},roundStroke(Color.TRANSPARENT,dp(v.getContext(),16),SystemSkin.light()?0xff53647d:0xffb7cce6,dp(v.getContext(),2)));
        focus.addState(new int[]{},new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        v.setForeground(focus);
    }
    static void bindListRow(View v,int fill,boolean selected) {
        if(SystemSkin.glass()) {v.setSelected(selected);return;}
        // All themes now use contiguous group rows; never paint ordinary rows as pills.
        int actual=selected?TINT:Color.TRANSPARENT;
        android.graphics.drawable.Drawable bg=v.getBackground();
        if(!(bg instanceof Skin)||((Skin)bg).rest.getColor()==null||((Skin)bg).rest.getColor().getDefaultColor()!=actual)
            v.setBackground(new Skin(v.getContext(),actual,dp(v.getContext(),16)));
        v.setSelected(selected);
    }
    static void styleList(android.widget.ListView list) {styleList(list,true);}
    static void styleList(android.widget.ListView list,boolean wholePanel) {
        list.setBackgroundColor(Color.TRANSPARENT);
        if(wholePanel) {
            if(SystemSkin.glass()) GlassVisuals.panel(list,24,.08f,true);
            else panel(list,24,.08f,true);
        }
        int line=STROKE;
        list.setDivider(new android.graphics.drawable.InsetDrawable(new android.graphics.drawable.ColorDrawable(line),dp(list.getContext(),16),0,dp(list.getContext(),16),0));
        list.setDividerHeight(dp(list.getContext(),1));
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setDrawSelectorOnTop(false);
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
    }
    /** The ListView item owns transparent spacing; only its inner row owns paint and touch. */
    static final class ListRow extends android.widget.FrameLayout {
        final LinearLayout content;
        ListRow(Context c,boolean large) {
            super(c);
            setBackgroundColor(Color.TRANSPARENT);
            setLayoutParams(new android.widget.AbsListView.LayoutParams(-1,-2));
            // Spacing is inside the unified panel, not gaps around individual rows.
            setClipChildren(false);
            content=row(c);
            content.setPadding(dp(c,16),dp(c,8),dp(c,12),dp(c,8));
            content.setMinimumHeight(rowCover(c,large)+dp(c,16));
            content.setFocusable(true);
            glassRow(content);
            addView(content,new android.widget.FrameLayout.LayoutParams(-1,-2));
            Motion.pressRow(content);
        }
    }
    static void preparePillRow(View row,int fill) {
        glassRow(row);
        row.setFocusable(true);
        Motion.pressRow(row);
    }
    static LinearLayout.LayoutParams spacedRow(Context c) {
        LinearLayout.LayoutParams lp=match();
        lp.topMargin=rowGap(c);
        return lp;
    }

    public static android.graphics.drawable.Drawable touch(Context c,int color,int radius) {
        return new Skin(c,SystemSkin.glass()?glassFillFor(color):classicFillFor(color),dp(c,SystemSkin.controlRadius(radius)));
    }

    public static void elevate(View v, int amount) {
        v.setElevation(dp(v.getContext(), amount));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            v.setOutlineAmbientShadowColor(0xFF121214);
            v.setOutlineSpotShadowColor(0xFF121214);
        }
    }

    // Semantics own both ink and material. The weak registry avoids retaining recycled rows.
    private static final java.util.WeakHashMap<TextView,ActionBinding> actions=new java.util.WeakHashMap<>();
    private static final class ActionBinding {
        ActionColors.Role role;
        boolean fixed,lens,lensPrimary,lensLight,lensSelected,playerLens,neutralLens,sideGlass,sceneAware,transportGroup;
        int fill,ink,backdrop,lensRadius,playerAccent,sharedPlayerInk;
        android.graphics.drawable.Drawable lensBackground;
        ActionBinding(ActionColors.Role r) {role=r;}
    }
    static int[] actionPalette() {return new int[]{BG,SURFACE,SURFACE2,TINT,PRIMARY,TEXT,MUTED,DANGER,WARN,ROSE,PRIMARY_DARK,STROKE};}
    static boolean isAction(View v) {return v instanceof TextView && actions.containsKey(v);}
    // Dynamic GlassOptics measured brightest source + fixed grain <=Y=.08491, 14% glass <=Y=.08.
    // A neutral #535353 (Y>.085) conservatively bounds all hue phases by luminance.
    // The production row ripple is immediate dark ink (0x22060a13), never a brighter white layer.
    // 2.0.8 production: dark source Y<=.06497; light row pressed Y>=.59402 (#C1C9F0).
    static final int GLASS_MAX=0xff535353;
    static int glassWorst() {return SystemSkin.glassLight()?0xffc9c9c9:GLASS_MAX;}
    static int actionInk(int fill,int preferred) {
        if(SystemSkin.glass() && (fill==SURFACE || fill==SURFACE2 || fill==BG || fill==TINT)) fill=glassWorst();
        return ActionColors.on(fill,preferred,4.5);
    }
    private static final class ActionSkin extends android.graphics.drawable.RippleDrawable {
        final GradientDrawable rest,focus,disabled;
        final int one,two,radiusDp;
        ActionSkin(Context c,ActionColors.Spec spec,int radiusDp) {
            super(android.content.res.ColorStateList.valueOf(0),new android.graphics.drawable.StateListDrawable(),round(Color.WHITE,dp(c,radiusDp)));
            this.radiusDp=radiusDp;one=dp(c,1);two=dp(c,2);
            int r=dp(c,radiusDp);
            rest=round(0,r);focus=round(0,r);disabled=round(0,r);
            android.graphics.drawable.StateListDrawable states=(android.graphics.drawable.StateListDrawable)getDrawable(0);
            states.addState(new int[]{-android.R.attr.state_enabled},disabled);
            states.addState(new int[]{android.R.attr.state_focused},focus);
            states.addState(new int[]{},rest);
            update(spec);
        }
        void update(ActionColors.Spec s) {
            rest.setColor(s.fill);rest.setStroke(s.outline==0?0:one,s.outline);
            focus.setColor(s.fill);focus.setStroke(two,s.focus);
            disabled.setColor(s.disabledFill);disabled.setStroke(0,0);
            int hue=s.ink&0xffffff;
            setColor(new android.content.res.ColorStateList(new int[][]{
                {-android.R.attr.state_enabled},{android.R.attr.state_pressed},{android.R.attr.state_hovered},{}},
                new int[]{0,(s.overlayAlpha<<24)|hue,(Math.min(16,s.overlayAlpha)<<24)|hue,0}));
        }
    }
    static void recolorAction(TextView t,int[] colors) {
        ActionBinding a=actions.get(t);if(a==null)return;
        if(a.sideGlass && SystemSkin.glass()){
            boolean light=SystemSkin.glassLight();
            if(a.lensBackground==null||a.lensBackground!=t.getBackground()||a.lensLight!=light){
                GlassVisuals.sideGlass(t,a.lensRadius);
                a.lensBackground=t.getBackground();a.lensLight=light;
            }
            t.setStateListAnimator(null);t.setElevation(0f);t.setTranslationZ(0f);t.setClipToOutline(false);
            refreshSceneAction(t);return;
        }
        if(a.lens && SystemSkin.glass()) {
            boolean light=SystemSkin.glassLight();
            if(a.lensBackground==null || a.lensBackground!=t.getBackground() || a.lensLight!=light) {
                GlassVisuals.lens(t,a.lensRadius,a.neutralLens?.08f:a.lensPrimary?.09f:.05f);
                a.lensBackground=t.getBackground();a.lensLight=light;
            }
            if(a.playerLens||a.neutralLens) {
                // Real optical edge shading stays in OpticalDrawable; suppress rectangular native shadow.
                t.setStateListAnimator(null);t.setElevation(0f);t.setTranslationZ(0f);t.setClipToOutline(false);
            }
            // Production lens extrema: light Y>=.69523, dark Y<=.05912. The neutral
            // proxy is deliberately a little more conservative for view-state changes.
            int backdrop=light?0xffc9c9c9:GLASS_MAX;
            int preferred=a.neutralLens?TEXT:light?(a.lensSelected?DANGER:TEXT):a.lensPrimary?CTA:a.lensSelected?TEXT:PRIMARY;
            if(!a.neutralLens && a.playerLens && a.playerAccent!=0 && (a.lensPrimary||a.lensSelected))
                preferred=a.playerAccent;
            int foreground=ActionColors.on(backdrop,preferred,4.5);
            int disabled=ActionColors.on(backdrop,MUTED,3.0);
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{disabled,foreground}));
            for(android.graphics.drawable.Drawable d:t.getCompoundDrawablesRelative())if(d instanceof UiIcon){
                ((UiIcon)d).stateColors(t.getTextColors());d.setState(t.getDrawableState());
            }
            t.invalidate();return;
        }
        if(!SystemSkin.glass()&&(a.sideGlass||a.lens)){
            int backdrop=a.backdrop!=0?a.backdrop:BG;
            int fill=a.transportGroup?ActionColors.classicTransportFill(backdrop):a.sideGlass?SURFACE2:SURFACE2;
            int preferred=a.transportGroup?ActionColors.classicTransportInk(fill):a.lensSelected&&!a.neutralLens?PRIMARY:TEXT;
            ActionColors.Spec solid=ActionColors.classicLens(backdrop,fill,preferred,PRIMARY);
            if(t.getBackground() instanceof ActionSkin&&((ActionSkin)t.getBackground()).radiusDp==a.lensRadius)
                ((ActionSkin)t.getBackground()).update(solid);
            else t.setBackground(new ActionSkin(t.getContext(),solid,a.lensRadius));
            t.setStateListAnimator(null);t.setElevation(0f);t.setTranslationZ(0f);clipRadius(t,a.lensRadius);
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{solid.disabledInk,solid.ink}));
            for(android.graphics.drawable.Drawable d:t.getCompoundDrawablesRelative())if(d instanceof UiIcon){
                ((UiIcon)d).stateColors(t.getTextColors());d.setState(t.getDrawableState());
            }
            t.invalidate();return;
        }
        ActionColors.Spec spec;
        if(a.fixed) {
            int actualFill=SystemSkin.glass()||a.fill==0?a.fill:ActionColors.composite(a.fill,a.backdrop);
            spec=ActionColors.fixed(actualFill,a.ink,SystemSkin.glass()?glassWorst():a.backdrop,0,colors[ActionColors.ACCENT]);
            if(SystemSkin.glass()) {
                int disabledFill=a.fill==0?0:0x0cffffff;
                spec=new ActionColors.Spec(spec.fill,spec.ink,disabledFill,ActionColors.on(ActionColors.composite(disabledFill,glassWorst()),MUTED,3),0,spec.focus,spec.overlayAlpha);
            }
        }
        else if(SystemSkin.glass()) {
            // Main CTA and ordinary controls share a neutral optical material; no fixed yellow paint.
            int fill=0,ink=TEXT,edge=0;
            switch(a.role) {
            case PRIMARY:fill=SystemSkin.glassLight()?0x14152234:0x20ffffff;ink=TEXT;break;
            case SECONDARY:fill=0;break;
            case OUTLINE:edge=SystemSkin.glassLight()?0x30445973:0x26ffffff;break;
            case SELECTED:fill=SystemSkin.glassLight()?0x12152234:0x14ffffff;ink=PRIMARY;break;
            case ACCENT_TEXT:case SUBTLE:ink=MUTED;break;
            case DANGER:ink=DANGER;break;
            case WARNING:ink=WARN;break;
            default:break;
            }
            ActionColors.Spec checked=ActionColors.fixed(fill,ink,glassWorst(),0,PRIMARY);
            // Disabled and outline retain neutral glass rather than an opaque substitute.
            int disabledFill=fill==0?0:0x0cffffff;
            int disabledInk=ActionColors.on(ActionColors.composite(disabledFill,glassWorst()),MUTED,3.0);
            spec=new ActionColors.Spec(checked.fill,checked.ink,disabledFill,disabledInk,edge,checked.focus,checked.overlayAlpha);
        } else spec=ActionColors.resolveClassic(a.role,colors,CTA,ON_CTA,!(t instanceof GlyphView));
        int radius=16; // Common action silhouette in Classic and Liquid Glass.
        // Standalone neutral/outline text buttons have the common material at a quieter profile.
        // Row actions, tabs and navigation glyphs remain flat, with no nested rounded cards.
        boolean opticalButton=SystemSkin.glass()&&!a.fixed&&!(t instanceof GlyphView)&&
            (a.role==ActionColors.Role.PRIMARY||a.role==ActionColors.Role.SECONDARY||a.role==ActionColors.Role.OUTLINE);
        if(opticalButton){
            boolean light=SystemSkin.glassLight();
            if(a.lensBackground==null||a.lensBackground!=t.getBackground()||a.lensLight!=light){
                GlassVisuals.panel(t,16,a.role==ActionColors.Role.PRIMARY?.08f:a.role==ActionColors.Role.OUTLINE?.05f:.06f,false);
                a.lensBackground=t.getBackground();a.lensLight=light;
            }
        }else{
            if(t.getBackground() instanceof ActionSkin && ((ActionSkin)t.getBackground()).radiusDp==radius) ((ActionSkin)t.getBackground()).update(spec);
            else t.setBackground(new ActionSkin(t.getContext(),spec,radius));
            clipRadius(t,radius);
        }
        t.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{spec.disabledInk,spec.ink}));
        if(t instanceof GlyphView) t.invalidate();
        for(android.graphics.drawable.Drawable d:t.getCompoundDrawablesRelative()) if(d instanceof UiIcon) {((UiIcon)d).stateColors(t.getTextColors());d.setState(t.getDrawableState());}
    }
    static void styleAction(TextView t,ActionColors.Role role) {
        ActionBinding a=new ActionBinding(role);actions.put(t,a);recolorAction(t,actionPalette());
    }
    static void styleLensAction(TextView t,int radiusDp,boolean primary) {
        ActionBinding a=new ActionBinding(ActionColors.Role.ICON);a.lens=true;a.lensRadius=radiusDp;a.lensPrimary=primary;
        actions.put(t,a);recolorAction(t,actionPalette());
    }
    /** Standard colorless 8% liquid action. Rebinding is idempotent and never substitutes gold fill. */
    static void styleNeutralLensAction(TextView t,int radiusDp) {
        ActionBinding a=actions.get(t);
        if(a==null||!a.neutralLens||a.lensRadius!=radiusDp){
            a=new ActionBinding(ActionColors.Role.ICON);a.lens=true;a.neutralLens=true;
            a.lensRadius=radiusDp;actions.put(t,a);
        }
        recolorAction(t,actionPalette());
    }
    /** Exact reference's auxiliary glass: sampled 24dp blur, 28% dark tint, directional rim. */
    static void styleSideGlassAction(TextView t,int radiusDp){
        ActionBinding a=actions.get(t);
        if(a==null||!a.sideGlass||a.lensRadius!=radiusDp){
            a=new ActionBinding(ActionColors.Role.ICON);a.sideGlass=true;a.sceneAware=true;
            a.lensRadius=radiusDp;actions.put(t,a);
        }
        recolorAction(t,actionPalette());
    }
    /** All five controls use one 24dp material and shared color decision on both screens. */
    static void styleTransportGlassAction(TextView t,int radiusDp){
        styleSideGlassAction(t,radiusDp);
        ActionBinding a=actions.get(t);if(a!=null&&a.sideGlass){a.transportGroup=true;if(SystemSkin.glass())refreshSceneAction(t);else recolorAction(t,actionPalette());}
    }
    /** Update the five classic transport buttons to one opaque fill/ink
     * derived from the same current-cover color as their common page. */
    static void setClassicTransportSurface(int backdrop,TextView... controls){
        if(SystemSkin.glass()||controls==null)return;
        for(TextView t:controls)if(t!=null){
            ActionBinding a=actions.get(t);if(a!=null&&a.transportGroup){a.backdrop=backdrop;recolorAction(t,actionPalette());}
        }
    }
    static void sceneAdaptiveAction(TextView t){
        ActionBinding a=actions.get(t);if(a!=null&&SystemSkin.glass()){a.sceneAware=true;refreshSceneAction(t);}
    }
    static void setSharedPlayerInk(TextView t,int color){
        if(t==null||!SystemSkin.glass())return;
        ActionBinding a=actions.get(t);if(a==null)return;
        a.sharedPlayerInk=color;refreshSceneAction(t);
    }
    static void refreshSceneAction(TextView t){
        if(t==null||!SystemSkin.glass())return;
        ActionBinding a=actions.get(t);if(a==null||!(a.sharedPlayerInk!=0||a.sceneAware||a.sideGlass||a.neutralLens))return;
        int c=a.sharedPlayerInk!=0?a.sharedPlayerInk:a.transportGroup?GlassVisuals.playerTransportInk(t):a.sideGlass?GlassVisuals.sideInk(t):
            a.neutralLens?GlassVisuals.neutralInk(t):GlassVisuals.foregroundInk(t);
        int d=(c&0xffffff)|0xb0000000;
        if(t.getTextColors().getDefaultColor()!=c||t.getTextColors().getColorForState(new int[]{-android.R.attr.state_enabled},0)!=d){
            t.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{d,c}));
            for(android.graphics.drawable.Drawable icon:t.getCompoundDrawablesRelative())if(icon instanceof UiIcon){
                ((UiIcon)icon).stateColors(t.getTextColors());icon.setState(t.getDrawableState());
            }
        }
        t.invalidate();
    }
    static void stylePlayerLensAction(TextView t,int radiusDp,boolean primary) {
        styleLensAction(t,radiusDp,primary);
        ActionBinding a=actions.get(t);if(a!=null&&a.lens) {a.playerLens=true;recolorAction(t,actionPalette());}
    }
    static void setPlayerLensAccent(TextView t,int accent) {
        ActionBinding a=actions.get(t);if(a==null||!a.playerLens||a.playerAccent==accent)return;
        a.playerAccent=accent;recolorAction(t,actionPalette());
    }
    static void setLensSelected(TextView t,boolean selected) {
        ActionBinding a=actions.get(t);if(a==null||!a.lens||a.lensSelected==selected)return;
        a.lensSelected=selected;recolorAction(t,actionPalette());
    }
    static void styleFixedAction(TextView t,int fill,int preferred,int backdrop) {
        ActionBinding a=new ActionBinding(ActionColors.Role.ICON);a.fixed=true;a.fill=fill;a.ink=preferred;a.backdrop=backdrop;
        actions.put(t,a);recolorAction(t,actionPalette());
    }
    static TextView action(Context c,String text,ActionColors.Role role,boolean compact) {
        TextView t=typed(c,text,TEXT,OlbyTypography.Role.LABEL_LARGE,compact?17:19);
        t.setGravity(Gravity.CENTER);t.setMinHeight(dp(c,target(c)));t.setMinWidth(dp(c,target(c)));
        t.setPadding(dp(c,compact?12:16),dp(c,8),dp(c,compact?12:16),dp(c,8));
        t.setFocusable(true);styleAction(t,role);return Motion.press(t);
    }
    static TextView actionIcon(Context c,String glyph,String label,ActionColors.Role role,int size) {
        TextView t=icon(c,glyph,label,TEXT,size);styleAction(t,role);return t;
    }
    static TextView fixedActionIcon(Context c,String glyph,String label,int fill,int preferred,int backdrop,int size) {
        TextView t=icon(c,glyph,label,preferred,size);styleFixedAction(t,fill,preferred,backdrop);return t;
    }
    static TextView navBack(Context c,String label) {return actionIcon(c,"back",label,ActionColors.Role.ICON,CarUi.isEnabled(c)?32:24);}
    static TextView navBack(Context c,String label,int ink,int backdrop) {return fixedActionIcon(c,"back",label,0,ink,backdrop,CarUi.isEnabled(c)?32:24);}
    static TextView navBackText(Context c,String label) {
        TextView t=action(c,label,ActionColors.Role.TERTIARY,true);actionGlyph(t,"back",false);return t;
    }
    static void actionGlyph(TextView t,String glyph,boolean trailing) {
        UiIcon d=new UiIcon(glyph,t.getCurrentTextColor(),dp(t.getContext(),CarUi.isEnabled(t.getContext())?24:20));
        d.stateColors(t.getTextColors());
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(trailing?null:d,null,trailing?d:null,null);
        t.setCompoundDrawablePadding(dp(t.getContext(),8));
    }
    static LinearLayout actionBar(Context c) {
        LinearLayout bar=row(c);bar.setMinimumHeight(dp(c,target(c)));bar.setBaselineAligned(false);return bar;
    }
    static void dialogAction(TextView t,ActionColors.Role role) {
        Context c=t.getContext();t.setAllCaps(false);OlbyTypography.apply(t,OlbyTypography.Role.LABEL_LARGE,18);t.setMinHeight(dp(c,target(c)));t.setMinWidth(dp(c,target(c)));
        t.setPadding(dp(c,16),dp(c,8),dp(c,16),dp(c,8));styleAction(t,role);Motion.press(t);
    }

    static final class GlyphView extends TextView {
        UiIcon icon, previous;
        long start;
        void replace(UiIcon next) {
            previous = icon!=null && !icon.glyph().equals(next.glyph()) && isShown() && isLaidOut() && Aura.motion() ? icon : null;
            start=android.os.SystemClock.uptimeMillis();
            icon=next;
            invalidate();
        }

        GlyphView(Context c) { super(c); }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            if (icon == null) return;
            if(isAction(this)) {
                ActionBinding a=actions.get(this);int color=getCurrentTextColor();
                if(SystemSkin.glass()&&a!=null&&(a.sharedPlayerInk!=0||a.sideGlass||a.neutralLens||a.sceneAware)){
                    // Sample this drawable's current location and frame, including optical press state.
                    color=a.sharedPlayerInk!=0?a.sharedPlayerInk:a.transportGroup?GlassVisuals.playerTransportInk(this):a.sideGlass?GlassVisuals.sideInk(this):
                        a.neutralLens?GlassVisuals.neutralInk(this):GlassVisuals.foregroundInk(this);
                    if(!isEnabled())color=(color&0xffffff)|0xb0000000;
                }
                if(icon.ink()!=color)icon.color(color);
                if(previous!=null&&previous.ink()!=color)previous.color(color);
            }
            int size = Math.min(icon.getIntrinsicWidth(), Math.min(getWidth(), getHeight()));
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;
            icon.setBounds(x, y, x + size, y + size);
            if(previous!=null) {
                float fraction=Math.min(1f,(android.os.SystemClock.uptimeMillis()-start)/165f);
                float progress=Motion.EASE.getInterpolation(fraction);
                previous.setBounds(icon.getBounds());
                previous.setAlpha(Math.round(255*(1-progress)));
                previous.draw(canvas);
                icon.setAlpha(Math.round(255*progress));
                if(fraction>=1) previous=null;
                else postInvalidateOnAnimation();
            }
            icon.draw(canvas);
        }
    }

    public static TextView icon(Context c, String glyph, String description, int color, int size) {
        TextView t = new GlyphView(c);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, target(c)));
        t.setMinWidth(dp(c,target(c)));
        t.setBackground(pill(c,Color.TRANSPARENT));
        roundClip(t);
        setIcon(t, glyph, description, color, size);
        return Motion.press(t);
    }

    public static void setIcon(TextView t, String glyph, String description, int color, int size) {
        if (t instanceof GlyphView) {
            ((GlyphView) t).replace(new UiIcon(glyph,isAction(t)?t.getCurrentTextColor():color,dp(t.getContext(),size)));
        }
        t.setContentDescription(description);
    }

    public static TextView chip(Context c, String text, boolean selected) {
        TextView t = typed(c,text,TEXT,OlbyTypography.Role.LABEL_LARGE,17);
        t.setPadding(dp(c, 13), 0, dp(c, 13), 0);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setMinHeight(dp(c, target(c)));
        t.setFocusable(true);
        tintChip(t, selected);
        return Motion.press(t);
    }

    public static TextView button(Context c, String text, boolean primary) {
        return action(c,text,primary?ActionColors.Role.PRIMARY:ActionColors.Role.SECONDARY,false);
    }

    public static TextView smallBtn(Context c, String text, int color) {
        ActionColors.Role role=color==DANGER?ActionColors.Role.DANGER:color==WARN?ActionColors.Role.WARNING:
            (color==PRIMARY || color==BLUE)?ActionColors.Role.ACCENT_TEXT:ActionColors.Role.SECONDARY;
        return action(c,text,role,true);
    }

    public static EditText edit(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(TEXT);
        OlbyTypography.apply(e,OlbyTypography.Role.BODY_LARGE,19);
        e.setSingleLine(true);
        e.setMinimumHeight(dp(c, target(c)));
        e.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        inputSurface(e);
        e.setHighlightColor(0x45000000|(PRIMARY&0xffffff));
        if(android.os.Build.VERSION.SDK_INT>=29) {
            android.graphics.drawable.Drawable cursor=e.getTextCursorDrawable();
            if(cursor!=null) {cursor=cursor.mutate();cursor.setTint(PRIMARY);e.setTextCursorDrawable(cursor);}
            android.graphics.drawable.Drawable left=e.getTextSelectHandleLeft(),right=e.getTextSelectHandleRight(),center=e.getTextSelectHandle();
            if(left!=null) {left=left.mutate();left.setTint(PRIMARY);e.setTextSelectHandleLeft(left);}
            if(right!=null) {right=right.mutate();right.setTint(PRIMARY);e.setTextSelectHandleRight(right);}
            if(center!=null) {center=center.mutate();center.setTint(PRIMARY);e.setTextSelectHandle(center);}
        }
        return e;
    }

    static TextView searchBar(LinearLayout bar,EditText input) {
        Context c=bar.getContext();
        inputSurface(bar);
        bar.setAddStatesFromChildren(true);
        input.setBackground(null);
        input.setPadding(dp(c,16),0,dp(c,4),0);
        int size=dp(c,target(c));
        bar.addView(input,lp(0,-2,1));
        TextView go=actionIcon(c,"search","搜索",ActionColors.Role.ACCENT_TEXT,CarUi.isEnabled(c)?28:23);
        bar.addView(go,lp(size,size));
        return go;
    }

    static void tintSwitch(android.widget.Switch view) {
        tintSwitch(view,actionPalette());
    }
    static void tintSwitch(android.widget.Switch view,int[] colors) {
        int[][] states={{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}};
        int tint=colors[ActionColors.TINT],accent=colors[ActionColors.ACCENT];
        int offTrack=dark?0xff434950:0xffc6ccd4;
        view.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{colors[ActionColors.MUTED],actionInk(tint,accent),ActionColors.on(offTrack,dark?0xffb9c0cd:0xffffffff,3)}));
        view.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{colors[ActionColors.SURFACE2],tint,offTrack}));
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams matchWeight(float w) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
        }
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        int pad=dp(c,CarUi.isEnabled(c)?24:16);
        l.setPadding(pad,pad,pad,pad);
        panel(l,24,.08f,true);
        return l;
    }

    public static TextView sectionTitle(Context c, String title) {
        TextView t=typed(c,title,TEXT,OlbyTypography.Role.TITLE_LARGE,24);
        t.setPadding(0, 0, 0, dp(c, 9));
        return t;
    }

    public static TextView divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(STROKE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1));
        p.topMargin = dp(c, 8);
        p.bottomMargin = dp(c, 8);
        v.setLayoutParams(p);
        return null;
    }

    public static void setVisible(View v, boolean visible) {
        if (v != null) v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    public static void tintChip(TextView t, boolean selected) {
        t.setTypeface(Typeface.create(selected ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setSelected(selected);
        styleAction(t,selected?ActionColors.Role.SELECTED:ActionColors.Role.SECONDARY);
    }

    public static String time(int ms) {
        if (ms < 0) ms = 0;
        int s = ms / 1000;
        int m = s / 60;
        int ss = s % 60;
        return String.format("%02d:%02d", m, ss);
    }

    public static String ellipsis(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    public static String sourceName(String source) {
        if ("wy".equals(source)) return "网易云";
        if ("tx".equals(source)) return "QQ音乐";
        if ("kw".equals(source)) return "酷我";
        if ("kg".equals(source)) return "酷狗";
        if ("mg".equals(source)) return "咪咕";
        if ("download".equals(source)) return "已下载";
        if ("local".equals(source)) return "本地";
        return source == null ? "" : source;
    }

    public static String qualityName(String q) {
        if ("download".equals(q)) return "已下载";
        if ("flac24bit".equals(q)) return "Hi-Res";
        if ("flac".equals(q)) return "无损";
        if ("320k".equals(q)) return "高品质";
        if ("128k".equals(q)) return "标准";
        return q;
    }

    public static void toast(Context c, String msg) {
        App.toast(msg);
    }

    public static String safe(String s) {
        if (s == null || "null".equals(s)) return "";
        return s;
    }

    public static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    public static String trim(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}
