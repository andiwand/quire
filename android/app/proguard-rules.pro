# OpenCV and Tesseract call back into Java from their native code (JNI), and their Java classes
# hold native pointers in fields that the native code reads by name.
-keep class org.opencv.** { *; }
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
