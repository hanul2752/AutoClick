# 작업 규칙

- 버전(versionName, 태그, 릴리스 이름, 문서 예시)은 **주.부.수 세 숫자**(SemVer)로 쓴다. 예: `1.0.0`, 태그 `v1.0.0`.
  - 기능 추가: 가운데 숫자를 올리고 마지막은 0 (`1.0.0` → `1.1.0`)
  - 버그 수정: 마지막 숫자를 올림 (`1.0.0` → `1.0.1`)
  - 크게 바뀔 때: 첫 숫자를 올리고 나머지는 0 (`2.0.0`)
- 버전을 올릴 때 `versionCode`(정수)도 반드시 1 올린다.
- 버전을 올리면 `RELEASE_NOTES.md`를 그 버전의 변경 사항(한국어, • 목록)으로 바꾼다. 기본 브랜치에 push하면 자동으로 릴리스된다.
- UI는 디자인 시안 C(웜 소프트)를 따른다: 바탕 #F5F2EC, 카드 흰색, 글자 #24211D, 포인트 #C8461F, 둥근 카드와 알약 버튼.
- 바로콜(`autocall/`)도 같은 규칙: `autocall/build.gradle.kts`의 versionName·versionCode를 올리고 `autocall/RELEASE_NOTES.md`를 바꾼다. 태그는 `autocall-v1.0.0` 형식, 자동클릭과 버전 번호는 따로 간다.
- 요청하지 않은 곳이 바뀌지 않게 (선우 12-19): 바뀌면 안 되는 값은 `autocall/src/test/java/com/hanul/autocall/InvariantsTest.kt`에 고정돼 있다(CI `testReleaseUnitTest`). 의도해서 바꿀 때만 그 기준값을 같이 고치고 PR 설명에 '기준값 변경'과 이유를 적는다.
- 배포 PR 전에 `python3 -I autocall/tools/release_diff.py`로 직전 배포본과 비교한 요약을 뽑아 PR 설명에 붙이고, 요청 밖의 변경이 없는지 확인한다.
