# The default Android rules preserve native entry points. jni_bridge.c also
# resolves these methods by name and descriptor on the callback objects.
-keepclassmembers class * implements dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge$Events {
    public void onProgress(long, long);
    public void onWarning(java.lang.String);
    public void onLog(java.lang.String);
    public void onError(java.lang.String);
}
-keepclassmembers class * implements dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge$ThumbnailEvents {
    public void onThumbnailResult(long, long, long, long);
}
-keepclassmembers class * implements dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge$TextBoundsEvents {
    public void onTextBoundsResult(long, long, long, long, long, long, int[], long[]);
}
