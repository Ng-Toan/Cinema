# Cinema — Hệ thống đặt vé xem phim trực tuyến

Cinema là đồ án cá nhân xây dựng website đặt vé cho **một rạp có nhiều phòng chiếu**, từ tra cứu phim, giữ ghế, chọn bắp nước và thanh toán đến quản lý vé, hủy đơn và theo dõi hoàn tiền. Phân hệ quản trị hỗ trợ chuẩn bị dữ liệu bán vé, quản lý nội dung, theo dõi giao dịch và tổng hợp báo cáo.

Trọng tâm của dự án là tính nhất quán khi nhiều người cùng đặt ghế, quyền giữ có thời hạn, xác minh kết quả thanh toán, xử lý yêu cầu lặp và bảo toàn lịch sử giao dịch.

**Stack:** React · TypeScript · Spring Boot · Java 21 · SQL Server · Docker · VNPay Sandbox

## Mục lục

- [Chức năng và phạm vi](#chức-năng-và-phạm-vi)
- [Quy tắc nghiệp vụ](#quy-tắc-nghiệp-vụ)
- [Kiến trúc và công nghệ](#kiến-trúc-và-công-nghệ)
- [Cấu trúc mã nguồn](#cấu-trúc-mã-nguồn)
- [Cơ sở dữ liệu](#cơ-sở-dữ-liệu)
- [Chạy local trên Windows](#chạy-local-trên-windows)
- [Cấu hình tích hợp](#cấu-hình-tích-hợp)
- [Đường dẫn và API](#đường-dẫn-và-api)
- [Kiểm thử và CI](#kiểm-thử-và-ci)
- [Xử lý sự cố](#xử-lý-sự-cố)
- [Giới hạn và hướng phát triển](#giới-hạn-và-hướng-phát-triển)
- [Tài liệu dự án](#tài-liệu-dự-án)

## Chức năng và phạm vi

### Khách truy cập và khách hàng

| Nhóm | Chức năng |
| --- | --- |
| Tra cứu | Trang chủ, phim, chi tiết phim, trailer, lịch chiếu, tin tức và thông tin rạp. |
| Tài khoản | Đăng ký xác minh OTP email, đăng nhập email hoặc Google, khôi phục mật khẩu, cập nhật hồ sơ và quản lý liên kết Google. |
| Đặt vé | Xem ghế theo suất, giữ/đổi/bỏ giữ ghế, chọn bắp nước và combo, xem tổng tiền. |
| Thanh toán | Chuyển đến VNPay Sandbox và theo dõi kết quả đã được backend xác minh. |
| Đơn và vé | Tra cứu đơn thuộc tài khoản, xem chi tiết và QR vé điện tử, hủy toàn đơn đủ điều kiện, theo dõi hoàn tiền. |
| Tương tác | Đăng/sửa/xóa đánh giá khi đủ điều kiện; xem và đánh dấu đã đọc thông báo. |

### Quản trị viên

| Nhóm | Chức năng |
| --- | --- |
| Dữ liệu bán vé | Quản lý phim và gán thể loại; lập, mở bán, sửa/hủy suất theo điều kiện; cập nhật trạng thái phòng ghế; quản lý bắp nước. |
| Khách hàng | Tra cứu tài khoản, khóa/mở khóa khách hàng kèm lý do. |
| Giao dịch | Tra cứu đơn, vé, thanh toán; đối soát thanh toán; theo dõi khoản hoàn và xác nhận đã hoàn tiền thủ công. |
| Nội dung | Quản lý tin tức, ẩn/hiện đánh giá kèm lý do và xem thông báo quản trị. |
| Báo cáo | Tổng quan vận hành, tiền thu/hoàn, số liệu phim/vé/bắp nước, xuất Excel và tra cứu nhật ký. |

Có hai vai trò `CUSTOMER` và `ADMIN`. Khách truy cập là trạng thái chưa đăng nhập. Backend kiểm tra vai trò và quyền sở hữu; quản trị viên dùng khu vực quản trị riêng, không dùng quyền quản trị để đặt vé cá nhân.

### Trạng thái triển khai

Các nhóm chức năng trên đã có use case, API và giao diện tương ứng trong source. Frontend vẫn giữ adapter demo để phát triển/kiểm thử; cấu hình nguồn dữ liệu quyết định đường xử lý. Phần [chạy local](#chạy-local-trên-windows) hướng dẫn cấu hình các luồng API.

VNPay chỉ hỗ trợ **sandbox**. Hoàn tiền mặc định là **quản trị viên xác nhận khoản tiền đã được hoàn ngoài hệ thống**; source có nhánh hoàn qua VNPay được bật riêng khi đủ điều kiện. Mã tích hợp hoặc bộ test không khẳng định provider đã cấp quyền, môi trường đang bật tính năng hay lần kiểm thử hiện tại đã đạt.

## Quy tắc nghiệp vụ

| Nghiệp vụ | Quy tắc chính |
| --- | --- |
| Giữ ghế | Mỗi đơn 1–8 chỗ vật lý; Couple tính 2 chỗ. Giữ toàn bộ lựa chọn hoặc từ chối cả lượt. |
| Hạn giữ | `min(thời điểm giữ + 5 phút, giờ chiếu − 15 phút)`. Reload, đổi ghế hoặc sửa món không gia hạn. |
| Đổi/bỏ giữ | Kiểm tra chủ sở hữu, generation và trạng thái thanh toán; yêu cầu cũ không tác động lên lượt giữ mới. |
| Bắp nước | Tối đa 10 đơn vị/đơn, số lượng nguyên không âm. Phần thêm kiểm tra trạng thái bán và giá đã xác nhận. |
| Giá và lịch sử | Backend tính giá/tổng. Đơn lưu snapshot giá, tên và thông tin cần thiết để bảo toàn lịch sử. |
| Lịch chiếu | Phim công bố, phòng hoạt động, giờ hợp lệ, không chồng lịch; áp dụng **30 phút dọn phòng** theo quyết định cập nhật. |
| Thanh toán | Return URL chỉ điều hướng. IPN/query phải được xác minh và xử lý idempotent mới có thể xác nhận đơn/cấp vé. |
| Kết quả chưa rõ | Timeout không đồng nghĩa thất bại; theo dõi/đối soát theo cấu hình. |
| Tiền muộn/dư | Ghi khoản thu, tạo nghĩa vụ hoàn `LATE_PAYMENT`/`EXCESS_PAYMENT`; không giành lại ghế hoặc cấp vé lần hai. |
| Hủy đơn | Hủy toàn bộ đơn `CONFIRMED` khi còn ít nhất 60 phút trước giờ chiếu; hoàn gồm cả vé và bắp nước. |
| Hoàn tiền | Không hoàn trùng/vượt khoản thu. Xác nhận thủ công ghi nhận tiền đã hoàn, không phải duyệt hủy hoặc chuyển tiền ngân hàng. |
| Vé điện tử | QR chung của đơn hiển thị khi đơn/vé hợp lệ đến lúc suất kết thúc; chưa xác nhận việc vào rạp. |
| Đánh giá | Có bằng chứng mua vé hợp lệ, suất đã kết thúc; một đánh giá hiện hành/khách/phim, điểm nguyên 1–5. |
| Báo cáo | Tách tiền thu, tiền hoàn và doanh số đơn xác nhận. Thu ròng không phải lợi nhuận; vé thương mại khác số chỗ Couple. |

Trạng thái được quản lý riêng:

- **Đơn:** `PENDING_PAYMENT`, `CONFIRMED`, `EXPIRED`, `CANCELLED`.
- **Thanh toán:** `PENDING`, `UNKNOWN`, `FAILED`, `SUCCEEDED`.
- **Hoàn tiền:** `PENDING`, `PROCESSING`, `UNKNOWN`, `FAILED`, `SUCCEEDED`.
- **Ghế theo suất:** `AVAILABLE`, `HELD`, `SOLD`, `BLOCKED`.

Một đơn đã hủy vẫn có thể có thanh toán thành công và khoản hoàn đang chờ xử lý. Đây là trạng thái của ba nghiệp vụ khác nhau.

## Kiến trúc và công nghệ

```text
Trình duyệt: React / TypeScript
    │
    ├── REST / JSON ──> API / Spring Security
    │                       │
    │                  Application / Use case
    │                       │
    │                  Domain + các port
    │                       │
    │                  Infrastructure
    │                       ├── JPA / JDBC ──> SQL Server
    │                       ├── Google OIDC
    │                       ├── Brevo email OTP
    │                       ├── VNPay Sandbox
    │                       └── Lưu trữ ảnh trên filesystem
    │
    └── WebSocket / STOMP <── Sự kiện sau commit / Outbox worker
```

Backend là **một ứng dụng Maven nguyên khối**, tổ chức theo định hướng Clean Architecture có điều chỉnh: `api` tiếp nhận HTTP, `application` điều phối use case/port, `infrastructure` triển khai lưu trữ và tích hợp, `domain` chứa entity/enums. Entity nghiệp vụ dùng chung với JPA; application có dùng Spring, nên không độc lập hoàn toàn với framework.

| Thành phần | Công nghệ |
| --- | --- |
| Frontend | React 19, TypeScript 6, Vite 8, React Router, TanStack Query, Axios, React Hook Form/Zod. |
| Giao diện và báo cáo | Lucide, Chart.js/Recharts, SweetAlert2, QR canvas với `qrcode`. |
| Backend | Java 21, Spring Boot 4.1.1, Spring Web MVC, Maven Wrapper. |
| Danh tính | Spring Security, OAuth2/OIDC, JWT RS256, PBKDF2. |
| Persistence | Spring Data JPA/Hibernate, JDBC/native SQL, Microsoft JDBC Driver, Flyway. |
| Database | SQL Server 2025 Express trong Docker Compose. |
| Realtime | Spring WebSocket/STOMP, simple broker trong tiến trình backend. |
| Kiểm thử | Spring Boot/JUnit, SQL Server thật, Node test runner và Playwright Chromium. |
| CI | GitHub Actions, Java 21, Node 24, SQL Server cô lập cho job backend. |

Phiên bản khai báo nằm trong [pom.xml](backend/pom.xml) và [package.json](frontend/package.json); dependency frontend được khóa bởi [package-lock.json](frontend/package-lock.json).

### Tính nhất quán và bảo mật

- SQL Server transaction/khóa, generation, version và idempotency bảo vệ thao tác đồng thời. WebSocket báo thay đổi để client refetch, không thay thế khóa database.
- Thông báo/outbox được ghi cùng transaction phù hợp; worker phát sự kiện có retry. Gọi provider đối soát/hoàn nằm ngoài transaction database dài.
- Access token ở bộ nhớ frontend; refresh token ở cookie `HttpOnly`, hash trong database và có rotation/family. Backend kiểm tra hiệu lực tài khoản/phiên, CSRF và CORS theo cấu hình.
- Google không tự liên kết tài khoản chỉ từ email client. Bí mật không đặt trong `VITE_*`, URL, audit hoặc source.
- Lưu thời gian UTC; hiển thị lịch và xác định kỳ báo cáo theo `Asia/Ho_Chi_Minh`.

## Cấu trúc mã nguồn

```text
Cinema/
├── .github/workflows/ci.yml
├── backend/
│   ├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/
│   └── src/
│       ├── main/java/com/ngtoan/cinema/
│       │   ├── CinemaApplication.java
│       │   ├── api/controller/          # REST API và chuyển đổi HTTP
│       │   ├── application/             # Use case, port theo nghiệp vụ
│       │   ├── domain/                  # Entity JPA dùng chung, enum
│       │   └── infrastructure/          # Persistence, security, tích hợp
│       ├── main/resources/
│       │   ├── application.yaml
│       │   ├── application-local.yaml
│       │   └── db/migration/            # Flyway V1–V21
│       └── test/java/com/ngtoan/cinema/
├── frontend/
│   ├── public/                          # Tài nguyên giao diện
│   ├── scripts/vite.mjs                 # Launcher cho Windows có # trong path
│   ├── src/{app,features,shared,assets,styles}/
│   ├── tests/                           # Unit, browser/API và script live
│   └── package.json, package-lock.json, .env.example
├── database/
│   ├── bootstrap/create-database.sql    # Database và SQL login
│   └── reference/cinema_schema_reference.sql
├── scripts/                             # Khởi tạo, chạy, test; ci/ cho Linux
├── docs/foundation/                      # Nền tảng và quyết định
├── compose.yaml
├── .env.example                         # Mẫu cấu hình backend/local
└── README.md
```

## Cơ sở dữ liệu

Migration hiện tạo **31 bảng ứng dụng**, không tính `flyway_schema_history`. Có **30 entity JPA**; `RoomCouple` được xử lý bằng JDBC. Reference V1 là mốc lịch sử, không đại diện toàn bộ schema sau các migration mới.

| Nhóm dữ liệu | Bảng |
| --- | --- |
| Danh tính và xác minh | `Account`, `AuthSession`, `RegistrationChallenge`, `PasswordResetChallenge`, `OtpChallenge`. |
| Phim và tài nguyên | `Movie`, `Genre`, `MovieGenre`, `MovieAsset`. |
| Phòng, ghế và suất | `Room`, `Seat`, `SeatType`, `RoomCouple`, `Showtime`, `ShowtimePrice`, `ShowtimeSeat`. |
| Đơn và vé | `Booking`, `BookingSeat`, `BookingFood`, `Ticket`, `FoodProduct`. |
| Tiền | `PaymentAttempt`, `Refund`, `RefundAttempt`. |
| Nội dung và tương tác | `NewsArticle`, `Review`, `Notification`. |
| Truy vết và hỗ trợ | `AuditRecord`, `IdempotencyRequest`, `OutboxEvent`, `ProcessedEvent`. |

- **Bootstrap** tạo database/login và quyền; **Flyway** tạo/cập nhật schema; **JPA** validate và thao tác dữ liệu.
- Không import reference rồi chạy V1 lần nữa; `baseline-on-migrate=false`, `ddl-auto=validate`, `open-in-view=false`.
- Thay đổi schema dùng migration tiếp theo, không sửa migration đã áp dụng.
- Migration có dữ liệu khởi tạo thể loại, bố trí phòng ghế, menu và tin tức. Database mới không có sẵn phim/lịch bán vé hoặc tài khoản đăng nhập mặc định.

## Chạy local trên Windows

### 1. Yêu cầu

| Công cụ | Yêu cầu |
| --- | --- |
| Java | JDK 21; `JAVA_HOME` hoặc `PATH` trỏ đúng bản. |
| PowerShell | 7.2 trở lên; dùng `pwsh`. |
| Docker | Docker Desktop với Linux containers và Docker Compose; môi trường SQL Server x86_64. |
| Node/npm | Khuyến nghị Node 24, npm ≥10; engines cũng chấp nhận Node `^22.13.0` hoặc `>=24`. |
| Tài nguyên | SQL container giới hạn 3 GiB RAM, SQL memory 2 GiB, 2 CPU; cấp đủ tài nguyên cho Docker. |

Sau khi clone, mở PowerShell tại **root Cinema**. Các lệnh sau dùng root trừ khi ghi rõ. Nếu script bị chặn, có thể cho phép trong cửa sổ hiện tại:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
```

### 2. Khởi tạo môi trường và khóa JWT

```powershell
.\scripts\Initialize-LocalEnv.ps1
```

Script tạo `.env` bị gitignore với ba mật khẩu database ngẫu nhiên, độc lập; giữ nguyên nếu file đã tồn tại. Nó **chỉ tạo nhóm cấu hình database**, chưa điền toàn bộ mẫu [.env.example](.env.example).

Với máy mới, tạo khóa RSA ngoài repo rồi bổ sung cấu hình local **một lần**:

```powershell
$cinemaKeyDirectory = Join-Path $env:USERPROFILE '.cinema/auth'
.\scripts\New-AuthKeys.ps1 -Directory $cinemaKeyDirectory

$cinemaLocalConfig = @(
    "CINEMA_AUTH_PRIVATE_KEY=$(Join-Path $cinemaKeyDirectory 'cinema-private.pem')"
    "CINEMA_AUTH_PUBLIC_KEY=$(Join-Path $cinemaKeyDirectory 'cinema-public.pem')"
    "CINEMA_OTP_HMAC_SECRET=$([Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32)))"
    "CINEMA_MOVIE_STORAGE_ROOT=$(Join-Path $env:USERPROFILE 'CinemaData/movie-images')"
    'CINEMA_FRONTEND_ORIGIN=http://localhost:5173'
    'CINEMA_AUTH_COOKIE_SECURE=false'
    'CINEMA_AUTH_LOCAL_HTTP=true'
    'CINEMA_AUTH_COOKIE_SAME_SITE=Strict'
    'CINEMA_GOOGLE_ENABLED=false'
    'CINEMA_VNPAY_MODE=off'
    'CINEMA_VNPAY_REFUND_ENABLED=false'
    'CINEMA_VNPAY_AUTO_PROCESSING_ENABLED=false'
)
Add-Content -LiteralPath .env -Value $cinemaLocalConfig -Encoding utf8
```

Nếu đã cấu hình, chỉnh các dòng hiện có thay vì nối lại hoặc tạo lại khóa. Script khóa từ chối ghi đè file đã tồn tại. Giữ khóa riêng chỉ cho tài khoản chạy backend đọc được.

`.env` dùng từng dòng `KEY=value`, không bọc giá trị bằng dấu nháy, không đặt dấu cách quanh `=`. Đường dẫn phải tuyệt đối; loader không mở rộng `$env:...` hoặc `~` viết trực tiếp trong file. Spring Boot không tự đọc `.env`; script chạy backend nạp biến môi trường.

Cấu hình trên dùng cho khởi động local với Google/VNPay tắt. Đăng ký/khôi phục mật khẩu qua email cần bổ sung Brevo ở phần [cấu hình tích hợp](#cấu-hình-tích-hợp).

### 3. Khởi động SQL Server và backend

```powershell
docker compose pull
docker compose up -d --wait --wait-timeout 240
.\scripts\Bootstrap-Database.ps1
.\scripts\Run-Backend.ps1
```

SQL Server được bind tại `127.0.0.1:14330`, database `QuanLiCinema`. Bootstrap chuẩn bị database và login; backend chạy Flyway, validate mapping và mở HTTP tại `http://localhost:8080`.

Ứng dụng dùng login `cinema_app`; Flyway dùng `cinema_migration`. `sa` chỉ cho bootstrap/quản trị container. Không đổi mật khẩu `.env` sau khi đã có login/volume mà chưa đồng bộ SQL Server.

Kiểm tra sức khỏe từ cửa sổ khác:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

### 4. Khởi động frontend

Mở cửa sổ PowerShell khác tại root:

```powershell
Set-Location frontend
npm ci
if (-not (Test-Path -LiteralPath .env.local)) {
    Copy-Item -LiteralPath .env.example -Destination .env.local
}
```

Giữ các giá trị sau trong `frontend/.env.local` khi dùng các luồng API hiện hành:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
VITE_CINEMA_AUTH_SOURCE=api
VITE_CINEMA_CATALOGUE_SOURCE=api
VITE_CINEMA_ADMIN_MOVIE_SOURCE=api
VITE_CINEMA_ADMIN_ACCOUNT_SOURCE=api
VITE_CINEMA_ADMIN_DATA_SOURCE=mock
VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED=false
```

**Vì sao vẫn có `ADMIN_DATA_SOURCE=mock`?** Đây là cờ shell/adapter quản trị cũ, không phải công tắc chung cho mọi trang. Với cấu hình trên, tài khoản/phim và các trang nghiệp vụ tương ứng chọn API qua cờ nguồn hoặc xác thực thật. `AdminPage` hiện chặn phần lớn route nếu đổi cờ tổng này thành `api`; không đổi tất cả `mock` thành `api` theo tên biến. Xem [AdminPage](frontend/src/features/admin/AdminPage.tsx) và [AdminShell](frontend/src/features/admin/layout/AdminShell.jsx).

Sau khi kiểm tra cấu hình, chạy trong `frontend/`:

```powershell
npm run dev -- --port 5173 --strictPort
```

Mở `http://localhost:5173`; dùng cùng hostname với `CINEMA_FRONTEND_ORIGIN`. Khởi động lại Vite sau khi đổi `.env.local`. Dùng script npm để launcher xử lý đường dẫn Windows có ký tự `#`.

### 5. Tài khoản và dữ liệu ban đầu

- Không có mật khẩu demo hoặc tài khoản `admin/admin` mặc định trong migration.
- Tạo khách hàng qua đăng ký OTP sau khi cấu hình Brevo, hoặc đăng nhập Google sau khi cấu hình OIDC.
- Cấp vai trò quản trị lần đầu cần quy trình quản trị database được ủy quyền; repo chưa cung cấp script khởi tạo Admin. API đăng ký chỉ tạo `CUSTOMER`, không có tự nâng quyền.
- Có tài khoản quản trị thì tạo/công bố phim với poster, tạo suất tương lai và mở bán để khách đặt vé. Không cần import schema reference.
- Dữ liệu demo frontend không tự ghi vào SQL Server.

### 6. Dừng và chạy lại

Dừng backend/frontend bằng `Ctrl+C`. Từ root, dừng database nhưng giữ dữ liệu:

```powershell
docker compose stop
```

Chạy lại database bằng `docker compose up -d --wait --wait-timeout 240`, rồi chạy backend/frontend như trên. Named volume giữ dữ liệu SQL Server. Không dùng `down -v` để xử lý lỗi khởi động thông thường.

## Cấu hình tích hợp

Cấu hình các giá trị sau trong `.env` tại root, rồi khởi động lại backend. Dùng credential phát triển/sandbox. Mọi biến `VITE_*` có thể xuất hiện trong browser.

### Brevo — email OTP

| Biến | Ý nghĩa |
| --- | --- |
| `BREVO_API_KEY` | API key Brevo có quyền gửi email. |
| `BREVO_SENDER_EMAIL` | Địa chỉ gửi đã xác minh. |
| `BREVO_SENDER_NAME` | Tên hiển thị, ví dụ `Cinema`. |
| `CINEMA_OTP_HMAC_SECRET` | Secret ngẫu nhiên tối thiểu 32 byte, riêng với mật khẩu và khóa JWT. |

OTP dùng cho đăng ký và khôi phục mật khẩu. Không mặc định Brevo gửi mọi thông báo nghiệp vụ; inbox Cinema được lưu/cập nhật riêng.

### Google — OAuth2/OIDC

| Biến | Giá trị/ý nghĩa |
| --- | --- |
| `CINEMA_GOOGLE_ENABLED` | `true` để bật. |
| `CINEMA_GOOGLE_CLIENT_ID` | Client ID loại Web application. |
| `CINEMA_GOOGLE_CLIENT_SECRET` | Client secret, chỉ phía backend. |
| `CINEMA_GOOGLE_BACKEND_ORIGIN` | Local: `http://localhost:8080`. |

Đăng ký redirect URI khớp chính xác trong Google Console: `http://localhost:8080/login/oauth2/code/google`. Backend xử lý callback, frontend hoàn tất flow Cinema. Thay origin thì cập nhật đồng bộ cấu hình/callback; không đặt Google client secret vào frontend.

### VNPay — thanh toán sandbox và hoàn tiền

| Biến | Ý nghĩa |
| --- | --- |
| `CINEMA_VNPAY_MODE` | `off` hoặc `sandbox`; chưa hỗ trợ production mode. |
| `CINEMA_VNPAY_TMN_CODE` | Mã merchant sandbox thực tế được cấp. |
| `CINEMA_VNPAY_HASH_SECRET` | Khóa ký sandbox, chỉ phía backend. |
| `CINEMA_VNPAY_PAY_URL` | Mẫu: `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html`. |
| `CINEMA_VNPAY_QUERY_URL` | Mẫu: `https://sandbox.vnpayment.vn/merchant_webapi/api/transaction`. |
| `CINEMA_VNPAY_RETURN_URL` | Local: `http://localhost:5173/payment/vnpay/return`. |
| `CINEMA_VNPAY_QUERY_IP` | IP trong request đối soát theo môi trường. |
| `CINEMA_VNPAY_AUTO_PROCESSING_ENABLED` | Bật/tắt worker query thanh toán và worker hoàn khi dùng chế độ provider. |
| `CINEMA_VNPAY_REFUND_ENABLED` | `false`: xác nhận thủ công; `true`: nhánh hoàn qua VNPay. |

IPN backend: `GET /api/payments/vnpay/ipn`. Thử IPN từ VNPay cần địa chỉ backend HTTPS provider truy cập được và cấu hình merchant phù hợp. Return URL frontend không thay IPN. Reverse proxy/tunnel cần cấu hình riêng; không suy ra đã có từ URL local.

Mẫu `.env.example` chủ động tắt worker tự động. Nếu bỏ `CINEMA_VNPAY_AUTO_PROCESSING_ENABLED`, adapter backend có default `true` khi VNPay bật; nên đặt rõ giá trị. Query/refund còn phụ thuộc quyền provider cấp.

Mặc định giữ `CINEMA_VNPAY_REFUND_ENABLED=false` và `VITE_CINEMA_VNPAY_REFUND_ACTIONS_ENABLED=false`. Chỉ bật nút VNPay frontend khi backend chuyển sang chế độ tương ứng. Xác nhận thủ công ghi nhận khoản đã hoàn, không gọi API chuyển tiền.

## Đường dẫn và API

### Giao diện

| Đường dẫn | Nội dung |
| --- | --- |
| `/`, `/movies/:movieId`, `/showtimes` | Trang chủ, phim và lịch chiếu. |
| `/login`, `/register`, `/forgot-password`, `/reset-password` | Đăng nhập, đăng ký, khôi phục mật khẩu. |
| `/booking?showtimeId=...` | Giữ ghế, chọn món và thanh toán. |
| `/orders`, `/orders/:orderId` | Danh sách/chi tiết đơn và vé điện tử. |
| `/account`, `/notifications` | Hồ sơ, bảo mật, thông báo. |
| `/news`, `/news/:articleId`, `/info/:slug` | Tin tức và thông tin rạp. |
| `/admin` | Tổng quan và menu các phân hệ quản trị. |

### Nhóm API chính

| Tiền tố/endpoint | Trách nhiệm |
| --- | --- |
| `/api/auth/**` | Xác thực, OTP, phiên, Google, bảo mật tài khoản. |
| `/api/movies`, `/api/showtimes`, `/api/news` | Tra cứu công khai theo endpoint được cho phép. |
| `/api/seat-holds/**` | Snapshot, giữ/đổi/bỏ giữ ghế và chọn món. |
| `/api/payments/vnpay/{booking}` | Khởi tạo thanh toán của chủ đơn. |
| `/api/payments/vnpay/ipn` | Tiếp nhận kết quả có chữ ký VNPay. |
| `/api/orders/**`, `/api/notifications/**` | Đơn/vé và inbox người dùng. |
| `/api/admin/**` | Tài khoản, bán vé, nội dung, giao dịch, báo cáo và audit của Admin. |
| `/actuator/health` | Sức khỏe local, không công khai chi tiết. |

Method, request và response chuẩn nằm tại [các controller](backend/src/main/java/com/ngtoan/cinema/api/controller). GET công khai không có nghĩa mọi method cùng tiền tố đều public. API riêng kiểm tra JWT/quyền; thao tác thay đổi dùng CSRF và version/generation/idempotency tùy use case. Không giả định Swagger UI mở công khai chỉ vì POM có Springdoc.

## Kiểm thử và CI

### Backend

Compile riêng từ root, không cần khởi động ứng dụng:

```powershell
Push-Location backend
try { .\mvnw.cmd clean compile } finally { Pop-Location }
```

Với SQL Server Docker healthy, chạy test bằng script từ root:

```powershell
.\scripts\Test-Backend.ps1 -ReportDirectory "$env:USERPROFILE\Cinema-test-results"
```

Script nạp môi trường, bootstrap **`QuanLiCinemaMappingTest` riêng**, thiết lập JDBC URL test và chạy Maven `clean verify`. Không trỏ test vào `QuanLiCinema`. Suite tích hợp có cơ chế từ chối JDBC URL sai database test; kết quả lưu ngoài repo.

Bộ test bao gồm mapping/schema, đăng ký/phiên, Google, hồ sơ, quản trị, lịch/phòng/giữ ghế, giao dịch, nội dung, thông báo, audit và báo cáo. Test provider giả tại ranh giới tích hợp không thay xác minh Google/Brevo/VNPay thật. Compile hoặc test mapping riêng không chứng minh chống đặt trùng/an toàn tiền.

### Frontend

Trong `frontend/`:

```powershell
npm ci
npm run lint
npm run build
npx playwright install chromium
npm test
```

`build` gồm `tsc -b`. `npm test` chạy `tests/*.test.mjs` tuần tự; có suite khởi động Vite và dùng Chromium với API fixture. Script `*-live.mjs` tách riêng, không mặc nhiên chạy trong `npm test`, có thể cần dữ liệu chuyên biệt; không chạy tùy tiện vào dữ liệu ứng dụng.

`npm run preview` xem bản build local, không phải server production. BrowserRouter cần fallback về `index.html` khi host trên web server.

### GitHub Actions

[Workflow CI](.github/workflows/ci.yml) khai báo hai job trên Ubuntu:

- **Backend:** Java 21, SQL Server 2025 cô lập, bootstrap test, Maven verify và kiểm tra suite bắt buộc. Dọn container thuộc job sau khi chạy.
- **Frontend:** Node 24, `npm ci` → lint → build → cài Chromium → `npm test`.

Trigger: push `main`, PR vào `main` hoặc `feature/cancellation-refunds`, và chạy thủ công. Workflow giới hạn quyền đọc, có timeout/concurrency và upload XML test đã lọc credential/log nhạy cảm, lưu 7 ngày.

PASS/FAIL phải xem run tương ứng trên GitHub. README không gắn badge hoặc số test cố định chưa xác minh lại. CI hiện không có bước publish/deploy production.

## Xử lý sự cố

| Hiện tượng | Kiểm tra |
| --- | --- |
| Backend lỗi khóa RSA | Đã chạy `New-AuthKeys.ps1`, đường dẫn tuyệt đối đúng, cặp PEM khớp và được user backend đọc. |
| Upload chưa cấu hình | `CINEMA_MOVIE_STORAGE_ROOT` ngoài repo, đường dẫn thực không qua symlink/junction không được phép, có quyền ghi. |
| Database không kết nối | Docker healthy, cổng `14330`, đã bootstrap, JDK đúng và chạy backend qua script nạp `.env`. |
| Login lỗi sau đổi `.env` | File không tự đổi mật khẩu SQL login đã tồn tại; đồng bộ theo quy trình quản trị, không xóa volume để thử lại. |
| CORS/cookie/refresh lỗi | Đúng `localhost:5173` và `CINEMA_FRONTEND_ORIGIN`; không trộn `localhost`/`127.0.0.1`. Cờ cookie HTTP chỉ dành local. |
| Vite sang cổng khác | Dùng `--port 5173 --strictPort` hoặc cập nhật đồng bộ origin; không bỏ qua lỗi cổng đang dùng. |
| Admin báo API chưa kết nối | Kiểm tra cờ nguồn theo hướng dẫn, giữ cờ shell `ADMIN_DATA_SOURCE=mock`. |
| Không thấy phim/suất | Database mới chưa có phim/lịch; phim phải công bố, suất tương lai mở bán. Demo không tự seed vào DB. |
| OTP không đến | Brevo sender/API key, HMAC secret, cooldown; không lấy OTP từ log hoặc bỏ xác minh. |
| Google callback lỗi | Client ID/secret, redirect URI đúng tuyệt đối, origin backend/frontend. |
| Về từ VNPay nhưng đơn đang kiểm tra | Return không phải bằng chứng thu tiền; kiểm IPN/query, quyền provider, cờ worker. Không sửa DB thành thành công. |
| Test không có kết quả | Script yêu cầu thư mục ngoài repo, browser test cần Chromium. Xem lỗi lệnh, không suy ra PASS từ file cũ. |

Không chia sẻ `.env`, private key, raw environment hoặc output Compose đã nội suy credential. Local dùng `trustServerCertificate=true` và HTTP theo cấu hình phát triển; triển khai cần TLS, cookie an toàn và quản lý secret riêng.

## Giới hạn và hướng phát triển

- Hoàn tiền mặc định ghi nhận thủ công; nhánh query/refund VNPay cần quyền và cấu hình provider phù hợp.
- Chưa có check-in vào rạp hoặc tải vé riêng ở giao diện API hiện hành.
- Chưa có vai trò nhân viên quầy/soát vé/kho, bán vé tại quầy, chuỗi rạp, tồn kho chi tiết, thành viên hoặc khuyến mãi.
- Simple broker, một số flow/giới hạn trong bộ nhớ và khóa chung hiện phù hợp phạm vi một backend; mở rộng nhiều instance cần thiết kế thêm.
- Chưa có Dockerfile backend/frontend, CD hoặc cấu hình production đầy đủ. Cần hoàn thiện backup/restore, giám sát và kiểm thử tải trước vận hành thực tế.

## Tài liệu dự án

- [Tài liệu nền tảng — bản Word](docs/foundation/Cinema_Tong_Hop_Du_An.docx).
- [Tài liệu nền tảng — bản Markdown toàn văn](docs/foundation/Cinema_Tong_Hop_Du_An.md).
- [Quyết định thay đổi đã ghi nhận](docs/foundation/DECISIONS.md).
- [Migration hiện hành](backend/src/main/resources/db/migration).
- [Schema reference lịch sử](database/reference/cinema_schema_reference.sql).
- [Cấu hình backend mẫu](.env.example) · [Cấu hình frontend mẫu](frontend/.env.example).

Tài liệu nền tảng giữ nguyên mốc lịch sử. Khi có khác biệt, đối chiếu quyết định cập nhật với source/migration; ví dụ dọn phòng đã chuyển sang 30 phút và hoàn tiền mặc định xác nhận thủ công. README mô tả triển khai trong repo, không thay bằng chứng chạy test hay xác minh tích hợp tại môi trường cụ thể.
