# ONNX Runtime uses JNI and reflection into its own classes.
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Coroutines (service loader / debug agent).
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**
