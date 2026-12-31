# J2S-P1 · 협력사 출퇴근 관리 시스템

현장 PC가 1회용 QR을 띄우고, 작업자가 승인된 모바일 기기로 스캔해 출퇴근을 기록하는 시스템.
모든 응답과 커밋 메시지 본문 설명은 **한국어**로 작성한다 (커밋 제목은 기존 이력처럼 영어 명령문도 허용).

## 모듈 구성

| 경로 | 스택 | 역할 |
|---|---|---|
| `backend/` | Spring Boot 3.3 · Java 17 · JPA · Spring Security · PostgreSQL(Supabase) | REST API |
| `frontend-admin/` | React 18 · Vite 5 · TypeScript | `/qr` 현장 PC 첫 화면(출근 / 휴가 등록 버튼), `/qr/check` 출퇴근 QR, `/qr/leave` 휴가 등록(PIN), `/checkin` 모바일 웹 체크인, `/admin/**` 관리자 콘솔(로그인) |
| `scripts/` | PowerShell / Bash / Node | 검증 하네스 (`check.ps1`, `check.sh`) + 휴가 규칙 기준 (`leave-rules.json`, `check-leave-rules.mjs`) |

배포: Cloud Build → Cloud Run (`backend/cloudbuild.yaml`, `frontend-admin/cloudbuild.yaml`, region asia-northeast3, GCP 프로젝트 `j2s-p1-attendance`). 프론트 컨테이너는 nginx 로 정적 파일을 서빙하면서 `/api/admin/**` 를 `BACKEND_ORIGIN`(Dockerfile 기본값 = 백엔드 URL)으로 프록시한다. `main` 푸시 시 자동 배포되므로 **main에 올리기 전에 반드시 검증 스크립트를 통과**시킨다.

| 서비스 | 배포 URL |
|---|---|
| **대표 주소** (Firebase Hosting 사이트 `j2sp1`) | **https://j2sp1.web.app** — 모든 경로를 `j2s-frontend` Cloud Run 으로 넘김 |
| 백엔드 (`j2s-backend`) | https://j2s-backend-401796347608.asia-northeast3.run.app |
| 프론트엔드 (`j2s-frontend`) | https://j2s-frontend-401796347608.asia-northeast3.run.app (기존 주소, 계속 동작) |

(`gcloud run services list --region=asia-northeast3`로 최신 상태 재확인 가능)

서울 리전은 Cloud Run 도메인 매핑을 지원하지 않아 Firebase Hosting(`firebase.json`) 을 앞단에 둔다. Hosting 설정은 앱 배포(Cloud Build)와 별개라 `firebase.json` 을 바꿨을 때만 `npx firebase-tools deploy --only hosting` 으로 반영한다. Firebase Hosting 은 이름이 `__session` 인 쿠키만 Cloud Run 으로 넘기므로 관리자 세션 쿠키 이름을 바꾸지 말 것. 새 프론트 주소를 추가하면 `backend/cloudbuild.yaml` 의 `CORS_ALLOWED_ORIGINS` 에도 넣는다(QR·체크인 화면이 백엔드를 직접 호출).

**⚠️ 결제 계정 해제 금지**: Firebase 콘솔에서 요금제를 Spark 로 내리면 GCP 프로젝트의 결제 계정 연결이 끊겨 Cloud Run·Cloud Build 가 즉시 중단된다(2026-09-14 실제 장애 — 재연결 후에도 서비스별 복구에 시간이 걸림). 이 구성은 Blaze(종량제, 무료 사용량 내 사용)가 필수다.

## 명령어

로컬에는 전역 `mvn`, `docker`가 없다. 백엔드는 항상 **Maven Wrapper**(`backend/mvnw`, `mvnw.cmd`)를 쓴다.

```powershell
# 전체 검증 (백엔드 테스트 + 프론트 타입체크/빌드). 커밋 전 필수
.\scripts\check.ps1            # bash: ./scripts/check.sh
.\scripts\check.ps1 -Backend   # 일부만: -Rules / -Backend / -Frontend
.\scripts\check.ps1 -Rules     # 휴가 규칙 기준만 (초 단위, Maven 미실행)

# 백엔드
cd backend; .\mvnw -B -q test                     # 단위/슬라이스 테스트 (DB 불필요, H2 test 프로파일)
cd backend; .\mvnw -B -q -DskipTests compile      # 컴파일만
cd backend; .\mvnw spring-boot:run                # 실행 (루트 .env 의 SUPABASE_* 환경변수 필요)

# 관리자 프론트
cd frontend-admin; npm run typecheck              # tsc --noEmit
cd frontend-admin; npm run build                  # tsc + vite build
cd frontend-admin; npm run dev                    # http://localhost:5173
```

백엔드 테스트는 `src/test/resources/application-test.yml` 의 H2 인메모리 DB를 쓰므로 Supabase 접속 없이 돌아간다. 실행 시에는 루트 `.env` 를 읽지 않으니 `SUPABASE_JDBC_URL`, `SUPABASE_DB_USER`, `SUPABASE_DB_PASSWORD`, `ADMIN_PASSWORD` 를 셸 환경변수로 넘겨야 한다.

## 도메인 흐름 (변경 시 반드시 유지할 불변식)

1. **QR 발급** `GET /api/qr/generate` — `IpWhitelistFilter` 가 `/api/qr/**` 를 화이트리스트 IP(`ip_whitelist` 테이블)로 제한(원본 URI 가 아니라 디코딩된 경로로 판단 — `/api/%71r` 우회 방지). 접속 IP 는 `X-Forwarded-For` 의 **맨 뒤 값**(Cloud Run 이 붙이는 실제 접속 IP)으로 판단한다 — 앞쪽 값·`X-Real-IP` 는 클라이언트가 조작할 수 있어 허용 IP 사칭 우회가 되므로 쓰지 말 것. 앞단에 로드밸런서를 두면 형식이 바뀌니 다시 맞춘다. 토큰은 UUID, 유효 `app.qr.expiry-seconds`(60s). 화면(`QrScreen.tsx`)에는 토큰을 그대로 노출하지 않고 `/checkin?t=<token>` 주소로 인코딩한 QR 하나만 보여준다 — 등록/미등록 여부와 상관없이 이 QR 하나만 스캔하면 되고, `CheckIn.tsx`가 `t` 쿼리파라미터 유무로 "바로 처리" 와 "페이지 내 카메라로 재스캔"(북마크 등으로 토큰 없이 들어온 경우의 대체 경로) 을 자동 분기한다. QR 두 개(체크인용/등록용)를 따로 보여주는 옛 방식으로 되돌리지 말 것 — 사용자 혼동 문제로 의도적으로 통합함. `QrScreen.tsx`는 고정 주기 대신 2초마다 `/api/qr/status`로 현재 QR의 사용/만료 여부를 폴링하다가, 누군가 방금 그 QR로 출퇴근을 처리했으면 곧바로 새 QR을 받아온다(최대 60초까지 기다리게 하지 않기 위함). 모바일 웹의 기기 ID(`frontend-admin/src/services/deviceId.ts`)는 카메라 앱이 링크를 임시 인앱 브라우저로 열어 매번 저장공간이 초기화되는 경우를 대비해 `localStorage`+쿠키(5년) 이중 저장으로 동기화한다 — 시크릿(개인정보 보호) 모드에서는 둘 다 사라지므로, 미등록 기기일 때 `services/privateMode.ts`(detectincognitojs)로 시크릿 여부를 추정해 등록 폼 대신 브라우저별 일반 모드 전환 안내를 보여준다. 추정이라 오탐이 있을 수 있어 "그대로 등록하기" 탈출구를 두었고, 판별 실패·4초 초과 시 일반 모드로 간주한다(Chrome 계열은 IndexedDB 저장 속도 비율로 판별해 1초 남짓 걸림).
2. **QR 1회용** — `QrService.validateAndInvalidate` 가 조회·만료검사·`usedAt` 설정을 한 트랜잭션에서 처리. 재사용/만료/미존재는 모두 `false`. 이 메서드를 우회해 출퇴근을 기록하는 코드를 만들지 말 것.
3. **기기 승인** — `Device.status` PENDING → APPROVED → REVOKED. 출퇴근 API는 `APPROVED` 기기만 통과(`AttendanceService.validateDevice`: 미등록 401, 미승인 403).
4. **최초 등록 = 작업자 자가 생성** — `POST /api/devices/register` 는 사번(`^S\d{5}$`)이 없으면 이름과 함께 `Worker` 를 생성한다. 같은 사번에 PENDING/APPROVED 기기가 있으면 409.
5. **출퇴근은 각각 하루 1회** — `hasCheckedInToday`/`hasCheckedOutToday` 로 중복 출근·퇴근 모두 409. 모바일 체크인 화면은 당일 처리 완료된 항목의 버튼을 숨긴다.
6. **관리자 인증** — 서버 세션. `POST /api/admin/login` 이 `SecurityConfig` 의 인메모리 `admin` 계정(운영 전 DB 기반으로 교체 예정 TODO)을 검증하고 세션(쿠키 `__session` — Firebase Hosting 이 이 이름만 전달하므로 변경 금지, HttpOnly·SameSite=Strict, 운영은 Secure)에 인증 정보를 저장한다. 세션은 Spring Session JDBC 로 DB(`spring_session`, `spring_session_attributes` — 기동 시 `session/schema-postgresql.sql` 로 자동 생성, RLS 켜짐)에 두어 Cloud Run 인스턴스가 여러 개(maxScale 12)여도 유지된다. 유휴 만료는 `server.servlet.session.timeout`(기본 10분, `ADMIN_SESSION_TIMEOUT`) — 관리자 API 요청이 있어야만 연장되며, 프론트 헤더의 카운트다운이 0이 되거나 401 을 받으면 로그인 화면으로 보낸다. HTTP Basic 은 제거됨(되살리면 401 에 `WWW-Authenticate` 가 붙어 브라우저 기본 로그인 창이 뜬다). 쿠키가 서드파티로 차단되지 않도록 **관리자 API 는 프론트와 같은 출처 `/api/admin` 으로 호출**하고 프론트 nginx(`frontend-admin/nginx.conf.template`, 로컬은 `vite.config.ts` proxy)가 백엔드로 넘긴다 — 공개 API(QR·체크인)는 IP 화이트리스트가 클라이언트 IP 에 의존하므로 프록시하지 말고 백엔드로 직접 호출한다. `/api/admin/aa/**` 는 `ROLE_ADMIN`, 그 밖의 `/api/admin/**` 는 `ROLE_ADMIN`·`ROLE_AA`, 나머지 `/api/**` 는 permitAll 이고 기기ID/IP로 방어.
7. **역할(2026-12-31)** — **파트장** = `admin` 계정(`ROLE_ADMIN`, 전체 권한), **AA** = 파트장이 지정한 직원(`aa_accounts` 에 행이 있으면 AA, `ROLE_AA`, 아이디는 사번), **AP** = 그 외 일반직원(관리자 화면 접속 불가). AA 는 권한 관리(`/admin/roles`)를 뺀 관리자 기능을 쓰되, 휴가를 **확정하거나 되돌리는 모든 요청**(신청 승인·반려, 직접 등록·취소, 경조휴가, 휴가 기록 초기화)은 `leave_approvers` 로 맡은 AP 에게만 할 수 있다 — 그런 API 를 새로 만들면 반드시 `AaService.requireCanApprove` 를 거칠 것(빠뜨리면 승인 권한 할당이 우회된다). AA 의 휴가는 파트장만 승인하므로 AA 를 다른 AA 에게 맡길 수 없다. 처리한 사람은 `LeaveRequest.decidedBy` 에 남는다. AA 비밀번호는 임시 발급(원문은 한 번만 표시) → 첫 로그인 때 변경 필수(10자 이상)이고 5회 오류마다 PIN 과 같은 규칙으로 잠긴다. 권한은 세션에 저장되므로 `AaSessionFilter` 가 요청마다 AA 지정·퇴사·`credential_key` 를 다시 확인해 해제·초기화 즉시 세션을 끊는다(이 확인을 빼지 말 것).
8. **휴가관리** — 출퇴근과 **같은 작업자 명부**(`Worker`)를 쓴다. 별도 인원 테이블을 두지 말 것 — 작업자는 모바일 기기 등록 때 만들어지고, 관리자가 휴가관리 화면에서 **입사일을 채운 작업자만** 부여 대상이 된다(`Worker.joinedOn` 이 null 이면 대상 아님, `hasLeaveProfile()`). 이름·사번은 기기 등록 때의 값을 그대로 쓰므로 휴가 화면에서 고치지 않는다. 휴가는 **1일 단위만**(반차 없음) 쓰고 금액·정산은 다루지 않는다. `LeaveGrant` 1건 = 1일이고 잔여일수는 `AVAILABLE` 건수 — 사용하면 `USED`, 기한·퇴사로 날아가면 `EXPIRED` 로 바뀌어 이력이 남는다(집계 컬럼을 따로 두지 말 것). 월차는 전월 재직분에 대해 다음 달 1일 1일(월 중간 입사자는 입사월 제외, 12월분은 익년 1/1) — **만근(결근) 조건은 두지 않는다**(2026-12-29 결정). 결근은 `absences` 에 기록으로만 남고 부여에 영향을 주지 않으므로, 만근 판정을 되살리기 전까지 `LeaveGrantService` 가 결근을 조회하게 만들지 말 것. 여름휴가는 1/1·4/1·7/1·10/1 재직자에게 1일씩, 둘 다 부여 연도 12/31 만료다. 경조휴가는 부여 없이 사유별 영업일 5/3/1일을 쓰고 **월차·여름휴가를 깎지 않는다**. `LeaveGrantService.run(asOf)` 가 부여 후 소멸을 처리하며 `(worker, type, granted_on)` 유니크 제약으로 **멱등**하다 — `LeaveAutoGranter` 가 기동 시·1시간마다 확인해 하루 한 번 오늘 기준으로 자동 실행하고(`leave_grant_runs` 에 처리한 날 기록) 수동 실행과 겹치므로 이 멱등성을 깨지 말 것. 미래 기준일은 거부한다(1년치가 미리 부여되는 사고가 두 번 있었음). 영업일 판정은 `BusinessDayCalendar` 가 `WorkHourPolicy.isWorkday` 를 재사용한다(주말 + 등록된 휴일). 1일이 휴일이라 그달 첫 영업일에 입사한 사람은 1일 입사자로 본다. **휴가 규칙의 단일 출처는 `scripts/leave-rules.json`** 이다 — 규칙 문장·경조 사유와 일수·사용기한·부여일 사례가 전부 거기 있고, `LeaveRulesSpecTest` 가 그 파일을 읽어 실제 동작과 대조하며 **관리자 화면도 같은 내용을 import 해서 규칙을 표시**한다(`frontend-admin/src/services/leaveRules.ts`) — 프론트 Docker 빌드 컨텍스트가 `frontend-admin/` 이라 `scripts/` 가 들어가지 않으므로 사본 `leave-rules.generated.json` 을 두고, 규칙을 고친 뒤에는 **`node scripts/check-leave-rules.mjs --sync`** 로 사본을 맞춘다(어긋나면 하네스가 막는다). 프론트 컨테이너의 빌드 컨텍스트를 레포 루트로 바꾸지 말 것 — 루트에는 `.env` 와 `etc/`(직원 이름 자료)가 있어 이미지에 섞여 들어간다. 규칙을 바꿀 때는 **기준 파일을 먼저 고치고** 코드를 맞춘다(그 diff 가 규칙 변경의 기록이다). 하네스의 `휴가 규칙 기준` 단계(`scripts/check-leave-rules.mjs`)가 기준 파일의 형식, 시행일과 `application.yml` 의 일치, 대조 테스트의 존재까지 확인한다. 시행일은 `app.freelance-leave.effective-from`(기본 **2027-01-01**, `FREELANCE_LEAVE_EFFECTIVE_FROM` 로 덮어쓰고 비우면 입사일부터) — 이 날짜보다 앞선 부여일은 건너뛴다.
   관리자 메뉴 **직원관리**(`/admin/employees`)가 직원 목록·기기 승인이고, 직원별 휴가 사용·결근·PIN·입퇴사일은 **직원 상세**(`/admin/employees/{id}`)에 모은다. 목록은 기기 단위 행이라 기기 없는 직원을 따로 덧붙여 보여준다(빼면 상세로 갈 길이 없어진다). 휴가관리(`/admin/leaves`)에는 승인 대기·부여 처리·전체 현황만 둔다.
9. **직원 휴가 등록** — 접속 IP 는 제한하지 않는다(2026-12-30 결정, PIN 으로만 보호). 직원이 `/qr/leave` 에서 **사번 + 6자리 PIN** 으로 본인 확인 후 신청(`LeaveRequest` PENDING)하고, **관리자가 승인해야** `LeaveService.use`/`useCondolence` 를 거쳐 `LeaveUsage` 가 생기며 차감된다. 확정된 휴가의 기준은 항상 `LeaveUsage` 다(신청 상태로 판단하지 말 것). 신청 검증도 `LeaveService` 의 규칙을 재사용하며, 추가 조건은 월차·여름휴가의 지난 날짜 불가와 대기 건을 포함한 잔여 초과 불가뿐이다(경조휴가는 지난 날짜 허용). PIN 은 관리자가 직원 상세 화면에서 임시로 발급(초기화 겸용, 원문은 그때 한 번만 표시)하고 직원이 첫 로그인 때 바꿔야 쓸 수 있다. `leave_pins` 에 BCrypt 해시로만 두고 연속 5회 오류마다 잠근다(10분부터 두 배씩, 최대 24시간 — IP 제한이 없어 PIN 대입을 막는 유일한 장치이니 약화하지 말 것). 공용 PC라 쿠키·브라우저 저장소를 쓰지 않고 토큰을 화면 메모리에만 두며(`X-Leave-Token`, 서버는 SHA-256 만 `leave_kiosk_sessions` 에 저장, 5분 유휴 만료) 화면은 90초 무조작이면 첫 화면으로 돌아간다. `KioskHome` 은 5분마다 `/api/qr/status` 를 호출해 Cloud Run 콜드 스타트(약 20초)를 피한다.

## API 요약

아래 표의 `ADMIN` 은 따로 적지 않으면 파트장과 AA 모두를 뜻한다. 휴가를 확정·취소하는 API 는 AA 라면 맡은 AP 에게만 되고 아니면 403.

| 메서드/경로 | 인증 | 비고 |
|---|---|---|
| `GET /api/qr/generate` | IP 화이트리스트 | `{token, expiresAt, expiresInSeconds}`. 허용되지 않은 IP 는 `IpWhitelistFilter` 가 403 `{code: "IP_NOT_ALLOWED", message, ip}` (UTF-8 JSON, CORS 헤더 포함) — `QrScreen.tsx` 가 이 코드로 "QR을 표시할 수 없는 PC" 오류 화면과 접속 IP 를 보여준다 |
| `GET /api/qr/status?token=` | IP 화이트리스트 | `{active}` — 미사용·미만료 여부, 상태를 바꾸지 않는 조회 전용 |
| `POST /api/devices/register` | 없음 | 201, `DeviceRegisterDto` 검증 |
| `GET /api/devices/status?hardwareId=` | 없음 | `{status, workerName, checkedInToday, checkInAt, checkOutAt}` / `NOT_REGISTERED` — `checkInAt`/`checkOutAt`은 당일 최신 기록, 없으면 `null` |
| `POST /api/attendance/check-in`, `check-out` | 없음(기기ID 검증) | `{qrToken, hardwareId}` |
| `POST /api/admin/login` | 없음 | `{username, password}` (파트장 `admin`, AA 는 사번) → 200 세션 정보 + 세션 쿠키, 실패 401, AA 잠금 429 |
| `POST /api/admin/logout` | 세션 | 204, 세션 무효화 |
| `GET /api/admin/me` | ADMIN·AA | `{username, displayName, role: PART_LEADER/AA, mustChangePassword, approvableWorkerIds(파트장은 null), sessionTimeoutSeconds}`, 만료 시 401 |
| `POST /api/admin/password` | AA | 본인 비밀번호 변경 `{currentPassword, newPassword}` → 204. 파트장은 400 |
| `GET /api/admin/aa`, `POST /api/admin/aa/{workerId}`, `DELETE …/{workerId}` | **파트장만** | AA 목록 / 지정(201 `{password}` 임시 비밀번호) / 해제 |
| `POST /api/admin/aa/{workerId}/password`, `PUT …/{workerId}/approvals` | **파트장만** | 비밀번호 초기화 `{password}` / 휴가 승인을 맡길 AP 전체 교체 `{workerIds}` → 204, AA 가 섞이면 400 |
| `GET /api/admin/devices`, `/devices/pending` | ADMIN | |
| `PATCH /api/admin/devices/{id}/status?status=` | ADMIN | APPROVED / REVOKED |
| `DELETE /api/admin/devices/{id}` | ADMIN | 출퇴근 기록이 있어도 삭제 가능. 기록은 보존하고 `attendance_logs.device_id` 만 null 처리 |
| `GET/POST/DELETE /api/admin/ip-whitelist[/{id}]` | ADMIN | |
| `GET /api/admin/attendance/logs?startDate=&endDate=&employeeNo=&name=` | ADMIN | 모두 생략 가능(생략 시 오늘 하루). `employeeNo` 는 정확히 일치, `name` 은 부분 일치(대소문자 무시). 각 기록의 `flag` 는 `LATE`/`EARLY_LEAVE`/`OVERTIME`/`null` — `WorkHourPolicy` 가 조회 시 계산(DB 미저장), 기준은 `app.work-hours.*`(기본 평일 09:00 / 18:00 / 19:00 이후 야근, 분 단위 비교, 주말·등록된 휴일은 판정 안 함) |
| `DELETE /api/admin/attendance/logs/{id}` | ADMIN | 출퇴근 기록 1건 삭제 |
| `GET /api/admin/holidays?year=`, `POST /api/admin/holidays`, `DELETE /api/admin/holidays/{id}` | ADMIN | 휴일(공휴일·대체공휴일·회사 휴무일) 관리. POST `{date, name}` → 201, 같은 날짜 409. 등록된 날은 주말처럼 근무일에서 빠진다(`WorkHourPolicy.isWorkday`). 다음 해 공휴일·대체공휴일은 12/30 부터 `HolidayAutoRegistrar` 가 자동 등록한다(기동 시 포트를 열기 전 + 1시간마다 확인 — 포트를 연 뒤에는 요청이 없을 때 CPU 가 거의 없어 백그라운드 작업이 멈춘다, 놓치면 새해 첫 기동 때 보충 — Cloud Run 이 0개로 줄 수 있어 특정 시각 cron 으로 바꾸지 말 것). 연도당 한 번만 등록하고 `holiday_year_registrations` 에 남겨 관리자가 지운 휴일이 되살아나지 않는다. 날짜 규칙은 `KoreanHolidayCalendar`(음력 명절표 2050년까지)이며 선거일·임시공휴일은 수동 등록 |
| `GET /api/admin/attendance/daily?startDate=&endDate=&employeeNo=&name=` | ADMIN | 일별 근태 요약(작업자 × 날짜, 기본 이번 달 1일~오늘, 최대 1년, 미래 날짜 제외). `{date, workerName, employeeNo, checkInAt, checkOutAt, workMinutes, breakMinutes, holidayName, statuses[]}` — `workMinutes` 는 출근~퇴근에서 휴게 구간(`app.work-hours.break-start/end`, 기본 12:00~13:00)과 겹친 `breakMinutes` 를 뺀 값 — `DailyAttendanceService` 가 판정: NORMAL/LATE/EARLY_LEAVE/OVERTIME/ABSENT/MISSING_CHECK_IN/MISSING_CHECK_OUT/WORKING(오늘 근무 중)/NOT_YET(오늘 미출근)/WEEKEND_WORK/HOLIDAY_WORK(등록된 평일 휴일에 근무)/LEAVE(확정된 휴가 `LeaveUsage` 가 있는 날 — 기기 유무와 무관하게 표시하고 결근·지각·조퇴·누락은 판정하지 않음, 승인 대기 신청은 미반영). 결근 대상은 그날 승인 상태 기기를 가진 작업자(삭제된 기기는 알 수 없음). 관리자 화면 `/admin/summary`(근태 요약)가 이 응답으로 직원별 통계 그래프·일별×직원별 근태 히트맵(`AttendanceHeatmap`, 고정 status 팔레트 + 칸 글자 라벨)·통계표를 프론트에서 집계한다 |


| `GET /api/admin/leaves/members`, `GET /api/admin/leaves/members/{id}` | ADMIN | 휴가 명부 = 직원관리의 작업자 전원(입사일 미입력자 포함). `{id}` 는 작업자 id |
| `PUT /api/admin/leaves/members/{id}/profile` | ADMIN | `{joinedOn, resignedOn}` — 입사일을 채우면 부여 대상이 된다. 퇴사일이 입사일보다 앞서면 400. 이름·사번은 받지 않는다 |
| `DELETE /api/admin/leaves/members/{id}/leave-data` | ADMIN | 휴가 기록 초기화 — 부여·사용·경조사·결근을 지우고 입사일·퇴사일을 비운다. 작업자 자체는 남는다 |
| `GET/POST /api/admin/leaves/members/{id}/absences`, `DELETE …/absences?date=` | ADMIN | 결근. POST `{absentOn, note}` → 201. 입사일 미입력 400, 영업일만(주말·휴일 400), 같은 날 휴가가 있으면 409. 기록 전용이라 월차 부여에는 영향을 주지 않는다 |
| `POST /api/admin/leaves/members/{id}/usages`, `DELETE …/usages?date=` | ADMIN | 월차·여름휴가 1일 사용/취소. POST `{type, usedOn, note}` → 201. 잔여 없음·발생 전 사용·기한 경과·주말/휴일·같은 날 중복·결근일은 모두 거부. 취소하면 소비했던 부여 건이 `AVAILABLE` 로 돌아온다 |
| `GET/POST /api/admin/leaves/members/{id}/condolence-events`, `POST …/{eventId}/days?date=` | ADMIN | 경조휴가. POST `{reason, occurredOn, startOn}` → 201, 사유별 인정 일수(5/3/1)만큼 `startOn` 부터 영업일로 배정. `/days` 는 나눠 쓸 때 기존 경조사에 하루를 더 붙인다(한도 초과 409) |
| `GET /api/admin/leaves/balances?year=`, `GET /api/admin/leaves/members/{id}/balance?year=` | ADMIN | 연도별 현황(입사일이 있는 작업자만). `{workerId, name, employeeNo, joinedOn, resignedOn, year, monthly{granted,used,expired,remaining}, summer{…}, condolenceUsed}`. `year` 생략 시 올해 |
| `GET /api/admin/leaves/members/{id}/history?year=` | ADMIN | `{grants[], usages[]}` — 부여·소멸 이력과 사용 내역. `year` 를 생략하면 전체 기간 |
| `GET/POST /api/admin/leaves/members/{id}/pin` | ADMIN | GET `{issued, mustChange, locked}`, POST 임시 PIN 발급·초기화 `{pin}` |
| `GET /api/admin/leaves/requests?status=`, `POST …/requests/{id}/approve`, `POST …/requests/{id}/reject` | ADMIN | 직원 휴가 신청 목록(기본 PENDING)·승인·반려(`{reason}` 필수). 승인 시 다시 검증해 쓸 수 없으면 400/409 이고 신청은 대기로 남는다. 이미 처리된 신청 409 |
| `POST /api/kiosk/leaves/login` | 없음(PIN 검증) | `{employeeNo, pin}` → `{token, workerName, mustChangePin, expiresInSeconds}`. 틀리면 401(사번 존재 여부 비노출), 잠금 429 |
| `POST /api/kiosk/leaves/pin`, `POST …/logout` | `X-Leave-Token` | 임시 PIN 을 새 PIN 으로 변경 `{newPin}` / 로그아웃 |
| `GET /api/kiosk/leaves/me`, `POST …/requests`, `DELETE …/requests/{id}` | `X-Leave-Token` | 본인 현황 `{balance, requests[], usages[]}` / 신청 `{type, startOn, reason, occurredOn, note}` 201 / 승인 전 취소 |
| `POST /api/admin/leaves/grants/run?asOf=` | ADMIN | 부여·소멸 일괄 처리(기본 오늘, 미래 날짜 400). `{asOf, monthlyGranted, summerGranted, expiredByYearEnd, expiredByResignation}`. 같은 날짜로 여러 번 실행해도 중복 부여하지 않으므로 다시 돌리면 전부 0 |

프론트의 타입/호출은 `frontend-admin/src/services/api.ts` 한 곳에 모여 있다. 백엔드 응답 형태를 바꾸면 이 파일의 인터페이스도 같이 고친다.

## 코드 규칙

- **백엔드**: Lombok(`@RequiredArgsConstructor`, `@Getter/@Setter`, `@Builder`) 사용. 오류는 `ResponseStatusException` 으로 HTTP 상태와 한국어 메시지를 함께 던진다. `@Valid` 실패 메시지는 `GlobalExceptionHandler` 가 그대로 노출한다. 엔티티 직렬화 순환(`Worker.devices` 는 `@JsonIgnore`)을 깨지 말 것. 새 조회 API는 LAZY 연관을 `JOIN FETCH` 로 미리 가져온다(`findAllWithWorker` 패턴).
- **DB 스키마**: `ddl-auto: update` 에 의존한다. 컬럼 추가는 nullable 로 시작하고, 이름 변경/삭제는 Supabase 콘솔에서 수동 마이그레이션이 필요하므로 반드시 사용자에게 알린다. `public` 스키마 테이블은 전부 RLS 가 켜져 있고 정책은 없다(2026-09-14 적용) — Supabase anon/publishable 키로는 읽기·쓰기가 막히고, 테이블 소유자 `postgres` 로 접속하는 백엔드만 접근한다. `ddl-auto` 가 새 엔티티 테이블을 만들면 RLS 가 꺼진 채 생성되므로 배포 후 `ALTER TABLE public.<table> ENABLE ROW LEVEL SECURITY;` 를 적용하고, 백엔드 DB 계정을 소유자가 아닌 계정으로 바꾸거나 `FORCE ROW LEVEL SECURITY` 를 쓰면 백엔드도 막히니 주의한다.
- **프론트**: 스타일링은 Tailwind CSS v4(`@tailwindcss/vite` 플러그인, `src/index.css` 의 `@theme` 블록에 `brand` 색상/폰트 토큰 정의)로 전면 전환했다. 클래스 기반 CSS 파일(`theme.css`)은 삭제됨 — 새 UI는 전부 Tailwind 유틸리티 클래스로 작성한다. 반복되는 패턴(통계 카드, 상태 배지, 패널, 버튼, 입력 필드)은 `src/components/dashboard.tsx` 의 공용 컴포넌트를 재사용한다. 아이콘은 `lucide-react`. 화면 톤은 **현대카드 홈페이지를 참고한 흑백 톤**이다(2026-12-30 사용자 결정, 이전 "가을" 톤은 폐기) — 흰 배경, 검정 글자, 얇은 회색 구분선, 크고 굵은 제목(`text-[34px]` 이상), 그림자·장식 그림 없음. 색은 `index.css` 의 `@theme` 에서만 정한다: `slate` 는 색기 없는 회색, `brand` 는 검정(주요 버튼·선택 상태), 모서리는 버튼·입력칸 8px / 카드 16px. 원색은 핵심 행동 타일에만 쓴다 — 출근 `point-blue`, 휴가 등록 `point-orange`(검정 글자), 퇴근 검정. `KioskHome` 의 두 버튼과 `CheckIn.tsx` 의 출근/퇴근 버튼은 신용카드 비율의 큰 타일이다. 상태색은 에메랄드/앰버/로즈 `-600`~`-700` 을 배지·경고에만 쓴다. 관리자 메뉴는 왼쪽이 아니라 **상단 가로 메뉴**(`App.tsx`)다. 글꼴은 Pretendard(jsDelivr CDN, `index.html`)이고 `font-mono` 도 같은 글꼴에 숫자 폭만 고정한 것이다. 현대카드의 로고·전용 서체·카드 이미지는 가져오지 않는다. 데이터 테이블 화면(직원관리 등)에서는 같은 숫자를 중복 표시하는 `StatRow`/`StatTile` 4칸 카드 그리드를 남발하지 말 것 — `EmployeeManagement.tsx`처럼 카운트를 필터 탭 라벨에 붙이고 `PageHeader`의 `sub`에 요약을 한 줄로 녹이는 쪽이 더 정제돼 보인다. 행마다 반복되는 작업 버튼도 색깔 있는 필 버튼을 여러 개 늘어놓기보다 아이콘 전용 고스트 버튼(`title` 툴팁)로 줄이고, 이름+사번처럼 성격이 같은 두 값은 별도 컬럼 대신 한 셀에 주/부 텍스트로 묶어 컬럼 수를 줄인다. 상태는 컴포넌트 로컬 `useState`, 전역 상태 라이브러리 없음. 관리자 인증은 서버 세션 쿠키라 브라우저 저장소에 토큰을 두지 않는다(`api.ts` 의 `adminHttp` 가 `/api/admin` 호출 전담, 401 시 `admin-session-expired` 이벤트).
- **비밀값**: 루트 `.env`, `frontend-admin/.env` 는 절대 읽거나 커밋하지 않는다(훅이 차단). 예시는 `.env.example` 에만 추가한다. 관리자(`admin`) 비밀번호는 `ADMIN_PASSWORD` 환경변수로만 받고 기본값이 없다(없으면 기동 실패 — 공개 저장소이므로 기본값을 되살리지 말 것). 운영 값은 Secret Manager `j2s-admin-password` 이고 `.\scripts\set-admin-password.ps1` 로 바꾼다. `admin1234` 는 테스트 프로파일 전용이다.

## 작업 완료 기준 (Definition of Done)

1. `.\scripts\check.ps1` 전부 통과 (수정한 모듈에 맞춰 `-Backend` 등으로 좁혀도 되지만 커밋 전엔 전체).
2. 백엔드 로직 변경 시 `backend/src/test` 에 대응 테스트 추가/수정. 서비스 계층은 Mockito 단위 테스트, 보안/필터/컨트롤러는 `@WebMvcTest` 슬라이스.
3. API 계약 변경 시 `frontend-admin/src/services/api.ts` 와 이 문서의 API 표를 갱신.
4. **커밋·배포는 자동으로 진행한다** (2026-09-11 이후 정책). 소스를 수정했으면 `.\scripts\check.ps1` 전체 통과를 확인한 뒤, 매번 사용자에게 묻지 말고 변경 단위별로 나눠 커밋하고 `main` 에 push 한다 — push 가 Cloud Build 를 트리거해 GCP(backend/frontend) 자동 배포로 이어진다. 검증이 실패하면 절대 커밋·push 하지 말고 원인을 고친 뒤 재검증한다. 커밋 제목은 기존 이력 스타일(영어 명령문 한 줄)을 따른다.

## 알려진 제약

- 로컬 JDK 는 25 이고 프로젝트 타깃은 17 이다. `pom.xml` 의 `maven.compiler.release=17` 로 컴파일은 되지만, JDK 17 설치가 가장 확실하다.
- `docker-compose.yml` 은 백엔드 컨테이너만 정의한다(DB 는 Supabase). 로컬 docker 미설치.
