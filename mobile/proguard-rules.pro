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

# Keep Android services & WorkManager workers
-keep class com.wristdiscover.mobile.trainer.DiscoverTrainerService { *; }
-keep class com.wristdiscover.mobile.sync.PhoneSyncListenerService { *; }
-keep class com.wristdiscover.mobile.sync.FeedSyncWorker { *; }
-keep class com.wristdiscover.mobile.MainActivity { *; }

# Keep Jsoup & OkHttp clean under R8
-dontwarn org.jsoup.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
