# ProGuard rules for PhotoVault

# Keep all model classes
-keep class com.example.photovault.MediaItem { *; }

# Keep Kotlin metadata
-keep class kotlin.Metadata { *; }

# Keep JSON serialization
-keep class org.json.** { *; }

# Keep Coil
-keep class coil.** { *; }

# Keep ExoPlayer
-keep class androidx.media3.** { *; }

# Keep AndroidX Security Crypto
-keep class androidx.security.crypto.** { *; }

# Keep Biometric
-keep class androidx.biometric.** { *; }