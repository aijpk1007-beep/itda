# itda 개인정보처리방침

시행일: 2026년 12월 30일

itda(it:da, 잇다)는 자료를 사용자의 기기에 저장합니다. 개발자는 서버를 두지 않으며, 사용자의 자료를 모으거나 볼 수 없습니다. 광고와 이용 분석 도구를 넣지 않았습니다.

## 기기에 저장하는 것

일정, 할 일, 근무표, 메모, 노트와 필기, 가져온 문서와 사진, 녹음, 앱 설정을 앱의 저장 공간에 둡니다. 문서 변환, 글자 인식, 손글씨 인식은 기기 안에서 합니다.

- **풍경첩:** 가본 곳과 가고 싶은 곳은 명소 이름과 고른 날짜, 사용자가 적은 한 줄 메모, 사용자가 더하거나 바꾼 그림을 저장합니다. 사용자가 직접 넣은 `내 명소`는 고른 그림, 이름, 사용자가 적은 자리(위도와 경도)를 저장합니다. 이 자리는 근처에 왔는지 기기에서 견줄 때만 쓰고 날씨를 받을 때 보내지 않습니다. 동기화를 켜면 다른 자료처럼 기기에서 잠근 뒤 사용자 본인의 드라이브로 보내며, 백업 파일에도 들어갑니다. 명소를 지우면 함께 지워집니다(그림은 되돌릴 수 있게 하루 뒤에 지웁니다).

## 동기화와 구글 드라이브

동기화는 처음에 꺼져 있습니다. 사용자가 켜고 구글 계정에서 허락해야 작동합니다.

- **받는 권한:** `drive.appdata` 하나입니다. 드라이브 안에서 이 앱만 쓰는 폴더를 읽고 씁니다. 드라이브의 다른 파일은 볼 수 없습니다.
- **쓰는 목적:** 사용자의 기기끼리 자료를 맞추는 데에만 씁니다.
- **보내는 방식:** 내용과 파일 이름을 기기에서 암호로 잠근 뒤(AES-256-GCM) 사용자 본인의 드라이브로 바로 보냅니다. 동기화 비밀번호는 보내지 않습니다.
- **나누지 않습니다:** 구글에서 받은 자료를 개발자나 다른 곳에 보내지 않고, 팔지 않으며, 광고나 인공지능 학습에 쓰지 않습니다.

itda가 구글 API에서 받은 정보를 쓰고 옮기는 일은 '제한적 사용' 요건을 포함한 [Google API 서비스 사용자 데이터 정책](https://developers.google.com/terms/api-services-user-data-policy)을 따릅니다.

## 그 밖에 인터넷을 쓰는 때

- **한국어 손글씨 자료:** 사용자가 `받기`를 누르면 구글에서 인식 자료를 내려받습니다. 필기 내용은 보내지 않습니다.
- **글자 인식과 문서 스캔 부품:** 기기의 Google Play 서비스가 제공하며, 필요한 자료를 Play 서비스가 내려받을 수 있습니다. 인식은 기기 안에서 합니다.
- **앱 안의 인터넷:** 사용자가 켜면 웹 페이지를 볼 수 있습니다. 여는 주소와 찾는 말은 해당 사이트로 전달되며, 그 사이트의 방침을 따릅니다. 앱의 노트와 일정은 보내지 않습니다.
- **날씨:** 처음에 꺼져 있습니다. 사용자가 자기 기상청 API허브 인증키를 넣고 켜면, Home이 보일 때 기상청(apihub.kma.go.kr)에서 날씨를 바로 받습니다. 보내는 것은 인증키와 볼 동네가 든 5km 칸의 번호이고, 안개를 확인할 때는 가까운 관측소의 번호도 보냅니다. 열흘 예보를 받을 때는 그 지역의 예보구역 번호를 보냅니다. 동네 풍경 그림은 앱에 들어 있고, 해와 달의 자리는 기기에서 셈합니다. 특보는 전국 것을 받아 기기에서 고릅니다. 위도와 경도, 일정과 노트는 보내지 않습니다. 동네 이름은 앱에 든 목록에서 찾으므로 찾은 말은 나가지 않습니다. 인증키는 기기에서 잠가 두고 동기화와 백업에 넣지 않습니다. `설정 > Home > 날씨`에서 끄거나 인증키와 받은 날씨를 지울 수 있습니다.
- **지도 앱으로 열기:** 명소 화면에서 사용자가 누르면 그 명소의 자리와 이름을 사용자가 고른 지도 앱에 넘깁니다. 누르지 않으면 넘기지 않습니다. 그 뒤에 지도 앱이 하는 일은 그 앱의 방침을 따릅니다.
- **가까운 순서와 이 근처 명소:** 사용자가 누를 때 자리를 한 번 재서 명소까지의 거리를 기기 안에서 셉니다. 잰 자리는 저장하거나 보내지 않습니다.
- **지난 알림:** 끝난 일정과 근무, 할 일을 기기 안의 기록에서 골라 보입니다. 지운 표시는 이 기기에만 둡니다.
- **자리 찾기:** `내 명소`를 넣을 때 사용자가 `자리 찾기`에서 `이 이름으로 찾기`를 누르면, 그 칸에 적은 이름만 오픈스트리트맵의 찾기 서비스(nominatim.openstreetmap.org)에 보내 자리를 받습니다. 누를 때마다 한 번이며, 누르지 않으면 아무것도 보내지 않습니다. 내 위치, 사진, 다른 명소는 보내지 않습니다. 인터넷으로 이어지므로 그 서비스는 접속 주소(IP)를 알 수 있고, [그 재단의 방침](https://osmfoundation.org/wiki/Privacy_Policy)을 따릅니다. 고른 자리는 다른 자료처럼 기기에 저장합니다.
- **풍경 넣기:** 사용자가 고른 풍경 묶음 파일만 읽어 앱 폴더로 옮깁니다. 그림을 인터넷에서 받지 않습니다.
- **사진에서 찾기:** 풍경첩에서 사용자가 `사진에서 찾기`를 누르고 허락한 뒤에만 사진에 적힌 위치와 찍은 때를 읽습니다. 그 뒤로는 풍경첩을 열 때 새 사진만 더 보고, 앱의 명소 자리가 바뀌었으면 모든 사진을 다시 봅니다. 위치는 기기 안에서 명소와 견준 다음 버리고, 저장하거나 보내지 않습니다. 다만 사용자가 `이 근처는 명소가 아니에요`를 누르면 그 자리(약 10m로 어림한 위도와 경도)를 이 기기에만 적어 두고, 그 둘레 100m의 사진을 명소에서 뺍니다. 그곳이 무엇인지는 적지 않고, `사진에서 찾기`의 첫 화면에서 모두 지울 수 있습니다. 위치가 없는 카메라 사진은 앞뒤에 찍은 사진이 있던 명소로 정합니다. 명소의 자리는 앱에 든 지도 자료(© OpenStreetMap 기여자)이고 인터넷에 묻지 않습니다. 사진을 옮기거나 베끼지 않습니다. 이 기기에만 남기는 것은 어느 사진이 어느 명소인지와 찍은 때, 이미 본 사진의 번호, 아니라고 한 날, 명소의 자리를 고친 뒤 틀린 것으로 드러난 날, 여행의 표지로 고른 사진, 여행인지 가릴 때 쓰는 자주 찍는 곳의 30km 칸, 명소가 아니라고 한 자리입니다. 이것은 동기화와 백업에 넣지 않습니다. 사용자가 맞다고 한 명소의 다녀온 날, 그날의 사진 수, 첫 사진과 마지막 사진의 시각, 여행의 이름과 날짜는 다른 자료처럼 저장하고, 동기화를 켜면 기기에서 잠근 뒤 사용자 본인의 드라이브로 보내며, 백업 파일에도 들어갑니다. `처음부터 다시 찾기`로 언제든 비울 수 있습니다.
- **여행판:** 여행의 시·도, 날짜, 이름과 판에 놓은 명소를 저장합니다. 사진은 사용자가 `판에 채우기`를 누를 때만 놓고 원본은 그대로 둡니다. 카메라 사진의 자리를 맞추려고 카메라 이름, 시계의 차이, 사진 번호를 이 기기에만 적습니다. 지도는 앱에 든 해안선으로 그리며 인터넷을 쓰지 않습니다.
- **가족에게 한 장으로 보내기:** 사용자가 누르면 지도와 사진을 그림 한 장으로 만들고 안드로이드의 보내기 창을 엽니다. 받을 앱은 사용자가 고릅니다. 그림에는 명소 이름과 날짜, 시각이 보이고, 위도와 경도는 들어 있지 않습니다. 만든 파일(trip.jpg)은 앱의 임시 폴더에 있다가, 하루가 지난 뒤 다시 보낼 때 지웁니다.
- **사진 공유로 받기와 갤러리에서 보기:** 갤러리 같은 앱에서 사용자가 이 앱으로 공유한 사진만 받습니다. 고른 자리에 베껴 넣고 원본은 그대로 둡니다. `갤러리에서 보기`는 기기에 있는 갤러리 앱으로 그 사진을 엽니다. 두 가지 모두 인터넷을 쓰지 않습니다.
- **처음부터 다시 쓰기:** 설정에서 이 기기의 앱 자료, 설정, 권한을 모두 지울 수 있습니다. 갤러리의 사진, 사용자가 저장한 백업 파일, 동기화한 드라이브와 다른 기기의 자료는 지우지 않습니다. 드라이브의 자료는 동기화 설정에서 따로 지웁니다.
- **공유와 내보내기:** 사용자가 직접 고른 자료만 사용자가 고른 앱이나 위치로 보냅니다.

## 기기 권한

| 권한 | 쓰는 곳 |
|---|---|
| 사진 | 사진을 골라 노트와 일정, 명소에 넣기. `사진에서 찾기`를 눌렀을 때 다녀온 명소 찾기 |
| 사진 속 위치 | `사진에서 찾기`에서 사진에 적힌 위치를 명소와 견주기. 보내지 않으며, 명소가 아니라고 한 자리만 이 기기에 적습니다 |
| 캘린더 읽기 | 기기에 있는 일정 가져오기 |
| 위치 | 날씨에서 `지금 있는 곳`을 골랐을 때 가까운 동네 찾기. Home이 보이는 동안에만 5분마다 다시 보고, 정확한 자리는 가까운 명소의 그림을 고르고 명소에 왔는지 물을 때만 쓰고 남기거나 보내지 않습니다. 동네는 1km까지만 기기에 남깁니다. `내 명소`를 넣으며 `지금 있는 곳`을 누르면 그 자리를 명소의 자리로 기기에 저장합니다. 풍경첩에서 `가까운 순서`나 `이 근처 명소`를 누르면 한 번 재고 남기지 않습니다. 대략의 위치만 허용해도 됩니다 |
| 마이크 | 노트에서 녹음하기 |
| 알림, 알람 | 일정과 할 일 알리기 |

사진, 캘린더, 위치, 마이크, 알림 권한은 기기 설정에서 끌 수 있습니다.

## 지우기

- **드라이브의 자료:** `설정 > 전체 > 동기화`의 `드라이브의 자료 지우기`로 모두 지울 수 있습니다. 동기화를 끄기만 하면 올려 둔 자료는 남습니다.
- **구글 권한:** [구글 계정의 연결된 앱](https://myaccount.google.com/connections)에서 끊을 수 있습니다.
- **기기의 자료:** 앱에서 지우거나, 앱을 삭제하면 함께 지워집니다. 사용자가 따로 저장한 백업과 내보낸 파일은 남습니다.

## 문의와 바뀐 내용

문의는 [저장소의 Issues](https://github.com/aijpk1007-beep/itda/issues)에 남겨 주세요. 누구나 볼 수 있으니 개인정보는 적지 마세요. 방침이 바뀌면 이 페이지에 적습니다.

## In English

itda stores data on the user's device. The developer runs no server and cannot see user data. There are no ads or analytics. If the user turns on sync, data is encrypted on the device and stored in the app's private folder in the user's own Google Drive (`drive.appdata` scope only); it is used solely to sync the user's own devices, is never sold or shared, and is not used for advertising or AI training. Users can delete it in the app's sync settings. Weather is off by default; if the user turns it on with their own Korea Meteorological Administration API key, the app requests forecasts for a 5 km grid cell directly from that agency. The position of a sight the user adds is stored on the device and never sent with weather requests. If the user taps the search button while adding a sight, only the typed name is sent to OpenStreetMap's Nominatim service to find its position. itda's use and transfer of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements.

Photo locations are read only after the user starts "find in photos" in the scenery album and grants permission. They are compared with sights on the device, then discarded; they are never stored or sent. Only the visits the user confirms (sight, date, photo count, first and last time) and trips are saved, and synced encrypted if sync is on. The list linking photos to sights stays on that device.
