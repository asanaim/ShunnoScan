# Tesseract4Android calls back into Java from native code (field and method names must survive).
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
# ML Kit and Play services ship their own consumer rules.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ML Kit resolves its internal services by Class at runtime (Firebase components, LazyInstanceMap).
# R8 class merging and removal in that code produced a NullPointerException in
# GmsDocumentScanner.getStartScanIntent on a device (3.0.2), while the same unshrunk code returns
# a valid IntentSender. Keep ML Kit, its component runtime and Play services' ML Kit internals as is.
-keep class com.google.mlkit.** { *; }
-keep class com.google.firebase.components.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class com.google.android.gms.common.internal.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
