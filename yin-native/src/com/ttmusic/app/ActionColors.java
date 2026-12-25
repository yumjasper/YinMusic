package com.ttmusic.app;

/** WCAG contrast arithmetic and semantic button colors; pure Java, independently testable. */
final class ActionColors {
    enum Role { PRIMARY, SECONDARY, OUTLINE, TERTIARY, ACCENT_TEXT, DANGER, WARNING, SELECTED, ICON, SUBTLE }
    static final int BG=0,SURFACE=1,SURFACE2=2,TINT=3,ACCENT=4,TEXT=5,MUTED=6,DANGER=7,WARN=8,ROSE=9,ON_ACCENT=10,STROKE=11;
    static final class Spec {
        final int fill,ink,disabledFill,disabledInk,outline,focus,overlayAlpha;
        Spec(int f,int i,int df,int di,int b,int ring,int overlay) {fill=f;ink=i;disabledFill=df;disabledInk=di;outline=b;focus=ring;overlayAlpha=overlay;}
    }
    private ActionColors() {}
    static int mix(int a,int b,double t) {
        return 0xff000000|((int)Math.round(((a>>16)&255)*(1-t)+((b>>16)&255)*t)<<16)
            |((int)Math.round(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8)
            |(int)Math.round((a&255)*(1-t)+(b&255)*t);
    }
    static int composite(int fg,int bg) { return mix(bg,fg,((fg>>>24)&255)/255.0); }
    private static double linear(int c) { double v=c/255.0; return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4); }
    static double luminance(int c) { return .2126*linear((c>>16)&255)+.7152*linear((c>>8)&255)+.0722*linear(c&255); }
    static double contrast(int a,int b) { double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05); }
    static int on(int fill,int prefer,double minimum) {
        prefer=0xff000000|(prefer&0xffffff);
        if(contrast(fill,prefer)>=minimum) return prefer;
        int endpoint=contrast(fill,0xff000000)>contrast(fill,0xffffffff)?0xff000000:0xffffffff;
        if(contrast(fill,endpoint)<minimum) return endpoint;
        double lo=0,hi=1;
        for(int n=0;n<16;n++) {double mid=(lo+hi)*.5;if(contrast(fill,mix(prefer,endpoint,mid))>=minimum)hi=mid;else lo=mid;}
        int best=mix(prefer,endpoint,hi);
        return contrast(fill,best)>=minimum?best:endpoint;
    }
    static Spec fixed(int fill,int prefer,int backdrop,int border,int focus) {
        int visibleFill=composite(fill,backdrop);
        // 4.5:1 is mandatory; seek a 5:1 buffer where feasible for pressed overlay.
        int ink=on(visibleFill,prefer,5.0);
        int disabledFill=fill==0?0:mix(visibleFill,backdrop,.55);
        int disabledInk=on(disabledFill==0?backdrop:disabledFill,mix(ink,backdrop,.5),3.0);
        int outline=border==0?0:on(visibleFill,border,3.0);
        int overlay=24;
        while(overlay>0 && contrast(composite((overlay<<24)|(ink&0xffffff),visibleFill),ink)<4.5)overlay--;
        return new Spec(fill,ink,disabledFill,disabledInk,outline,on(visibleFill,focus,3.0),overlay);
    }
    private static int onBoth(int surface,int canvas,int preferred,double minimum) {
        int chosen=on(surface,preferred,minimum);
        if(contrast(canvas,chosen)>=minimum) return chosen;
        int black=0xff000000,white=0xffffffff;
        int end=Math.min(contrast(surface,black),contrast(canvas,black))>Math.min(contrast(surface,white),contrast(canvas,white))?black:white;
        if(Math.min(contrast(surface,end),contrast(canvas,end))<minimum) return chosen;
        double low=0,high=1;
        for(int i=0;i<16;i++){double mid=(low+high)*.5;int trial=mix(chosen,end,mid);if(Math.min(contrast(surface,trial),contrast(canvas,trial))>=minimum)high=mid;else low=mid;}
        int result=mix(chosen,end,high);
        return Math.min(contrast(surface,result),contrast(canvas,result))>=minimum?result:end;
    }
    /** Same role/shape hierarchy as glass, with opaque ordinary surfaces
     * replacing only optical material. Row and icon text can remain unfilled. */
    static Spec resolveClassic(Role role,int[] p,int cta,int onCta,boolean material){
        int back=p[SURFACE],fill=0,ink=p[TEXT],edge=0;
        switch(role){
        case PRIMARY:fill=cta;ink=onCta;break;
        case SECONDARY:if(material)fill=p[SURFACE2];break;
        case OUTLINE:if(material)fill=p[SURFACE];edge=p[STROKE];break;
        case SELECTED:fill=p[TINT];ink=p[ACCENT];break;
        case ACCENT_TEXT:case SUBTLE:ink=p[MUTED];break;
        case DANGER:ink=p[DANGER];break;
        case WARNING:ink=p[WARN];break;
        default:break;
        }
        if(fill==0){
            int fg=onBoth(back,p[BG],ink,5.0),disabled=onBoth(back,p[BG],mix(fg,back,.5),3.0);
            int ring=onBoth(back,p[BG],p[ACCENT],3.0),border=edge==0?0:onBoth(back,p[BG],edge,3.0);
            int overlay=24;
            while(overlay>0&&Math.min(contrast(composite((overlay<<24)|(fg&0xffffff),back),fg),
                    contrast(composite((overlay<<24)|(fg&0xffffff),p[BG]),fg))<4.5)overlay--;
            return new Spec(0,fg,0,disabled,border,ring,overlay);
        }
        return fixed(fill,ink,back,edge,p[ACCENT]);
    }
    static Spec classicLens(int backdrop,int solid,int preferred,int focus){
        return fixed(solid|0xff000000,preferred,backdrop,0,focus);
    }
    static int classicTransportFill(int backdrop){return composite(0x47000000,backdrop);}
    static int classicTransportInk(int fill){return contrast(fill,0xff000000)>=contrast(fill,0xffffffff)?0xff000000:0xffffffff;}
    static Spec resolve(Role role,int[] p) {
        int fill=0,ink=p[TEXT],edge=0,back=p[SURFACE];
        switch(role) {
        case PRIMARY: fill=p[ACCENT];ink=p[ON_ACCENT];break;
        case SECONDARY: fill=p[SURFACE2];break;
        case OUTLINE: edge=p[STROKE];break;
        case ACCENT_TEXT: ink=p[ACCENT];break;
        case DANGER: fill=p[ROSE];ink=p[DANGER];break;
        case WARNING: ink=p[WARN];break;
        case SELECTED: fill=p[TINT];ink=p[ACCENT];break;
        case SUBTLE: ink=p[MUTED];break;
        default: break;
        }
        if(fill!=0) return fixed(fill,ink,back,edge,p[ACCENT]);
        // Transparent actions are used on both page canvas and raised card surface.
        int fg=onBoth(back,p[BG],ink,5.0);
        int disabled=onBoth(back,p[BG],mix(fg,back,.5),3.0);
        int ring=onBoth(back,p[BG],p[ACCENT],3.0);
        int border=edge==0?0:onBoth(back,p[BG],edge,3.0);
        int overlay=24;
        while(overlay>0 && Math.min(contrast(composite((overlay<<24)|(fg&0xffffff),back),fg),
                contrast(composite((overlay<<24)|(fg&0xffffff),p[BG]),fg))<4.5) overlay--;
        return new Spec(0,fg,0,disabled,border,ring,overlay);
    }
}
