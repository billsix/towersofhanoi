# R8 rules of the rustEngine flavour only, on top of proguard-rules.pro.
#
# The Rust engine is reached through JNA, which finds Java members by name from native
# code and by reflection, where R8 cannot see the use:
#
# - JNA itself: libjnidispatch.so looks up classes, fields and methods of com.sun.jna by
#   name when it loads.
# - The UniFFI bindings: Native.register binds each `external fun` of the generated
#   library objects to the Rust symbol of the same name, and JNA reads the fields of every
#   Structure subclass (RustBuffer, the call status, the callback tables) by reflection,
#   in the order their @Structure.FieldOrder annotation names.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class com.github.billsix.hanoi.engine.rust.ffi.** { *; }
-keepattributes RuntimeVisibleAnnotations,InnerClasses,EnclosingMethod,Signature

# JNA's desktop-only helpers name AWT classes, which Android does not have.
-dontwarn java.awt.**
