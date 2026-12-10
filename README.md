# 우리 공유 메모장 (shared-memo-android)

두 사람이 같은 메모장을 함께 쓰는 안드로이드 앱입니다. 문단마다 **쓴 사람의 글자색**이 달라서
누가 쓰고 고쳤는지 한눈에 보입니다.

- 패키지: `com.know.sharedmemo`
- 구성: `MainActivity.kt` = 전체 화면 WebView, 화면은 `app/src/main/assets/index.html`
- 저장: 기기 `localStorage` + (선택) Firebase Realtime Database REST로 3초 폴링 공유

## 기능

| 기능 | 설명 |
| --- | --- |
| 내 이름·내 색 | 설정에서 이름과 색(기본 8색 + 커스텀 색상 선택기)을 정합니다. |
| 문단별 색 구분 | 내가 쓰거나 고친 문단은 내 색, 친구가 고친 문단은 친구 색으로 바뀌고 이름 뱃지가 붙습니다. |
| 메모 | 새 메모, 문단 추가·수정·삭제, 메모 삭제(인라인 확인), 고정(핀), 제목·본문 검색 |
| 공유 | 공유 방 코드 + Firebase Realtime Database URL을 넣으면 서로 다른 폰이 같은 메모장을 3초 간격으로 주고받습니다. |
| 오프라인 | 주소가 비어 있으면 이 기기에만 저장하고 바로 동작합니다. |
| 다크 모드 | 시스템 / 라이트 / 다크 선택 |

처음 실행하면 검정(근)과 갈색(친구)이 섞인 샘플 메모 한 개가 뜹니다.

## 바로 공유되도록 미리 들어 있는 기본값

앱에는 아래 값이 기본으로 들어 있어서, **설치하면 따로 입력하지 않아도 바로 공유**가 시작됩니다.
친구 폰에도 같은 APK를 깔기만 하면 같은 메모장이 보입니다.

| 항목 | 기본값 |
| --- | --- |
| Firebase Realtime Database URL | `https://know-shared-memo-default-rtdb.firebaseio.com` |
| 공유 방 코드 | `family-memo` |

바꾸고 싶을 때는 ⚙️ 설정에서

- **새 방 코드 만들기** : `memo-xxxxxx` 형태의 새 방 코드를 만들어 줍니다 (두 폰에 같은 코드를 넣고 `저장하고 연결`)
- **기본 방** : 위 기본값으로 되돌립니다
- 주소를 지우고 저장하면 이 폰에만 저장하는 로컬 모드로 돌아갑니다

> 기본 데이터베이스는 테스트 모드(2027-01-09까지 전체 읽기/쓰기 허용)입니다.
> DB 주소를 아는 사람은 `rooms` 아래 내용을 읽을 수 있으니, 개인적인 메모를 오래 두려면
> 규칙을 아래처럼 `rooms` 아래로만 좁히고 방 코드를 남이 맞히기 어려운 값으로 바꿔 주세요.

## 다른 Firebase를 쓰고 싶다면

1. <https://console.firebase.google.com> 에서 프로젝트를 만들고 **Realtime Database**를 만듭니다.
2. 데이터베이스 URL을 복사합니다. 예: `https://my-memo-default-rtdb.firebaseio.com`
3. Realtime Database → 규칙에서 `rooms` 아래만 열어 줍니다. 두 사람만 쓰는 방이라면:

   ```json
   {
     "rules": {
       "rooms": {
         "$room": {
           ".read": true,
           ".write": true
         }
       }
     }
   }
   ```

4. 앱 ⚙️ 설정에 **공유 방 코드**와 **URL**을 넣고 `저장하고 연결`을 누릅니다.
5. 친구 폰에도 같은 APK를 설치하고 **같은 방 코드와 URL**을 넣으면 끝입니다.

> 규칙을 `true`로 열면 URL을 아는 사람은 누구나 읽고 쓸 수 있습니다. 두 사람만 쓰는 방 이름을
> 남이 맞히기 어렵게 정하거나, 필요하면 Firebase 인증 규칙으로 좁혀 주세요.

## 빌드

APK는 GitHub Actions가 만듭니다 (`.github/workflows/build-apk.yml`).

- 저장소 → **Actions** → `Build APK` → 최신 실행 → **Artifacts** → `shared-memo-debug-apk`
- 성공한 실행: <https://github.com/know-009/shared-memo-android/actions>
- 로컬에서 빌드하려면 JDK 17 + Android SDK 34 + Gradle 8.9: `gradle assembleDebug`
  (결과: `app/build/outputs/apk/debug/app-debug.apk`)

설치는 APK를 폰으로 옮겨 실행하고, "출처를 알 수 없는 앱 설치"를 허용하면 됩니다.
디버그 빌드라 서명은 디버그 키로 되어 있습니다.

## 동기화 방식

- 방 하나에 `rooms/{방코드}.json` 문서를 두고, 메모·문단마다 `updatedAt` 타임스탬프를 붙입니다.
- 3초마다 GET으로 받아 **문단 단위로 더 새로운 쪽을 채택**하고, 내 쪽에만 있는 내용이 있으면 PUT으로 올립니다.
- 삭제는 즉시 지우지 않고 `deleted: true` 표시(묘비)로 남겨 상대 폰까지 전달한 뒤 30일 뒤 정리합니다.
- 그래서 두 폰이 잠깐씩 오프라인이어도 다음 연결에서 서로의 편집이 합쳐집니다.

## 보안

- 모든 사용자 입력은 `textContent`/`createTextNode`로만 그립니다. (`innerHTML` 사용 없음)
- WebView는 `file:///android_asset/index.html`만 로드하고, 바깥 링크는 외부 브라우저로 넘깁니다.
- 페이지의 `fetch`가 WebView 정책에 막히는 기기에서는 네이티브 `HttpURLConnection` 브리지로 같은 요청을 보냅니다.
- Firebase REST는 CORS(`Access-Control-Allow-Origin: *`, PUT 프리플라이트 허용)를 지원하므로 두 경로 모두 같은 요청을 보냅니다.
