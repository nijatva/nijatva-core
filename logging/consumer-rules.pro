# Keep the class names that appear in crash reports; obfuscating them makes a
# stack trace unreadable without the mapping file, and this module is the one
# that produces the trace.
-keep class com.nijatva.logging.** { *; }
