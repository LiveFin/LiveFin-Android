-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.livefin.android.**$$serializer { *; }
-keepclassmembers class com.livefin.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.livefin.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}
