# Google 캘린더 연결

Google Cloud에서 Calendar API를 활성화하고 OAuth 동의 화면과 웹 애플리케이션 OAuth 클라이언트를 설정한다. 프런트의 `https://도메인/calendar`를 승인된 리디렉션 URI로 등록한다. 테스트 모드에서는 연결할 Google 계정을 테스트 사용자로 추가한다. 운영 공개 시 Google의 민감 범위 심사가 필요할 수 있다.

auth-service 환경 변수:

- `GOOGLE_CALENDAR_CLIENT_ID`: OAuth 클라이언트 ID
- `GOOGLE_CALENDAR_CLIENT_SECRET`: OAuth 클라이언트 보안 비밀번호
- `GOOGLE_CALENDAR_REDIRECT_URI`: Google에 등록한 프런트 `/calendar`의 정확한 URL
- `GOOGLE_CALENDAR_ENCRYPTION_KEY`: Base64로 인코딩한 무작위 32바이트 키. 배포 간 동일하게 유지하고 안전한 비밀 저장소에 보관한다. 키가 바뀌면 기존 연결을 복호화할 수 없다.
- `GOOGLE_CALENDAR_WEBHOOK_URL`: Google이 접근할 수 있는 유효한 공개 HTTPS 웹훅 주소. 개발 환경은 `https://backend-auth-service-dev.onrender.com/api/auth/v1/google-calendar/webhook`을 사용한다. `google.calendar.webhook-url` 설정으로도 지정할 수 있다.

이 값은 프로세스 환경 변수나 실행 작업 디렉터리의 `.env.local`(local 프로필 기준)에 설정하고 auth-service를 재시작한다. 프로젝트 루트에서 실행할 때 해당 폴더에 `.env.local`이 없으면 `auth-service/.env.local`을 사용한다. `.env` 파일과 비밀 값은 Git에 추가하지 않는다.

DB에 기존 `google_calendar_postgresql.sql`과 `google_calendar_sync_postgresql.sql`을 순서대로 적용한다. 동기화 테이블은 JPA 엔티티가 아니므로 `ddl-auto=update`만으로 생성되지 않는다. 대상 DB와 백업을 먼저 확인한다.

회원이 화면에서 서비스 로그인 계정과 별도로 Google 계정을 선택하고 캘린더 읽기·쓰기 권한을 허용해야 한다. 기존 읽기 전용 연결도 다시 연결해야 한다. Google 기본 캘린더 원본과 반복 일정 예외를 회원별 DB에 저장하며, 화면의 월별 목록은 서비스 DB에서 조회한다. 반복 일정은 저장된 반복 규칙과 예외를 기준으로 월별 발생 일정을 구성한다. 기본 캘린더의 개별 일정은 서비스에서 생성·수정·삭제할 수 있으며 각 변경은 Google 성공 후 DB에도 즉시 반영한다. 연결 해제는 앱의 토큰과 DB 복사본을 삭제하지만 Google 일정은 삭제하지 않는다.

## 동기화 동작

- Google 변경 알림은 서명 대신 무작위 채널 토큰, 채널 ID, 리소스 ID로 검증한다. 알림 수신 후 스케줄러가 변경분을 가져온다. 유효한 공개 HTTPS 인증서가 필요하다.
- 최초에는 기본 캘린더 전체 원본을 저장하고, 이후 sync token으로 변경분과 삭제를 반영한다. 토큰 만료(410) 시 전체 조회가 성공한 후 기존 복사본을 교체한다. 반복 마스터와 취소된 반복 예외도 보존한다.
- 웹훅 채널은 만료 전에 갱신한다. 알림 누락을 복구하기 위해 최소 5분마다 재동기화하며, 오류 시 5분 후 재시도한다. 화면은 열린 상태에서 30초마다 서비스 DB에서 변경된 목록을 다시 조회한다.
- 서비스 수정·삭제는 Google에 조건부 요청(`If-Match`)을 먼저 보내 성공한 경우 DB에도 반영한다. Google 변경 시각이 서비스 요청보다 최신이면 Google 변경을 유지하고 충돌을 표시한다. 시각 비교는 서버와 Google의 시계 정확도에 의존하며, 무응답 등으로 Google 처리 결과가 불확실할 때는 다음 동기화로 복구한다. 반복 일정은 선택한 발생 일정만 변경한다.
- 장애 또는 설정 오류는 auth-service의 `Google Calendar sync` / `watch registration` 경고를 확인한다. 웹훅 주소가 설정되지 않거나 접근 불가능하면 빠른 알림은 동작하지 않지만 주기적 동기화는 계속된다.

## 신규 사용자의 Google 계정 연결

서비스 회원가입 이메일이 Google 계정일 필요는 없다. 각 회원은 `/calendar`에서 **Google 캘린더 연결하기**를 누르고, 연결할 Google 계정을 선택한 뒤 캘린더 읽기·쓰기 권한에 직접 동의한다. 연결 정보는 서비스 회원별로 저장되며, 다른 회원의 캘린더를 공유하거나 대신 연결하지 않는다.

새로운 Google 계정을 운영자가 미리 추가해야 하는지는 Google OAuth 앱의 공개 상태에 따라 다르다.

- **외부 앱 / 테스트 중**: Google Cloud Console의 **Google Auth Platform → 대상 → 테스트 사용자**에 연결할 Google 계정을 등록해야 한다. 테스트 사용자는 최대 100명이다. 서비스 로그인 이메일이 아니라 실제 연결할 Google 계정을 등록한다.
- **외부 앱 / 운영 중**: 새로운 사용자를 개별 등록할 필요 없이 각자가 Google 계정으로 로그인하고 동의할 수 있다. 공개 앱의 캘린더 데이터 접근에는 Google OAuth 검증이 필요할 수 있으며, 미검증 앱에는 경고와 사용자 수 제한이 적용된다.
- **내부 앱**: 해당 Google Workspace 조직의 사용자만 이용할 수 있다. Workspace 관리자의 앱 접근 정책에 따라 연결이 차단될 수도 있다.

테스트 상태에서 발급된 갱신 토큰은 만료가 짧을 수 있어 재연결이 필요하다. Google Auth Platform의 **대상**에서 앱의 사용자 유형과 게시 상태를 확인한다.

참고: [Google OAuth 앱 상태 안내](https://developers.google.com/identity/protocols/oauth2/production-readiness/overview), [Google Calendar 권한 범위](https://developers.google.com/workspace/calendar/api/auth).

### 연결 오류 확인

Google 동의 후 연결이 실패하면 auth-service 로그의 `Google Calendar` 경고에서 `authorization-code`, `profile`, `calendar-list`, `events` 중 실패한 단계와 HTTP 상태를 확인한다. OAuth 오류는 알려진 오류 코드만 기록하며, 인증 코드·토큰·계정 이메일·Google 응답 본문은 기록하지 않는다.

- `invalid_client` 또는 `unauthorized_client`: OAuth 클라이언트 ID와 보안 비밀번호가 같은 웹 애플리케이션 클라이언트에서 발급된 값인지 확인한다.
- `invalid_grant`: 인증 코드가 만료되었거나 이미 사용된 경우이므로 앱에서 연결을 다시 시작한다.
- `calendar scope` 또는 `refresh token` 누락: Google 동의 화면에서 캘린더 읽기·쓰기 권한을 허용하고 연결을 다시 시도한다.
- `profile` 조회 실패: Google 계정 이메일 접근 권한과 Google OAuth 설정을 확인한다.
- `calendar-list` 또는 `events` 조회 실패: OAuth 클라이언트가 속한 Google Cloud 프로젝트의 Calendar API 활성화 및 계정 권한을 확인한다. 로그의 `reason`이 `SERVICE_DISABLED` 또는 `accessNotConfigured`면 [Calendar API 사용 설정](https://console.cloud.google.com/apis/library/calendar-json.googleapis.com)을 확인한다. 권한 부족은 계정을 다시 연결하고, 요청 한도 초과는 잠시 후 재시도한다. 그 외 403은 Google Cloud 조직 정책 등도 확인해야 하므로 API 비활성화로 단정하지 않는다.

## Google Calendar API 사용 한도와 비용

2026년 12월 기준, 이 서비스가 사용하는 Google Calendar **REST API**는 기본 Standard 요금제에서 무료다. Standard에서는 한도 초과 시 자동 과금되지 않고 요청이 제한된다.

| 구분 | 기본 한도 |
|---|---:|
| 프로젝트당 분당 요청 | 10,000건 |
| 사용자당·프로젝트당 분당 요청 | 600건 |

월별 화면 조회 한 번은 Google API 요청 한 건과 같지 않다. 현재 구현은 캘린더 목록을 조회한 다음 각 캘린더의 일정을 조회하며, 결과가 여러 페이지이면 추가 요청을 한다.

Google은 2027년 4월 1일부터 별도로 선택한 Scaled 요금제의 REST API 과금을 적용할 예정이다. Calendar API는 연결된 결제 계정에서 공유하는 일일 무료 사용량 100만 건의 성공 요청을 넘긴 사용량에 과금된다. Standard 요금제는 계속 무료이며, 프로젝트별 실제 한도와 사용량은 Google Cloud Console의 **API 및 서비스 → Google Calendar API → 할당량 및 시스템 제한**에서 확인한다. 서버, DB 등 다른 서비스의 비용은 별도다.

참고: [Google Calendar API 할당량](https://developers.google.com/workspace/calendar/api/guides/quotas), [Google Workspace 사용 요금제](https://developers.google.com/workspace/guides/quota-usage-tiers).

## API 요청·응답 예시

회원 API 요청에 Access Token을 `Authorization: Bearer <회원_ACCESS_TOKEN>` 헤더로 전달한다. Google 웹훅은 회원 JWT 대신 채널 토큰을 검증한다. 아래 값은 예시이며, `code`와 `state`는 실제 Google 동의 과정에서 받은 값을 사용한다. Swagger UI에서도 각 API의 예시를 확인할 수 있다.

### 1. 연결 상태 조회

```http
GET /api/auth/v1/google-calendar/status
Authorization: Bearer <회원_ACCESS_TOKEN>
```

응답: HTTP 200

```json
{
  "statusCode": "2000",
  "data": {
    "connected": false,
    "email": null
  },
  "message": "요청을 처리했습니다."
}
```

연결된 경우 `data`는 `{"connected": true, "email": "user@example.com"}`이다. 이 상태는 저장된 연결 정보의 존재 여부이며, Google 권한이 여전히 유효한지는 일정 조회 시 확인된다.

### 2. Google 동의 URL 생성

```http
POST /api/auth/v1/google-calendar/authorize
Authorization: Bearer <회원_ACCESS_TOKEN>
```

응답: HTTP 200

```json
{
  "statusCode": "2000",
  "data": {
    "url": "https://accounts.google.com/o/oauth2/v2/auth?client_id=example-client-id&redirect_uri=https%3A%2F%2Fexample.com%2Fcalendar&response_type=code&access_type=offline&prompt=select_account%20consent&state=example-state&scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fcalendar%20https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fuserinfo.email"
  },
  "message": "요청을 처리했습니다."
}
```

실제 응답의 `data.url`로 브라우저를 이동한다. 사용자가 동의하면 Google이 등록된 프런트 리디렉션 URI에 `code`와 `state`를 쿼리 파라미터로 전달한다. `state`는 발급받은 회원에게만 유효하며 10분 이내에 한 번만 사용할 수 있다.

### 3. Google 연결 완료

```http
POST /api/auth/v1/google-calendar/connect
Authorization: Bearer <회원_ACCESS_TOKEN>
Content-Type: application/json

{
  "code": "google-authorization-code",
  "state": "example-state"
}
```

응답: HTTP 200

```json
{
  "statusCode": "2000",
  "data": {
    "connected": true,
    "email": "user@example.com"
  },
  "message": "요청을 처리했습니다."
}
```

### 4. 월별 일정 조회

`year`는 1900~2100, `month`는 1~12이며, `timezone`은 `Asia/Seoul` 같은 IANA 시간대이다. 요청한 시간대 기준 해당 월에 걸쳐 있는 일정을 반환한다.
서비스 DB에 동기화된 Google 기본 캘린더 원본을 반환한다. 반복 마스터는 반복 규칙으로 월별 발생 일정을 계산하고, Google의 수정·취소된 발생 일정은 저장된 예외를 우선한다.

```http
GET /api/auth/v1/google-calendar/events?year=2026&month=3&timezone=Asia%2FSeoul
Authorization: Bearer <회원_ACCESS_TOKEN>
```

응답: HTTP 200

```json
{
  "statusCode": "2000",
  "data": {
    "events": [
      {
        "id": "event-1",
        "calendar": "내 캘린더",
        "title": "회의",
        "start": "2026-03-10T10:00:00+09:00",
        "end": "2026-03-10T11:00:00+09:00",
        "allDay": false,
        "editable": true
      },
      {
        "id": "event-2",
        "calendar": "내 캘린더",
        "title": "휴가",
        "start": "2026-03-12",
        "end": "2026-03-14",
        "allDay": true,
        "editable": true
      }
    ]
  },
  "message": "요청을 처리했습니다."
}
```

종일 일정의 `end`는 제외되는 날짜이므로 위 휴가는 3월 12~13일이다. 일정이 없으면 `events`는 빈 배열이다.

연결 정보가 없거나 Google 권한이 만료된 경우: HTTP 409

```json
{
  "statusCode": "4090",
  "data": null,
  "message": "Google 캘린더를 다시 연결해 주세요."
}
```

### 5. 연결 해제

```http
DELETE /api/auth/v1/google-calendar/connection
Authorization: Bearer <회원_ACCESS_TOKEN>
```

응답: HTTP 200

```json
{
  "statusCode": "2000",
  "data": null,
  "message": "요청을 처리했습니다."
}
```

공통적으로 유효하지 않은 연월·시간대 또는 만료된 `state`는 HTTP 400, 회원 인증 실패는 HTTP 401, Google 연동 오류는 HTTP 502로 처리한다.

### 6. 기본 캘린더 일정 생성·수정·삭제

생성:

```http
POST /api/auth/v1/google-calendar/events
Authorization: Bearer <회원_ACCESS_TOKEN>
Content-Type: application/json

{"title":"새 일정","start":"2026-03-10T10:00:00+09:00","end":"2026-03-10T11:00:00+09:00","allDay":false}
```

수정:

```http
PATCH /api/auth/v1/google-calendar/events/<eventId>
Authorization: Bearer <회원_ACCESS_TOKEN>
Content-Type: application/json

{"title":"회의","start":"2026-03-10T10:00:00+09:00","end":"2026-03-10T11:00:00+09:00","allDay":false}
```

종일 일정은 `allDay`를 `true`로 지정하고 시작·종료를 `YYYY-MM-DD`로 전달하며 종료일은 제외한다. 삭제는 같은 경로로 `DELETE` 요청을 보낸다. Google이 더 최근에 변경했거나 연결이 만료된 경우 HTTP 409, 없는 일정은 HTTP 404다.
