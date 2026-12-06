# Rust calls these by name through JNI (Activity class loader + GetStaticMethodID),
# and implements NativeBridge's `external` methods as Java_com_mattaatta_*.
# R8 must not rename or remove any of them.
-keep class com.mattaatta.NativeBridge { *; }
-keep class com.mattaatta.KeyStoreBridge { *; }
-keep class com.mattaatta.MainActivity { *; }
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# GameActivity is created and called from native code (android-activity crate).
-keep class com.google.androidgamesdk.** { *; }

# Keep line numbers for readable crash reports, hide the source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
