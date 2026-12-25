package com.ttmusic.app;

import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/** Distinct request identity even when URL/dimensions repeat; weak owners, no captured callbacks retained. */
final class ArtworkRequestGate<T> {
    private final WeakHashMap<T,Object> active=new WeakHashMap<>();
    synchronized Object begin(T owner){Object token=new Object();active.put(owner,token);return token;}
    synchronized boolean current(T owner,Object token,BooleanSupplier stillValid){
        if(active.get(owner)!=token)return false;
        try{return stillValid==null||stillValid.getAsBoolean();}catch(RuntimeException ignored){return false;}
    }
}
