# Keep kotlinx.serialization generated serializers and serializable models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.altsquad.gemini.data.**$$serializer { *; }
-keepclassmembers class app.altsquad.gemini.data.** {
    *** Companion;
}
-keepclasseswithmembers class app.altsquad.gemini.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
