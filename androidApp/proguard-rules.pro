# Guava, used by the Places SDK, refers to annotations that are only needed at compile time.
-dontwarn com.google.j2objc.annotations.**

# The Credential Manager finds its Google Play services provider by reflection.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** {
  *;
}
