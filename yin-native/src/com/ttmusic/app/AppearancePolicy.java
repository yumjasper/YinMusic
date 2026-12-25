package com.ttmusic.app;

/** Pure resolution rules. Device appearance and app style are independent. */
final class AppearancePolicy {
    private AppearancePolicy(){}
    static String skin(String saved){return "classic".equals(saved)?"classic":"glass";}
    static String mode(String saved){return "light".equals(saved)||"dark".equals(saved)?saved:"system";}
    static String migratedMode(String oldSkin,String oldGlassAppearance,String existingGlobal){
        if("system".equals(existingGlobal)||"light".equals(existingGlobal)||"dark".equals(existingGlobal))return existingGlobal;
        // Old Classic/ColorOS/HyperOS followed the system; preserve that behavior.
        return "glass".equals(oldSkin)?mode(oldGlassAppearance):"system";
    }
    static boolean light(String mode,boolean deviceNight){return "light".equals(mode)||(!"dark".equals(mode)&&!deviceNight);}
}
