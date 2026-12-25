package com.ttmusic.app;

/** Main-looper seek serialization. A previous engine sample cannot overwrite the latest requested UI time. */
final class SeekFence {
    private int issued=-1,desired=-1;
    boolean pending(){return issued>=0;}
    int desired(){return desired;}
    // Return an engine seek to issue only when none is outstanding; latest requested target wins.
    int request(int target){desired=Math.max(0,target);if(pending())return -1;issued=desired;return issued;}
    // Completion identifies the sole in-flight engine command. Issue a replacement only when necessary.
    int complete(){
        if(!pending())return -1;
        if(desired!=issued){issued=desired;return issued;}
        reset();return -1;
    }
    int position(int engine,int prior){return pending()?desired:engine>=0?engine:prior;}
    void reset(){issued=desired=-1;}
}
