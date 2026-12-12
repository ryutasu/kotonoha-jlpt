# kotlinx.serialization: keep generated serializers.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class io.github.ryutasu.kotonoha.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class io.github.ryutasu.kotonoha.**$$serializer { *; }
