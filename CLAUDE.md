# it:da 작업 규칙

작업 전에 `docs/SPEC.md`를 읽는다. 시안과 문서가 다르면 문서가 기준이다.

- 요청받은 부분만 바꾼다. 확정된 디자인, 기능, 아이콘, 모션을 임의로 바꾸거나 빼지 않는다.
- 구현한 것과 구현하지 않은 것을 구분해서 보고한다.
- 통합 시안은 승인됐다. Android 앱은 SPEC 12절 순서로 만들고, 앱에서 바꾼 것은 SPEC에 적는다.
- `design/v5.2-original/`은 수정하지 않는다. V15 아이콘을 라이브러리 아이콘으로 대체하지 않는다.
- 공개 저장소다. 실제 근무표, 업무 문서, 교재 PDF, 개인 메모, 키와 토큰을 올리지 않는다. 예시 자료만 쓴다.
- 서명 키는 GitHub Secrets에만 둔다. 로그인 파일을 Actions 캐시나 산출물에 저장하지 않는다.
- 설명은 한국어로 한다.

시안 빌드 (`design/prototype`에서):

```
python3 -I src/build.py ../v5.2-original/MAIN_TAB_FINAL.html src/page.html src/app.js index.html
```

앱 시험과 빌드 (JDK 21, Android SDK 35, 시험 이름이 한글이라 UTF-8 필요):

```
LC_ALL=C.UTF-8 ./gradlew :core:test :app:testDebugUnitTest   # 화면 사진: app/build/outputs/roborazzi
```
