# Keep kotlinx.serialization runtime & generated serializers
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.wristdiscover.core.model.**$$serializer { *; }
-keepclassmembers class com.wristdiscover.core.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class com.wristdiscover.core.model.** { *; }
-keepclasseswithmembers class com.wristdiscover.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep WearableListenerService and Entry Points
-keep class com.wristdiscover.wear.sync.WatchSyncListenerService { *; }
-keep class com.wristdiscover.wear.MainActivity { *; }

# Keep Jsoup & OkHttp clean under R8
-dontwarn org.jsoup.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
