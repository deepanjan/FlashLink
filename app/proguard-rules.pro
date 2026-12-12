# Project-specific ProGuard/R8 rules.

# The serialisable models are looked up by reflection: kotlinx.serialization finds
# the generated "Companion" and "$$serializer" objects by name, and enum values are
# written to the message store under their constant names. Keeping this package
# exactly as written makes the release build behave like the debug build and keeps
# already stored messages readable after an upgrade.
-keep class com.flashlink.app.data.** { *; }

# Keep the annotations and inner-class information that kotlinx.serialization reads.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# The widget, services and activities are referenced from the manifest and are kept
# automatically, but the widget provider is also resolved by name by the launcher.
-keep class com.flashlink.app.widget.** { *; }
