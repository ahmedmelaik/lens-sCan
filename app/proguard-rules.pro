# The text reader's C++ side looks these up by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
# The PDF library can show JPEG 2000 pictures with another library, which the app does not have.
-dontwarn com.gemalto.jp2.**
