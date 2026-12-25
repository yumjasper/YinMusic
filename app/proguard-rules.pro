# YinMusic release size optimization.
# Preserve all product/backend and integrated authored UI code. The dominant
# untrimmed weight is dependency DEX (especially extended Material icons).
# R8 can discard unused dependency code without altering user-facing features.
-keep class com.olbyine.music.** { *; }
-keep class com.ttmusic.app.** { *; }
-keep class io.github.zennmn.lyrickt.** { *; }
-keep class com.beatofthedrum.alacdecoder.** { *; }
-keep class org.nift4.alacdecoder.** { *; }

# JVM/Android entry points looked up by external WebView JavaScript and JNI.
# Application classes above already retain them; keep explicit future-proof rules.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# Keep application package identity, Manifest-defined component methods/classes,
# media/session receiver/service entry points, BYD, dynamic bridge and updater
# through the preserved app and native package rules. AndroidX library consumers
# contribute their own official R8 rules; do not blanket keep androidx.* or icons.
