# 짧은 단어 원어민 녹음 받기 (할 일 20)

짧은 단어(3글자 이하)는 Kokoro 합성이 끊기듯 어색해서 원어민 녹음으로 바꾼다. 샘플 비교: `docs/pron-samples/README.md`.

## 받을 목록
`data/recordings-short.tsv` (623단어, 자주 쓰는 순): `word \t url \t 예비 url \t 억양 \t Commons 제목`
- 미국식(US)·캐나다(CA)·표시 없음만 넣었다(영국·호주식은 뺌).
- 약하게 읽은 녹음(…unstressed)보다 보통으로 읽은 녹음을 먼저 골랐다(the → en-us-the-stressed.ogg).

## 받는 방법 (다른 세션에서 천천히)
```bash
python3 tools/fetch_pronunciations.py --list data/recordings-short.tsv data/recordings-short
```
- Wikimedia가 요청을 제한한다(HTTP 429). 도구가 알아서 기다렸다가 다시 받는다. 몇 시간 이상 걸릴 수 있다.
- 다시 실행하면 이미 받은 파일은 건너뛴다. 중간에 끊겨도 같은 명령을 다시 실행하면 된다.
- 결과: `data/recordings-short/opus/<번호>.opus`, `index.tsv`(word, file, accent, title), `attribution.tsv`(녹음자, 라이선스).
- 진행 중에도 100개쯤마다 `data/recordings-short/`를 커밋·푸시해 두면 작업 환경이 사라져도 이어서 받을 수 있다.

## 다 받은 뒤 적용 (사전 데이터 새 버전)
1. 녹음을 음성 인식으로 점검하고(잡음·다른 단어로 들리는 것 제외), 음량을 맞춘다.
2. `tools/pack_audio.py --wikt data/recordings-short --kokoro dict-sources/audio-kokoro`로 발음 묶음을 다시 만든다(녹음이 있으면 녹음 우선, 녹음자 이름은 출처 화면에 표시).
3. 할 일 19(미국식 발음 두 개 표시, `tools/fix_us_ipa.py`, 이미 사전 DB에 적용)와 함께 사전 데이터 새 버전으로 낸다(`docs/data-pack.md`).
