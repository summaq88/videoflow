# kotlinx.serialization: keep generated serializers for catalog DTOs
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.arabicuniversal.core.data.remote.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.arabicuniversal.core.data.remote.**$$serializer { *; }
