package com.ttmusic.app;
/** Pure presentation state for measured native lyric rows. No Android dependency. */
final class LyricMotion {
    static class Spring {
        float y,velocity,scale=1,opacity=1;
        boolean positioned;
        boolean step(float target,float targetScale,float targetOpacity,float dt,boolean animate){
            if(!positioned||!animate){
                positioned=true;y=target;velocity=0;scale=targetScale;opacity=targetOpacity;return false;
            }
            dt=Math.max(.004f,Math.min(.033f,dt));
            float displacement=target-y;
            velocity+=(displacement*150f-velocity*22f)*dt;
            y+=velocity*dt;
            scale=ease(scale,targetScale,dt,11f);opacity=ease(opacity,targetOpacity,dt,13f);
            if(Math.abs(displacement)<.22f&&Math.abs(velocity)<1f){y=target;velocity=0;}
            return Math.abs(y-target)>.25f||Math.abs(velocity)>1f||
                Math.abs(scale-targetScale)>.002f||Math.abs(opacity-targetOpacity)>.004f;
        }
    }
    static final class Focus {
        int current=-1,index=-1,interludeNext=-1,start,end;
        void resolve(TimedLyrics.Document doc,int ms,int trackDuration){
            int next=doc.activeLineIndex(ms),prev=doc.precedingLineIndex(ms),after=-1;
            for(int i=Math.max(0,prev+1);i<doc.lines.size();i++){
                TimedLyrics.Line line=doc.lines.get(i);
                if(!line.background&&line.startMs>ms){after=i;break;}
            }
            start=prev<0?0:endOf(doc.lines.get(prev),trackDuration);
            end=after<0?0:doc.lines.get(after).startMs;
            interludeNext=next<0&&after>=0&&(long)end-start>=4000&&ms>=start&&ms<end?after:-1;
            if(next<0&&interludeNext<0)next=prev;
            current=next;index=interludeNext>=0?interludeNext:next>=0?next:0;
        }
    }
    static int endOf(TimedLyrics.Line line,int trackDuration){
        return line.endMs>=0?line.endMs:trackDuration>line.startMs?trackDuration:Integer.MAX_VALUE;
    }
    private static float ease(float from,float to,float dt,float rate){return from+(to-from)*(1-(float)Math.exp(-dt*rate));}
    private LyricMotion(){}
}