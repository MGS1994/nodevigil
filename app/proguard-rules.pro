# Keep Kotlin/Compose and widget classes intact for release minification
-keep class io.github.mgs1994.nodevigil.widget.** { *; }
-keep class io.github.mgs1994.nodevigil.data.local.** { *; }
-keep class io.github.mgs1994.nodevigil.data.model.** { *; }
-keep class io.github.mgs1994.nodevigil.notifications.BackgroundHealthWorker { *; }
-keep class io.github.mgs1994.nodevigil.notifications.JobWatcherWorker { *; }
-keepattributes *Annotation*

# JSch loads cipher, KEX, MAC, and signature implementations via Class.forName
-keep class com.jcraft.jsch.** { *; }
-dontwarn com.jcraft.jsch.**

# QR scanner & Biometric
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }
-keep class androidx.biometric.** { *; }

# Tink / security-crypto compile-time annotations
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
