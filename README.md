# backend

## 회원 로그아웃

- `POST /api/auth/v1/users/logout`에 회원 AccessToken과 같은 로그인에서 발급한
  RefreshToken을 보내면 두 토큰의 해시가 `revoked_member_token`에 저장됩니다.
  원문 토큰은 저장하지 않으며, 다른 로그인 세션은 유지됩니다. 만료된 폐기 기록은
  이후 로그아웃 시 정리됩니다.
- 배포 전 `auth-service/docs/member_logout_postgresql.sql`을 적용하고 auth-service와
  chat-service를 함께 배포해야 합니다. 채팅 서비스는 회원 인증 시 auth-service에
  토큰 상태를 확인하므로 auth-service에 연결하지 못하면 인증 요청이 실패합니다.
- 이미 연결된 WebSocket 구독은 서버가 즉시 끊지 않지만, 로그아웃 이후 재연결과
  메시지 전송은 폐기된 토큰으로 인증할 수 없습니다.

## 채팅 웹 푸시

- `chat-service` 실행 환경에 `CHAT_PUSH_PUBLIC_KEY`, `CHAT_PUSH_PRIVATE_KEY`,
  `CHAT_PUSH_SUBJECT`(예: `mailto:운영자 이메일`)를 설정합니다. 표준 웹 푸시 VAPID
  키 쌍을 안전한 환경에서 생성하고 개인키는 비밀 저장소에만 보관하세요.
  세 값 중 일부만 설정하면 서비스가 시작되지 않으며, 모두 없으면 알림 내역만 저장되고
  푸시 구독 API는 503을 반환합니다. 모든 인스턴스는 동일한 키를 사용해야 합니다.
- `local` 프로필은 사용자 홈의 `.wemeetnow\chat-service-push\config.properties`도
  선택적으로 읽습니다. 여기에 `chat.push.public-key`, `chat.push.private-key`,
  `chat.push.subject`를 지정할 수 있으며, 개인키 파일의 접근 권한을 사용자로 제한하세요.
  환경변수는 이 파일보다 우선합니다. 이 파일과 로컬 키는 저장소에 추가하지 마세요.
- HTTPS(또는 localhost)에서 회원이 **알림/푸시 설정 > 채팅 > 푸시 알림 켜기**를
  선택하고 브라우저 권한을 허용해야 합니다. 브라우저와 OS의 푸시 지원 및 권한에
  따라 동작하며, iOS에서는 홈 화면에 추가한 웹 앱이 필요할 수 있습니다.
- 수신 대상은 보낸 사람을 제외한 활성 채팅방 참여자입니다. 현재 푸시 구독과 알림
  목록은 회원 로그인에만 연결되어 있으며 게스트 수신은 지원하지 않습니다.
  알림 내용은 서버에 저장되고 목록에는 최근 100건을 표시합니다. 푸시에는 메시지
  내용이 포함되지 않으며 알림 클릭 시 목록이 열립니다.
- 메시지와 알림 내역은 함께 저장됩니다. 푸시는 커밋 후 비동기로 전송하며, 전송
  실패 시 로그를 남기지만 재시도하지 않습니다. 푸시 서비스의 보관 기한은 24시간입니다.
  `chat_notification`, `chat_push_subscription` 테이블을 사용하는 만큼 배포 환경의
  스키마 생성 권한 및 백업 정책을 확인하세요.

# CI/CD (GitHub Actions)

## 구조
- `dev` 브랜치에 push 시 자동 빌드 & EC2 배포
- `auth-service/` 변경 시 → auth-service 만 배포
- `chat-service/` 변경 시 → chat-service 만 배포

## GitHub Secrets 설정 (Repository → Settings → Secrets → Actions)

| Secret 이름 | 설명 | 예시 |
|---|---|---|
| `EC2_HOST` | EC2 퍼블릭 IP 또는 도메인 | `172.31.45.0` |
| `EC2_USERNAME` | EC2 SSH 접속 계정 | `ubuntu` |
| `EC2_SSH_KEY` | EC2 접속용 PEM 키 내용 (전체) | `-----BEGIN RSA PRIVATE KEY-----...` |
| `EC2_PORT` | SSH 포트 | `22` |

### EC2 SSH Key 등록 방법
```bash
# 로컬에서 PEM 파일 내용 전체 복사
cat your-key.pem
# 복사한 내용을 EC2_SSH_KEY 값으로 등록
```

## EC2 서버 사전 준비
```bash
# EC2 서버에서 한 번만 실행``
mkdir -p /wasapp/transfer
mkdir -p /wasapp/logfs/auth-service
mkdir -p /wasapp/logfs/chat-service
```

## 배포 흐름
```
dev 브랜치 push
  └── GitHub Actions 트리거
        ├── JDK 17 설치
        ├── Gradle 빌드 (-Pprofile=dev)
        ├── JAR → EC2 /wasapp/transfer/ 전송 (SCP)
        └── EC2 SSH 접속
              ├── 기존 프로세스 종료 (포트 기준)
              ├── 기존 JAR 백업 (.bak)
              ├── 새 JAR 배포
              ├── nohup java -jar 실행
              └── 포트 기동 확인 (최대 60초)
```

## 워크플로우 파일 위치
- `.github/workflows/deploy-auth-service-dev.yml` (포트 6112)
- `.github/workflows/deploy-chat-service-dev.yml` (포트 6113)

# Build 방법
```cmd
$ ./gradlew clean build
```

# 공통 HTTP API 응답 클래스

- 모든 API 응답은 `CommonApiResponse<T>` 클래스를 통해 일관된 구조로 반환됩니다.
- 구조:
  - `statusCode`: String (상태 코드)
  - `data`: T (실제 데이터, DTO/Map/List 등)
  - `message`: String (설명 메시지)
- 예시:
```java
CommonApiResponse<MyDto> response = CommonApiResponse.<MyDto>builder()
    .statusCode("2000")
    .data(myDto)
    .message("성공")
    .build();
```

# 전역 예외 처리

- `@RestControllerAdvice`와 `@ExceptionHandler`를 활용하여 전역적으로 예외를 처리합니다.
- 예외 발생 시, 일관된 에러 응답(JSON)과 로그가 남습니다.
- 구현 위치: `com.wemeetnow.chat_service.exception.GlobalExceptionHandler`
- 예시:
```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<CommonApiResponse<Void>> handleException(Exception ex) {
        log.error("Unhandled exception occurred", ex); // 전체 스택트레이스 로그
        CommonApiResponse<Void> response = CommonApiResponse.<Void>builder()
                .statusCode("5005")
                .data(null)
                .message(ex.getMessage() != null ? ex.getMessage() : "서버 오류가 발생했습니다.")
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
```

# 직접 실행
```bash
cd /wasapp
nohup java -Xms256m -Xmx512m -jar auth-service-0.0.1-SNAPSHOT.jar --server.port=6112 > /wasapp/logfs/auth-service/auth-service.log 2>&1 &
nohup java -Xms256m -Xmx512m -jar chat-service-0.0.1-SNAPSHOT.jar --server.port=6113 > /wasapp/logfs/chat-service/chat-service.log 2>&1 &
```

# Render & Railway MySQL 배포 및 연동 가이드

Render에서 Spring Boot 애플리케이션을 배포하고, Railway에서 제공하는 MySQL 데이터베이스와 안전하게 연동하는 과정에서 발생한 트러블슈팅과 최종 해결 방법을 정리한 가이드입니다.

---

## 1. 문제 상황 (Issue)
Render에 Spring Boot 애플리케이션(`auth-service`) 배포 시, 애플리케이션 초기 구동 단계에서 다음과 같은 에러가 발생하며 배포가 실패했습니다.
* **에러 메시지:** `java.lang.NullPointerException` 및 `Communications link failure` (SQL Error: 0, SQLState: 08S01)
* **원인:** Spring Boot가 구동되면서 DDL 실행 또는 데이터베이스 검증을 위해 Railway MySQL에 연결을 시도했으나, 네트워크 연결(Connection)을 수립하지 못함.

---

## 2. 주요 원인 분석

### ① 보안 정보 노출 위험 (Hardcoded Credentials)
초기 설정 파일(`application-db.properties`)에 데이터베이스 접속 주소, 비밀번호, JWT Secret 키가 평문(Raw Text)으로 기록되어 있어 GitHub에 그대로 Push될 경우 심각한 보안 위협이 있었습니다.

### ② 드라이버 암호화 통신 옵션 누락
Railway MySQL은 외부 환경에서 접속할 때 암호화 통신 방지 완화 파라미터(`allowPublicKeyRetrieval=true&useSSL=false`)가 URL 뒤에 붙지 않으면, 보안 메커니즘으로 인해 외부 컨테이너(Render)의 접속 패킷을 거부하여 `Communications link failure`를 유발합니다.

### ③ 빌드 시점(Docker Build) 환경 변수 주입 한계
스프링 속성 파일에 `${DB_URL}`과 같이 플레이스홀더를 사용하더라도, Render의 **Docker 빌드(Jar 생성) 시점**에 해당 환경 변수가 인식되지 않으면 기본값(`localhost:3306`)으로 Jar 파일이 빌드되어 버립니다. 이로 인해 런타임에 대시보드 환경 변수가 무시되는 현상이 발생했습니다.

---

## 3. 최종 해결 및 조치 단계 (Solution)

### 단계 1: Spring Boot 설정 파일 변수화 (`application-db.properties`)
실제 중요한 값들을 제거하고, 시스템 환경 변수를 주입받도록 구조를 변경했습니다. 값이 없을 경우를 대비한 로컬 기본값(`:기본값`)도 함께 정의했습니다.

```properties
# MySQL 8 드라이버 설정
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# 외부 환경 변수가 있으면 주입받고, 없으면 로컬 값 사용
spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3306/wemeetnow?serverTimezone=Asia/Seoul}
spring.datasource.username=${DB_USER:root}
spring.datasource.password=${DB_PASSWORD:Qwe123!!}

# JWT 설정 변수화
jwt.secret=${JWT_SECRET:default_local_secret_key_at_least_32_bytes_long!!}
```


## 4. 인프라 서비스 추가 (Service Discovery & API Gateway - Render 배포 버전)

마이크로서비스 간의 유연한 라우팅과 서비스 주소록 관리를 위해 인프라 레이어(`service-discovery`, `apigateway-service`)를 추가하고, 기존 독립 서비스들과 마찬가지로 **Render(render.com)** 플랫폼을 통해 클라우드 배포를 진행합니다.

### ① CI/CD 구조 및 환경 정의
- `dev` 브랜치에 push 시 GitHub Actions 또는 Render의 Webhook을 통해 해당 인프라 서비스 폴더의 변경 사항을 감지하여 자동 빌드 및 배포가 진행됩니다.
- **Render 환경 특성:**
  - Render는 내부적으로 포트를 동적 매핑하거나 기본적으로 `10000`번 포트 등을 사용하므로, 고정 포트 기반 제어보다는 Render 대시보드의 Web Service 설정을 따릅니다.
  - 외부로 노출되는 진입점은 Render에서 발급하는 공인 도메인(`*.onrender.com`)을 활용합니다.

### ② 워크플로우 및 빌드 커맨드 (Render 웹 서비스 설정)
- **Build Command:** `./gradlew clean bootJar -Pprofile=dev`
- **Start Command:** `java -Xms256m -Xmx512m -jar build/libs/*-SNAPSHOT.jar`

---

## 5. 인프라 구축 트러블슈팅 및 Render 환경 분리 가이드

### ① Render 내부의 유동 IP 및 유레카 서버 호스트네임 문제
- **문제 상황:** 유레카 서버와 게이트웨이를 `dev` 프로필로 Render에 배포했을 때, 다른 서비스들이 유레카 서버를 찾지 못하거나 웹 대시보드 접근이 불가능함.
- **원인 분석:** Render는 고정 IP(예: `43.203.242.84`)를 제공하지 않고 인스턴스가 재부팅될 때마다 내부 IP가 변경되는 유동 IP 환경입니다. 따라서 `eureka.instance.hostname`에 특정 IP나 `localhost`를 하드코딩하면 매핑이 깨지게 됩니다.
- **조치 사항:** `dev` 프로필의 유레카 서버 호스트네임에 Render가 제공하는 **실제 생성된 웹 서비스 도메인 주소**를 기입하여 모든 마이크로서비스가 고정된 도메인으로 유레카에 접속할 수 있도록 수정했습니다.

```properties
# [수정본] service-discovery 레포지토리의 resources-env/dev/application.properties
spring.application.name=service-discovery
# Render가 부여한 웹 서비스의 포트 (기본 설정을 따르거나 PORT 환경 변수 바인딩)
server.port=8761

# 💡 Render에서 발급받은 실제 유레카 서버 도메인 주소로 설정 (https:// 제외)
eureka.instance.hostname=backend-service-discovery.onrender.com
eureka.client.register-with-eureka=false
eureka.client.fetch-registry=false

# 클라이언트들이 이 도메인 경로를 통해 주소록을 등록/조회하도록 설정
eureka.client.service-url.defaultZone=https://${eureka.instance.hostname}/eureka/
eureka.instance.prefer-ip-address=false
```