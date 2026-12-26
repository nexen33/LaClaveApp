# Keep serialization models & Room entities/DAOs for R8 release shrinking
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
-keep class com.jc.laclave.core.crypto.** { *; }
-keepclassmembers class com.jc.laclave.core.crypto.** { *; }
-keep class com.jc.laclave.core.totp.** { *; }
-keepclassmembers class com.jc.laclave.core.totp.** { *; }
-keep class zxingcpp.** { *; }
-keepclassmembers class zxingcpp.** { *; }
-keep class com.jc.laclave.data.db.** { *; }
-keepclassmembers class com.jc.laclave.data.db.** { *; }
-keep class com.jc.laclave.autofill.** { *; }
-keepclassmembers class com.jc.laclave.autofill.** { *; }
-keep class com.jc.laclave.core.passkey.** { *; }
-keepclassmembers class com.jc.laclave.core.passkey.** { *; }
-keep class com.jc.laclave.passkey.** { *; }
-keepclassmembers class com.jc.laclave.passkey.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keepclassmembers class * implements kotlinx.serialization.KSerializer {
    public static final ** INSTANCE;
}
