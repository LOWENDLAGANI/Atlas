# Kotlinx Serialization keeps generated serializers through the companion objects.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class com.atlas.stream.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.atlas.stream.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
