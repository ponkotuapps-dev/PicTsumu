# Each JAR has its own META-INF/MANIFEST.MF. Class filters use . for / and ? for literal punctuation.
-dontnote META?INF.MANIFEST?MF

# Inlining inputScale into TableLayout.plan produces an invalid stack map at the loop header.
-keepclassmembers,allowshrinking,allowobfuscation class dev.ponkotuapps.picTsumu.common.model.TableLayout {
    private float inputScale(...);
}

# OkHttp checks for these optional TLS providers at runtime.
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# These declarations are used in GraalVM native images, not the bundled JVM.
-dontwarn com.oracle.svm.core.annotate.**
-dontwarn org.graalvm.nativeimage.hosted.**

# Room looks up these generated implementations by name on the JVM.
-keepnames class dev.ponkotuapps.picTsumu.common.db.FailureDatabase
-keepnames class dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
-keep class dev.ponkotuapps.picTsumu.common.db.FailureDatabase_Impl {
    public <init>();
}
-keep class dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase_Impl {
    public <init>();
}

# Bundled SQLite registers its JNI methods by class name and signature.
-keepclasseswithmembers,includedescriptorclasses class androidx.sqlite.driver.bundled.** {
    native <methods>;
}

# Keep Okio method signatures and implementations consistent across its JVM facade classes.
-keep,allowshrinking,allowobfuscation class okio.** {
    *;
}
