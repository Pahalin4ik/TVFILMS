# Kotlinx Serialization (обов'язково для DataStore історії та DTO)
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.pavlo.tvfilms.**$$serializer { *; }
-keepclassmembers class com.pavlo.tvfilms.** {
    *** Companion;
}
-keepclasseswithmembers class com.pavlo.tvfilms.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp / Retrofit
-dontwarn okhttp3.**
-dontwarn okio.**