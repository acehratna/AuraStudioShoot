# R8 Full Mode - Aura Studio Shoot
-repackageclasses 'a'
-allowaccessmodification

# Pertahankan nama model Camera2/data class jika diperlukan untuk refleksi di masa depan
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Amankan kelas Compose & Coroutines dari penghapusan agresif
-dontwarn androidx.compose.**
-dontwarn kotlinx.coroutines.**

# Lindungi baris log error di build release
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
