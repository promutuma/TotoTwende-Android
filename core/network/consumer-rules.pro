# Retrofit 2.11, OkHttp and kotlinx.serialization ship their own R8 rules, but R8 full mode
# (AGP 8+) still strips the generic signatures Retrofit reads from our suspend service
# methods (Response<T> inside Continuation<...>). Without these rules a release build fails
# every call with "Unable to create converter for class java.lang.Object" (seen on the
# emulator, 2026-12-06), which the app shows as "offline".

-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# The Retrofit service interfaces (DeviceService, ParentService) with their full signatures.
-keep,allowobfuscation interface com.eelam.tototwende.core.network.DeviceService { *; }
-keep,allowobfuscation interface com.eelam.tototwende.core.network.ParentService { *; }

# Types that appear in those signatures must keep their generic information.
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking interface retrofit2.Call

# Request and response bodies: kotlinx.serialization looks up each class's serializer.
-keep,allowobfuscation @kotlinx.serialization.Serializable class com.eelam.tototwende.core.network.** { *; }
