# Obfuscate our CLI and common code. Preserve third-party services, JNI and reflection.
-dontshrink
-dontoptimize
-keep class dev.ponkotuapps.picTsumu.cliJvm.MainKt {
    public static void main(java.lang.String[]);
}
-keepattributes SourceFile,LineNumberTable,*Annotation*,InnerClasses,EnclosingMethod,Signature
-keep class dev.ponkotuapps.picTsumu.common.db.**Database
-keep class dev.ponkotuapps.picTsumu.common.db.**Database_Impl { public <init>(); }
-keep class **$$serializer { *; }
-dontnote **$$serializer
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    static *** Companion;
    public static *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class **$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
