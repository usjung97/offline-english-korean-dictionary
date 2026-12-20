# ML Kit / CameraX ship their own consumer rules.

# sherpa-onnx(기기 내 음성 합성): 네이티브 코드가 설정 클래스의 필드와 생성자를 이름으로 찾으므로
# 이름을 바꾸거나 지우면 안 된다. 라이브러리에 규칙이 들어 있지 않아 직접 지정한다.
-keep class com.k2fsa.sherpa.onnx.** { *; }
