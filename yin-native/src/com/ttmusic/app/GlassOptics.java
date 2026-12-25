package com.ttmusic.app;
final class GlassOptics {
    private static final int NIGHT_DEEP=0xff060a13, NIGHT=0xff0b1322,
            MOON_STEEL=0xff33517a, CHAMPAGNE=0xffe4b863;
    private GlassOptics(){}
    private static int rgb(int r,int g,int b){return 0xff000000|(r<<16)|(g<<8)|b;}
    private static int red(int c){return (c>>>16)&255;}
    private static int green(int c){return (c>>>8)&255;}
    private static int blue(int c){return c&255;}
    // Softer YinMusic-inspired light/dark fields. Both share the same
    // space, phase and smooth two-mode optical flow, not the logo bitmap.
    static int[] generateScene(int w,int h){return generateScene(w,h,0f,false);}
    static int[] generateScene(int w,int h,float phase){return generateScene(w,h,phase,false);}
    static int[] generateScene(int w,int h,float phase,boolean light) {
        return generateScene(w,h,phase,light,null);
    }
    static int[] generateScene(int w,int h,float phase,boolean light,Palette palette) {
        int[] data=new int[w*h];
        double angle=phase*Math.PI*2d;
        float sine=(float)Math.sin(angle),cosine=(float)Math.cos(angle);
        float warmth=(1f-cosine)*.5f;
        // User attachment: midnight slate, two cool pools and a much
        // weaker champagne reflection. Pearlescent day scene uses the same
        // spatial structure; color belongs to light, not the glass.
        int blue=light?0xffc4d5e9:MOON_STEEL;
        int reflected=light?0xffd1dce8:0xff233d61;
        int warm=light?0xffeee4ce:CHAMPAGNE;
        int baseTop=light?0xfff5f5f2:NIGHT;
        int baseBottom=light?0xffe8edf2:NIGHT_DEEP;
        if(palette!=null){
            // Neutral cover pixels define the entire low-frequency base,
            // not merely the light spots. A truly gray cover stays gray.
            baseTop=light?mix(0xfff4f4f4,palette.neutral,.12f):mix(0xff0a0a0a,palette.neutral,.035f);
            baseBottom=light?mix(0xffe6e6e6,palette.neutral,.09f):mix(0xff040404,palette.neutral,.025f);
            // Derive every light color from actual sampled cover pixels.
            // Neutral covers remain neutral; do not invent unrelated hues.
            int p=palette.primary,q=palette.secondary,bg=palette.neutral;
            int pTone=light?mix(0xffeeeeee,p,.36f):mix(0xff292929,p,.70f);
            int qTone=light?mix(0xfff3f3f3,q,.31f):mix(0xff303030,q,.62f);
            int nTone=light?mix(0xfff5f5f5,bg,.22f):mix(0xff222222,bg,.44f);
            blue=mix(pTone,qTone,.12f+.24f*warmth);
            reflected=mix(qTone,pTone,.18f+.22f*warmth);
            warm=mix(nTone,pTone,.23f+.25f*warmth);
        }
        for(int y=0;y<h;y++) {
            float v=(y+.5f)/h;
            for(int x=0;x<w;x++) {
                float u=(x+.5f)/w;
                int col=mix(baseTop,baseBottom,light?.17f+.59f*v:.22f+.58f*v);
                // Exactly three broad pools, fixed in window coordinates.
                // Subtle phase drift preserves stable light direction.
                col=mix(col,blue,((light?.46f:.64f)-(light?.04f:.07f)*warmth)
                        *spot(u,v,.13f+.035f*sine,.18f+.025f*cosine,.88f,.66f));
                col=mix(col,reflected,((light?.26f:.47f)+(light?.025f:.035f)*warmth)
                        *spot(u,v,.86f-.025f*cosine,.64f-.027f*sine,.78f,.76f));
                col=mix(col,warm,((light?.16f:.09f)+(light?.02f:.022f)*warmth)
                        *spot(u,v,.78f-.024f*sine,.23f+.028f*cosine,.67f,.61f));
                data[y*w+x]=exposureCap(col,false,light);
            }
        }
        return data;
    }
    private static final double[] LINEAR = new double[256];
    static {
        for(int i=0;i<256;i++) { double c=i/255.;LINEAR[i]=c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4); }
    }
    static double luminance(int c){return .2126*LINEAR[red(c)]+.7152*LINEAR[green(c)]+.0722*LINEAR[blue(c)];}
    private static int scale(int c,float factor){return rgb(clamp(red(c)*factor),clamp(green(c)*factor),clamp(blue(c)*factor));}
    static int whiteWash(int c,int alpha) {
        int t=255-alpha;
        return rgb((red(c)*t+255*alpha+127)/255,(green(c)*t+255*alpha+127)/255,
                (blue(c)*t+255*alpha+127)/255);
    }
    static int exposureCap(int c,boolean blurred){return exposureCap(c,blurred,false);}
    static int exposureCap(int c,boolean blurred,boolean light) {
        if(light){
            // A gentle luminance floor on pearl mode prevents the 1.8
            // backdrop saturation pass introducing dark/high-sat patches.
            // Raise toward white only where necessary, by hue-neutral wash.
            final double floor=.66;
            if(luminance(c)>=floor)return c;
            int lo=0,hi=255;
            while(lo<hi){
                int mid=(lo+hi)/2;
                if(luminance(whiteWash(c,mid))>=floor)hi=mid;else lo=mid+1;
            }
            return whiteWash(c,lo);
        }
        // Lower peak exposure makes the dark optical field notably softer.
        // Reserve room for the highest 14% glass overlay (36/255).
        final double ceiling=.062;
        if(luminance(blurred?whiteWash(c,36):c)<=ceiling)return c;
        float lo=0f,hi=1f;
        for(int n=0;n<10;n++){
            float mid=(lo+hi)*.5f;
            int x=scale(c,mid);
            if(luminance(blurred?whiteWash(x,36):x)<=ceiling)lo=mid;
            else hi=mid;
        }
        return scale(c,lo);
    }
    static final class Palette {
        final int primary,secondary,neutral;
        Palette(int primary,int secondary,int neutral){this.primary=primary;this.secondary=secondary;this.neutral=neutral;}
        @Override public boolean equals(Object o){
            if(!(o instanceof Palette))return false;Palette p=(Palette)o;
            return primary==p.primary&&secondary==p.secondary&&neutral==p.neutral;
        }
        @Override public int hashCode(){return (31*primary+secondary)*31+neutral;}
    }
    /**
     * Actual low-resolution cover field, not merely a three-color palette.
     * Pre-blur album detail once into two spatial frequency bands; no text,
     * artist image or raw album content is rendered legibly in the background.
     */
    static final class AlbumField {
        final Palette palette;
        final int width,height;
        final int[] smooth,soft;
        private final int signature;
        AlbumField(Palette palette,int w,int h,int[] smooth,int[] soft){
            this.palette=palette;this.width=w;this.height=h;this.smooth=smooth;this.soft=soft;
            signature=31*java.util.Arrays.hashCode(smooth)+java.util.Arrays.hashCode(soft);
        }
        @Override public int hashCode(){return signature;}
        @Override public boolean equals(Object object){
            if(!(object instanceof AlbumField))return false;
            AlbumField f=(AlbumField)object;
            return width==f.width && height==f.height && signature==f.signature
                    && palette.equals(f.palette) && java.util.Arrays.equals(smooth,f.smooth)
                    && java.util.Arrays.equals(soft,f.soft);
        }
    }
    static AlbumField prepareAlbum(int[] pixels,int w,int h){
        if(pixels==null||w<1||h<1||pixels.length!=w*h)return null;
        Palette palette=extractPalette(pixels);
        if(palette==null)return null;
        int[] a=new int[pixels.length],tmp=new int[pixels.length];
        for(int i=0;i<a.length;i++){
            int alpha=pixels[i]>>>24;
            // Transparent album corners are neutral, not opaque black.
            a[i]=mix(palette.neutral,pixels[i]|0xff000000,alpha/255f);
        }
        int radius=Math.max(1,Math.round(Math.min(w,h)*.065f));
        for(int j=0;j<2;j++){
            blurHorizontal(a,tmp,w,h,radius);blurVertical(tmp,a,w,h,radius);
        }
        int[] soft=a.clone();
        int secondRadius=Math.max(1,Math.round(Math.min(w,h)*.13f));
        blurHorizontal(soft,tmp,w,h,secondRadius);blurVertical(tmp,soft,w,h,secondRadius);
        return new AlbumField(palette,w,h,a,soft);
    }

    /**
     * Original CPU inverse-flow mesh. Two low-frequency warped cover
     * bands are sampled in continuously rotating/shearing fields. Unlike
     * the generic three-spot scene, this preserves spatial color structure
     * from the actual current cover. No source shader/mesh code reused.
     */
    private static final int FLOW_COLS=12,FLOW_ROWS=16;
    private static float lerp(float a,float b,float t){return a+(b-a)*t;}
    private static float mirror(float u){
        float t=u%2f;if(t<0f)t+=2f;return t<=1f?t:2f-t;
    }
    private static int sample(int[] img,int w,int h,float x,float y){
        x=mirror(x)*(w-1);y=mirror(y)*(h-1);
        int i=(int)x,j=(int)y,ii=Math.min(w-1,i+1),jj=Math.min(h-1,j+1);
        float fx=x-i,fy=y-j;
        return mix(mix(img[j*w+i],img[j*w+ii],fx),mix(img[jj*w+i],img[jj*w+ii],fx),fy);
    }
    private static float[] flowMesh(float phase){
        final double t=phase*Math.PI*2d;
        float[] mesh=new float[(FLOW_COLS+1)*(FLOW_ROWS+1)*4];
        float cx=.47f+.075f*(float)Math.cos(t),cy=.51f+.09f*(float)Math.sin(t);
        float cx2=.53f+.09f*(float)Math.sin(t+.8),cy2=.48f-.065f*(float)Math.cos(t+.8);
        int n=0;
        for(int j=0;j<=FLOW_ROWS;j++)for(int i=0;i<=FLOW_COLS;i++){
            float u=i/(float)FLOW_COLS,v=j/(float)FLOW_ROWS;
            float dx=u-cx,dy=v-cy,r2=dx*dx+dy*dy;
            double twist=.95*Math.sin(t+.4+2.35*r2)+.30*Math.cos(t*2d+v*3.1);
            float a=(float)Math.cos(twist),b=(float)Math.sin(twist);
            // The varying twist depends on radius, so this is no rigid
            // rotation. Continuous cross-axis shear creates long folds.
            mesh[n++]=cx+(a*dx-b*dy)*1.06f+.105f*(float)Math.sin(t+v*4.7);
            mesh[n++]=cy+(b*dx+a*dy)*1.06f+.085f*(float)Math.cos(t+u*4.4);
            dx=u-cx2;dy=v-cy2;r2=dx*dx+dy*dy;
            twist=-.76*Math.cos(t+1.3+3.0*r2)+.36*Math.sin(t*2d+u*3.5);
            a=(float)Math.cos(twist);b=(float)Math.sin(twist);
            mesh[n++]=cx2+(a*dx-b*dy)*.94f+.095f*(float)Math.cos(t+v*4.1+1.2);
            mesh[n++]=cy2+(b*dx+a*dy)*.94f-.10f*(float)Math.sin(t+u*4.8+.5);
        }
        return mesh;
    }
    private static float flow(float[] mesh,int offset,int component,float fx,float fy){
        int stride=(FLOW_COLS+1)*4;
        return lerp(lerp(mesh[offset+component],mesh[offset+4+component],fx),
                lerp(mesh[offset+stride+component],mesh[offset+stride+4+component],fx),fy);
    }
    /** Player-only exposure: richer actual album colors without sacrificing
     * standard text contrast. Generic scene retains its stricter night cap. */
    static int playerExposure(int color,boolean standardGlass,boolean light){
        if(light)return exposureCap(color,false,true);
        double ceiling=standardGlass?.16:.135;
        if(luminance(standardGlass?whiteWash(color,36):color)<=ceiling)return color;
        float lo=0f,hi=1f;
        for(int n=0;n<12;n++){
            float m=(lo+hi)*.5f;int v=scale(color,m);
            if(luminance(standardGlass?whiteWash(v,36):v)<=ceiling)lo=m;else hi=m;
        }
        return scale(color,lo);
    }
    static int opticalFilter(int color,boolean player,boolean side,boolean light){
        int saturated=saturate(color,side?1.5f:1.8f);
        return player?saturated:exposureCap(saturated,true,light);
    }
    static int sideTint(int color,float pressed){
        return mix(color,0xff000000,.28f+.045f*Math.max(0f,Math.min(1f,pressed)));
    }
    /** Player and lyric transports share this whole-band contrast rule.
     * The normal warm album uses white; a truly bright album can use black as one group.
     * Maintain at least 3:1 essential icon contrast across all sampled positions if possible. */
    static int transportInk(double lo,double hi){
        double white=1.05/(hi+.05),black=(lo+.05)/.05;
        if(white>=3.2)return 0xffffffff;
        if(black>=3.2)return 0xff000000;
        return white>=black?0xffffffff:0xff000000;
    }
    static int[] generatePlayerScene(int w,int h,float phase,boolean light,AlbumField album,boolean lyricReading){
        if(album==null)return generateScene(w,h,phase,light);
        int[] result=new int[w*h];
        float[] mesh=flowMesh(phase);
        Palette p=album.palette;
        int baseTop=light?mix(0xfff4f4f4,p.neutral,.12f):mix(0xff0a0a0a,p.neutral,.035f);
        int baseBottom=light?mix(0xffe6e6e6,p.neutral,.09f):mix(0xff040404,p.neutral,.025f);
        for(int y=0;y<h;y++){
            float v=(y+.5f)/h,gy=v*FLOW_ROWS;
            int row=Math.min(FLOW_ROWS-1,(int)gy);float fy=gy-row;
            int base=mix(baseTop,baseBottom,light?.17f+.59f*v:.22f+.58f*v);
            for(int x=0;x<w;x++){
                float u=(x+.5f)/w,gx=u*FLOW_COLS;
                int column=Math.min(FLOW_COLS-1,(int)gx);float fx=gx-column;
                int offset=(row*(FLOW_COLS+1)+column)*4;
                float u1=flow(mesh,offset,0,fx,fy),v1=flow(mesh,offset,1,fx,fy);
                float u2=flow(mesh,offset,2,fx,fy),v2=flow(mesh,offset,3,fx,fy);
                int a=sample(album.smooth,album.width,album.height,u1,v1);
                int b=sample(album.soft,album.width,album.height,u2,v2);
                float braid=.42f+.18f*(u1-u2)+.11f*(v1+v2-1f);
                int pigment=mix(a,b,braid);
                // Soft spatial light envelope derived from the *warped*
                // coordinates, not three fixed colored radial blobs.
                float dx=mirror(u1)-.5f,dy=mirror(v2)-.48f;
                float envelope=Math.max(0f,1f-1.4f*dx*dx-1.8f*dy*dy);
                float strength=(light?.42f:.76f)*(.62f+.38f*envelope);
                if(lyricReading){
                    // Readable stage treatment: less chromatic pressure near
                    // lyric content, retain the same moving fluid topology.
                    strength*=.72f;
                    pigment=mix(pigment,p.neutral,.15f);
                }
                int color=mix(base,pigment,strength);
                result[y*w+x]=playerExposure(color,false,light);
            }
        }
        return result;
    }

    /**
     * Reference player scene, separate from the legacy low-exposure AMLL
     * field and ordinary app chrome. True album pixels define all hues and
     * brightness. Independent spatial flow with two coarse frequencies, a
     * gentle scene scrim rather than a whole-frame luminance clipping cap.
     * Readability belongs to local text protection / adaptive foreground.
     */
    static int[] generatePlayerReferenceScene(int w,int h,float phase,AlbumField album,boolean lyricReading){
        if(album==null)return generateScene(w,h,phase,false);
        int[] result=new int[w*h];
        float[] mesh=flowMesh(phase);
        // The same real cover, phase and color field survives cover/lyric transitions.
        float scrim=.18f;
        for(int y=0;y<h;y++){
            float gy=(y+.5f)/h*FLOW_ROWS;
            int row=Math.min(FLOW_ROWS-1,(int)gy);float fy=gy-row;
            for(int x=0;x<w;x++){
                float gx=(x+.5f)/w*FLOW_COLS;
                int col=Math.min(FLOW_COLS-1,(int)gx);float fx=gx-col;
                int offset=(row*(FLOW_COLS+1)+col)*4;
                float u1=flow(mesh,offset,0,fx,fy),v1=flow(mesh,offset,1,fx,fy);
                float u2=flow(mesh,offset,2,fx,fy),v2=flow(mesh,offset,3,fx,fy);
                int a=sample(album.smooth,album.width,album.height,u1,v1);
                int b=sample(album.soft,album.width,album.height,u2,v2);
                float weight=.18f+.26f*mirror(u1+v2);
                int pigment=mix(a,b,weight);
                // Do not lift black covers into invented gray or tint light
                // covers pearl: actual tonal range remains visible.
                result[y*w+x]=mix(saturate(pigment,1.12f),0xff000000,scrim);
            }
        }
        return result;
    }

    /** Small real-cover sample; neutral pixels contribute to base tone while
     * chromatic histogram retains a cover's actual low-saturation colors. */
    static Palette extractPalette(int[] pixels){
        if(pixels==null||pixels.length==0)return null;
        final int bins=24;
        double[] weight=new double[bins],rs=new double[bins],gs=new double[bins],bs=new double[bins];
        double nr=0,ng=0,nb=0,nw=0,chromaticSum=0;
        for(int c:pixels){
            int alpha=c>>>24;if(alpha<64)continue;
            int r=red(c),g=green(c),b=blue(c),hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b));
            double a=alpha/255.;nr+=r*a;ng+=g*a;nb+=b*a;nw+=a;
            int chroma=hi-lo;if(chroma<10||hi<18)continue;
            float h;
            if(hi==r)h=(g-b)/(float)chroma+(g<b?6f:0f);
            else if(hi==g)h=2f+(b-r)/(float)chroma;
            else h=4f+(r-g)/(float)chroma;
            int bin=Math.min(bins-1,Math.max(0,(int)(h/6f*bins)));
            // Do not let tiny neon flecks suppress the substantial subdued
            // grass-green region of a predominantly monochrome cover.
            double score=a*Math.min(1d,chroma/56d)*(.32+.68*hi/255d);
            weight[bin]+=score;rs[bin]+=r*score;gs[bin]+=g*score;bs[bin]+=b*score;chromaticSum+=score;
        }
        if(nw<=0)return null;
        int neutral=rgb(clamp((float)(nr/nw)),clamp((float)(ng/nw)),clamp((float)(nb/nw)));
        if(chromaticSum/nw<.013d)return new Palette(neutral,neutral,neutral);
        int first=dominant(weight,-1);
        int second=dominant(weight,first);
        int p=binColor(first,weight,rs,gs,bs,neutral);
        int q=second>=0 && localWeight(second,weight) >= .18*localWeight(first,weight)
                ?binColor(second,weight,rs,gs,bs,neutral):mix(p,neutral,.23f);
        return new Palette(p,q,neutral);
    }
    private static double localWeight(int i,double[] w){
        return i<0?0:w[i]+.60*w[(i+w.length-1)%w.length]+.60*w[(i+1)%w.length];
    }
    private static int dominant(double[] weights,int avoid){
        int best=-1;double max=0;
        for(int i=0;i<weights.length;i++){
            if(avoid>=0){int d=Math.abs(i-avoid);if(Math.min(d,weights.length-d)<=2)continue;}
            double score=localWeight(i,weights);if(score>max){max=score;best=i;}
        }
        return best;
    }
    private static int binColor(int i,double[] w,double[] r,double[] g,double[] b,int fallback){
        if(i<0)return fallback;
        double sum=0,rs=0,gs=0,bs=0;
        for(int off=-1;off<=1;off++){
            int k=(i+off+w.length)%w.length;double t=off==0?1:.60;
            sum+=w[k]*t;rs+=r[k]*t;gs+=g[k]*t;bs+=b[k]*t;
        }
        return sum<=0?fallback:rgb(clamp((float)(rs/sum)),clamp((float)(gs/sum)),clamp((float)(bs/sum)));
    }
    /** A cover hue with a conservative 4.5:1 margin under all measured
     * 2.0.8/2.0.9 light/dark glass brightness bounds. */
    static int fallbackColor(Palette palette,boolean light,boolean panel,int stop){
        // Even without a bitmap allocation, derive a safe static gradient
        // from the current real cover instead of introducing purple/pink.
        if(palette==null){
            int c=light?(stop==0?0xffeef2f6:stop==1?0xfff4f2ed:0xffe8edf2)
                    :(stop==0?0xff16233a:stop==1?0xff0b1322:0xff060a13);
            return c;
        }
        int c;
        if(light){
            c=stop==0?mix(0xffeeeeee,palette.primary,.25f)
                    :stop==1?mix(0xfff3f3f3,palette.secondary,.22f)
                    :mix(0xffe6e6e6,palette.neutral,.10f);
        }else{
            c=stop==0?mix(0xff101010,palette.primary,.25f)
                    :stop==1?mix(0xff151515,palette.secondary,.22f)
                    :mix(0xff060606,palette.neutral,.035f);
        }
        return exposureCap(panel?saturate(c,1.8f):c,panel,light);
    }
    static int accent(Palette palette,boolean light){
        if(palette==null)return light?0xff40516a:0xfff4f8ff;
        int color=palette.primary;
        double threshold=light?.080:.90; // 4.5:1 against PLAYER standard glass Y<=.16
        int dest=light?0xff071018:0xfff8faff;
        for(int i=0;i<30;i++){
            if(light?luminance(color)<=threshold:luminance(color)>=threshold)return color;
            color=mix(color,dest,.08f);
        }
        return dest;
    }
    // Shape geometry used only for host clipping; true material rendered by KyantBackdrop.
    static float roundedRadius(float w,float h,float radius){return Math.max(0f,Math.min(radius,Math.min(w,h)*.5f));}
    static float roundedDistance(float x,float y,float w,float h,float r){
        r=roundedRadius(w,h,r);
        float qx=Math.abs(x-w*.5f)-(w*.5f-r),qy=Math.abs(y-h*.5f)-(h*.5f-r);
        return (float)Math.hypot(Math.max(qx,0f),Math.max(qy,0f))+Math.min(Math.max(qx,qy),0f)-r;
    }
    static float smoothUnit(float t){t=Math.max(0f,Math.min(1f,t));return t*t*(3f-2f*t);}
    static float viewportFeather(float x,float y,float l,float t,float r,float b,float width){
        float d=Math.min(Math.min(x-l,r-x),Math.min(y-t,b-y));
        return smoothUnit(d/Math.max(1f,width));
    }
    static float siblingFeather(float x,float y,float l,float t,float r,float b,float width){
        float dx=Math.max(0f,Math.max(l-x,x-r)),dy=Math.max(0f,Math.max(t-y,y-b));
        return smoothUnit((float)Math.hypot(dx,dy)/Math.max(1f,width));
    }
    static boolean containsRounded(float x,float y,float w,float h,float r){
        if(x<0||y<0||x>=w||y>=h)return false;
        r=roundedRadius(w,h,r);
        if(r<=0f)return true;
        float dx=Math.max(0,Math.abs(x-w*.5f)-(w*.5f-r));
        float dy=Math.max(0,Math.abs(y-h*.5f)-(h*.5f-r));
        return dx*dx+dy*dy<=r*r;
    }
    private static float spot(float x,float y,float cx,float cy,float rx,float ry) {
        float dx=(x-cx)/rx,dy=(y-cy)/ry;
        float t=Math.max(0f,1f-dx*dx-dy*dy);
        return t*t;
    }
    private static int mix(int a,int b,float t) {
        t=Math.max(0f,Math.min(1f,t));
        return rgb(Math.round(red(a)+(red(b)-red(a))*t),
                Math.round(green(a)+(green(b)-green(a))*t),
                Math.round(blue(a)+(blue(b)-blue(a))*t));
    }
    static int saturate(int color,float factor) {
        float r=red(color),g=green(color),b=blue(color);
        float l=.213f*r+.715f*g+.072f*b;
        return rgb(clamp(l+(r-l)*factor),clamp(l+(g-l)*factor),clamp(l+(b-l)*factor));
    }
    private static int clamp(float x) { return Math.max(0,Math.min(255,Math.round(x))); }
    private static int edge(int i,int n) { return Math.max(0,Math.min(n-1,i)); }

    // Edge extension avoids a black halo at the actual screen borders.
    static void blurHorizontal(int[] in,int[] out,int w,int h,int r) {
        int n=2*r+1;
        for(int y=0;y<h;y++) {
            int start=y*w,rs=0,gs=0,bs=0;
            for(int k=-r;k<=r;k++) {
                int c=in[start+edge(k,w)]; rs+=red(c);gs+=green(c);bs+=blue(c);
            }
            for(int x=0;x<w;x++) {
                out[start+x]=rgb((rs+n/2)/n,(gs+n/2)/n,(bs+n/2)/n);
                int add=in[start+edge(x+r+1,w)],sub=in[start+edge(x-r,w)];
                rs+=red(add)-red(sub);gs+=green(add)-green(sub);bs+=blue(add)-blue(sub);
            }
        }
    }
    static void blurVertical(int[] in,int[] out,int w,int h,int r) {
        int n=2*r+1;
        for(int x=0;x<w;x++) {
            int rs=0,gs=0,bs=0;
            for(int k=-r;k<=r;k++) {
                int c=in[edge(k,h)*w+x];rs+=red(c);gs+=green(c);bs+=blue(c);
            }
            for(int y=0;y<h;y++) {
                out[y*w+x]=rgb((rs+n/2)/n,(gs+n/2)/n,(bs+n/2)/n);
                int add=in[edge(y+r+1,h)*w+x],sub=in[edge(y-r,h)*w+x];
                rs+=red(add)-red(sub);gs+=green(add)-green(sub);bs+=blue(add)-blue(sub);
            }
        }
    }

}
