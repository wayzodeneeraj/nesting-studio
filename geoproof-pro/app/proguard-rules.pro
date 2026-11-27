# GeoProof Pro R8 / ProGuard rules.
# AndroidX, Room, Compose, kotlinx.serialization, CameraX and ML Kit ship their own consumer rules.

# --- kotlinx.serialization: keep generated serializers of app models (settings, templates, routes) ---
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers @kotlinx.serialization.Serializable class com.geoproof.pro.** {
    static **$Companion Companion;
    public static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.geoproof.pro.**$$serializer { *; }
-keepclassmembers enum com.geoproof.pro.** { *; }

# --- PdfBox-Android (uses reflection for fonts, filters and security handlers) ---
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn javax.xml.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
# Security handlers are looked up reflectively for encrypted PDFs.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }

# --- AndroidSVG ---
-keep class com.caverock.androidsvg.** { *; }
-dontwarn com.caverock.androidsvg.**

# Keep line numbers for readable crash traces (no crash reporting is bundled).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
