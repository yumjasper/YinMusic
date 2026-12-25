package com.ttmusic.app;

/** DP-only layout policy. Window inputs are already reduced by actual safe insets. */
final class ResponsiveCarLayout {
    static final int TARGET=76, RAIL=100, OUTER=32, INNER=24, ART=54, GAP=12, META=80;
    private ResponsiveCarLayout(){}
    static boolean rail(int width,int height,boolean car){
        return width>=740 || (width>=540 && height<(car?540:465)) || (car && width>=350 && height<410);
    }
    static final class Mini {
        final int target;
        final boolean artwork,next,previous,queue,meter;
        Mini(int w,boolean car) {
            target=car?TARGET:48;
            int available=Math.max(0,w-OUTER-INNER);
            int base=target+META;
            // A real primary control and a tappable title area take priority.
            artwork=available>=base+(car?ART:48)+GAP;
            if(artwork)base+=(car?ART:48)+GAP;
            next=available>=base+target;
            if(next)base+=target;
            previous=available>=base+target;
            if(previous)base+=target;
            queue=available>=base+target;
            if(queue)base+=target;
            meter=available>=base+21;
        }
    }
    static Mini mini(int contentWidth,boolean car){return new Mini(contentWidth,car);}
}