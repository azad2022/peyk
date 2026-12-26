# ==============================================================================
# Peyk Release Hardening & Anti-Reverse-Engineering Rules (R8 Full Mode)
# ==============================================================================

# 1. Flatten package hierarchy and mask original Kotlin source file names.
#    Play Console can still deobfuscate stack traces using mapping.txt.
-repackageclasses 'o'
-allowaccessmodification
-renamesourcefileattribute P

# Preserve only metadata required for reflection-based serializers, annotations,
# Kotlin metadata checks, and WebView JavaScript bridges.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,JavascriptInterface

# 2. Strip verbose, debug, and info logging calls in release builds.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# 3. Explicitly kept entry points (@androidx.annotation.Keep).
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# 4. WebView @JavascriptInterface bridge contract (SandboxedGameWebView).
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# 5. Room Database generated implementation lookup (Class.forName("*_Impl")).
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# 6. kotlinx.serialization (P2pPacket wire format, Navigation routes, Games, Mesh).
#    Keeps serializer factories and descriptors while still obfuscating app logic.
-if @kotlinx.serialization.Serializable class com.example.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class com.example.**
-keepclassmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class com.example.**
-keep,includedescriptorclasses class <1>$$serializer { *; }

# Keep @Serializable Navigation routes intact for NavController.toRoute<T>() / hasRoute<T>()
-keep,includedescriptorclasses class com.example.ui.navigation.** { *; }

# 7. Enums persisted by .name / Enum.valueOf() in Room, DataStore, and P2P packets.
-keepclassmembers enum com.example.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep enum com.example.data.local.* { *; }
-keep enum com.example.data.prefs.VideoCallQuality { *; }
-keep enum com.example.ui.theme.ChatVisualStyle { *; }
-keep enum com.example.ui.theme.AppDarkMode { *; }
-keep enum com.example.p2p.mesh.PeerLinkKind { *; }

# 8. Android Parcelable CREATOR contract.
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# 9. Google ARCore & MediaPipe Tasks Vision (native JNI callbacks)
-keep class com.google.ar.core.** { *; }
-dontwarn com.google.ar.core.**
-keep class com.google.mediapipe.** { *; }
-dontwarn com.google.mediapipe.**

