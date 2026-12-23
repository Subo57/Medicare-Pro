# Keep source file names and line numbers for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# Keep app data models, Room entities, and Firestore POJOs (used via reflection by toObject/Room)
-keep class com.example.data.local.** { *; }
-keep class com.example.data.model.** { *; }
-keep class com.example.domain.** { *; }
-keep class com.example.data.repository.FsOrganization { *; }
-keep class com.example.data.repository.FsBranch { *; }
-keep class com.example.data.repository.CloudSyncRepository$** { *; }
-keep class com.example.data.repository.SubscriptionRepository$** { *; }

# Keep Room generated classes and DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Keep WorkManager Workers & CoroutineWorker subclasses
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep Credential Manager & Google Sign-In (non-Firebase)
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**
-dontwarn com.google.android.libraries.identity.googleid.**

# Keep ML Kit Barcode Scanning & CameraX
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**

# Keep ZXing QR generator
-keep class com.google.zxing.** { *; }

# Keep Kotlinx Serialization & Retrofit DTO models for license verification
# while allowing verification/token/crypto logic classes to be obfuscated by R8.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-if @kotlinx.serialization.Serializable class com.example.license.data.**
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-keep,includedescriptorclasses class com.example.license.data.LicenseVerifyRequest$$serializer { *; }
-keep,includedescriptorclasses class com.example.license.data.LicenseVerifyResponse$$serializer { *; }
-keep,includedescriptorclasses class com.example.license.data.LicenseTokenPayload$$serializer { *; }
-keep class com.example.license.data.LicenseVerifyRequest { *; }
-keep class com.example.license.data.LicenseVerifyResponse { *; }
-keep class com.example.license.data.LicenseTokenPayload { *; }
-keep class com.example.license.data.LicenseVerifyRequest$Companion { *; }
-keep class com.example.license.data.LicenseVerifyResponse$Companion { *; }
-keep class com.example.license.data.LicenseTokenPayload$Companion { *; }
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**

# Keep Security Crypto / Tink Keystore helpers
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**

# Suppress benign warnings from optional transitive references
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.checkerframework.**
-dontwarn kotlin.reflect.**
-dontwarn sun.misc.Unsafe
