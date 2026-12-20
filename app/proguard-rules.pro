# ML Kit / CameraX ship their own consumer rules.

# ONNX Runtime(기기 내 음성 합성): 네이티브 코드가 Java 클래스를 이름으로 찾으므로 지우거나 바꾸면 안 된다.
-keep class ai.onnxruntime.** { *; }
