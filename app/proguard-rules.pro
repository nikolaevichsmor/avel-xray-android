# Keep gomobile bindings for Xray-core.
-keep class libv2ray.** { *; }
-keep class go.** { *; }

# Keep Gson models and generic signatures for encrypted state serialization.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep class io.github.nikolaevichsmor.avel.model.** { *; }
-keep class io.github.nikolaevichsmor.avel.update.** { *; }
-dontwarn com.google.gson.**
