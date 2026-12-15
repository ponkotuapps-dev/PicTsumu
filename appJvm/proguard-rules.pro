-printmapping build/desktop-mapping.txt
-keepattributes SourceFile,LineNumberTable

# Each JAR has its own META-INF/MANIFEST.MF. Class filters use . for / and ? for literal punctuation.
-dontnote META?INF.MANIFEST?MF

# These JetBrains JARs contain empty module metadata alongside the AndroidX implementations.
# Match the extension separator with ? because ProGuard translates dots to path separators.
-dontnote META-INF.savedstate-compose?kotlin_module
-dontnote META-INF.navigationevent-compose?kotlin_module
-dontnote META-INF.runtime-saveable?kotlin_module
-dontnote META-INF.lifecycle-runtime-compose?kotlin_module
-dontnote META-INF.runtime?kotlin_module

# Both navigationevent-compose JARs contain the same license text.
-dontnote META-INF.androidx.navigationevent.navigationevent-compose.LICENSE?txt

# Inlining inputScale into TableLayout.plan produces an invalid stack map at the loop header.
-keepclassmembers,allowshrinking,allowobfuscation class dev.ponkotuapps.picTsumu.common.model.TableLayout {
    private float inputScale(...);
}

# OkHttp checks for these optional TLS providers at runtime.
-dontnote org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontnote org.conscrypt.Conscrypt$Version
-dontnote org.openjsse.net.ssl.OpenJSSE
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
