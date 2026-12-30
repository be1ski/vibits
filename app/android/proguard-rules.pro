# Keep Kotlin metadata for reflection
-keep class kotlin.Metadata { *; }

# Log lines name the exception that was caught, and the name must stay readable in a release
-keepnames class * extends java.lang.Throwable
