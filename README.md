# Cinema

Cinema là đồ án môn học cá nhân về hệ thống đặt vé xem phim online cho **một rạp**. Mục tiêu là xây dựng nghiệp vụ đặt vé thực tế và thực hành phát triển phần mềm, kiểm thử, CI/CD, triển khai và vận hành.

Khách hàng dự kiến có thể xem phim/suất chiếu, đặt vé và bắp/nước, thanh toán, nhận vé và quản lý lịch sử. Quản trị viên dự kiến quản lý nội dung, phòng/ghế/suất chiếu, giao dịch và báo cáo.

## Phạm vi dự kiến

- Tài khoản email/password, Google login; OTP xác minh email/khôi phục mật khẩu qua Brevo.
- Phim, thể loại, tin tức và đánh giá phim.
- Phòng, ghế, loại ghế, suất chiếu và giá theo suất/loại ghế.
- Giữ ghế có thời hạn, đặt vé, bắp/nước đi kèm và vé QR.
- VNPay sandbox, hủy vé và hoàn tiền theo chính sách.
- Thông báo tài khoản qua WebSocket, lịch sử thông báo và báo cáo phân tích.

Bài toán trọng điểm là chống giữ/đặt trùng ghế, hết hạn giữ ghế, callback trùng, giao dịch thanh toán/hoàn tiền và dữ liệu nhất quán. Hiện các bài toán này **chưa được giải quyết ở tầng use case**. Fixture AVAILABLE → HELD → SOLD chỉ kiểm tra mapping và ràng buộc database, không phải chức năng đặt vé hoàn chỉnh.

## Trạng thái thực tế

| Thành phần | Trạng thái |
| --- | --- |
| Frontend | React/TypeScript/Vite scaffold; trang chủ, 404, Query provider và Axios client |
| Database local | SQL Server Express 2025 Docker, bootstrap database/login riêng |
| Schema | Flyway V1; reference giữ nguyên để đối chiếu |
| Model | 27 entity trong domain.entity, 21 enum trong domain.enums |
| Integration test | Spring context, persist/update/reload, schema contract trên SQL Server thật; fixture rollback |
| GitHub Actions | Workflow đã viết: backend verify + frontend lint/build trên Linux; chưa xác minh một lượt chạy trên GitHub |
| Use case/API | Chưa triển khai; application và api hiện là scaffold |
| JWT/Google/Brevo/VNPay/WebSocket/QR | Có dependency hoặc định hướng; chưa tích hợp nghiệp vụ |
| CD/production | Chưa có Dockerfile backend/frontend, publishing hoặc deploy |

## Công nghệ

Backend dùng Java 21, Spring Boot 4.1.1, Maven Wrapper, Spring Data JPA/Hibernate và SQL Server. POM đã có Lombok, MapStruct, Spring Security JWT/OAuth2, WebSocket, Flyway SQL Server, OpenAPI/Swagger, Actuator và Testcontainers. Dependency đã cài không đồng nghĩa chức năng xác thực, mapping DTO, realtime hay thanh toán đã hoàn thành.

Frontend dùng React/TypeScript/Vite, React Router, TanStack Query, Axios, React Hook Form/Zod, STOMP và Lucide. Các thư viện form/STOMP hiện được cài nhưng chưa có flow nghiệp vụ. Node.js là công cụ chạy/build frontend, **không phải backend thứ hai**. Docker chạy database; GitHub Actions thực hiện CI. Phiên bản được quản lý qua POM và package-lock.

## Kiến trúc và cấu trúc

Dự án phân lớp theo hướng Clean Architecture với **điều chỉnh thực dụng**: entity dùng chung cho model nghiệp vụ và JPA, nên domain có annotation JPA/Hibernate, không phải domain thuần framework.

- `domain/entity`, `domain/enums`, `domain/valueobject`: model chung, enum và vị trí value object khi có nhu cầu.
- `application/<nghiệp vụ>`: use case và interface/port.
- `infrastructure`: repository/adapter triển khai port và các tích hợp security/email/payment/websocket. Không đưa JpaRepository vào domain/application.
- `api/controller`, `request`, `response`: giao tiếp HTTP; controller sau này gọi application, không gọi JpaRepository trực tiếp.
- `shared`: thành phần thực sự dùng chung. Chưa tạo model/mapper thứ hai hoặc repository/controller rỗng.

```text
Cinema/
├── .github/workflows/ci.yml
├── backend/
│   ├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/
│   └── src/
│       ├── main/java/com/ngtoan/cinema/
│       │   ├── CinemaApplication.java
│       │   ├── domain/{entity,enums,valueobject}/
│       │   ├── application/{identity,catalog,screening,booking,payment,notification,reporting}/
│       │   ├── infrastructure/
│       │   │   ├── persistence/{repository,adapter}/
│       │   │   └── {security,email,payment,websocket}/
│       │   ├── api/{controller,request,response}/
│       │   └── shared/
│       ├── main/resources/{application.yaml,application-local.yaml}
│       ├── main/resources/db/migration/V1__cinema_schema.sql
│       └── test/java/com/ngtoan/cinema/
├── frontend/
│   ├── package.json, package-lock.json, .env.example, scripts/vite.mjs
│   └── src/{app,features,shared,assets,styles}/
├── compose.yaml, .env.example
├── scripts/                 # Local PowerShell và ci/ Python cho Linux
├── database/{reference,bootstrap,baseline,migrations,tests}/
└── docs/{requirements,diagrams,architecture,decisions}/
```

## Chạy local trên Windows

Cần JDK 21 (`JAVA_HOME` trỏ đúng JDK), PowerShell 7, Docker Desktop Linux containers/x86_64, Docker Compose, Node 24 và npm >=10. Frontend cũng chấp nhận Node 22.13+ trong nhánh 22 hoặc >=24 theo engines. Cấp Docker đủ RAM: Compose giới hạn SQL container 3 GiB, SQL memory limit 2 GiB và 2 CPU.

Các lệnh sau chạy từ **root repo**. Nếu PowerShell chặn script, chỉ áp dụng cho cửa sổ hiện tại:

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass
.\scripts\Initialize-LocalEnv.ps1
docker compose pull
docker compose up -d --wait --wait-timeout 240
.\scripts\Bootstrap-Database.ps1
.\scripts\Run-Backend.ps1
```

Initialize tạo `.env` bị gitignore với ba mật khẩu ngẫu nhiên độc lập; nếu đã có thì giữ nguyên. `.env.example` chỉ chứa mẫu. Spring Boot không tự đọc `.env`: Run-Backend nạp biến môi trường theo từng dòng, không dùng Invoke-Expression. Không chia sẻ `.env`, dump environment hoặc output Compose chứa credential. Mọi biến frontend `VITE_*` có thể xuất hiện trong browser; không đặt mật khẩu/khóa tích hợp ở đó.

Compose chạy SQL Server tại `127.0.0.1:14330`, không chiếm cổng Windows 1433. Bootstrap tạo `QuanLiCinema` nếu chưa tồn tại, compatibility 170, login migration/app riêng; **Flyway mới tạo/cập nhật schema**, JPA đọc/ghi dữ liệu và validate mapping. Không import reference thủ công rồi chạy V1 lần nữa, không bật baseline-on-migrate. Không đổi `.env` password sau khi có login/volume mà chưa đồng bộ credential SQL theo quy trình quản trị.

Ứng dụng dùng `cinema_app` có quyền đọc/ghi; Flyway dùng `cinema_migration` có quyền DDL, không dùng sa chạy backend. Profile local dùng `encrypt=true;trustServerCertificate=true` cho chứng chỉ phát triển. Backend đặt `ddl-auto=validate`, `open-in-view=false`, JVM/JDBC UTC, giữ tên bảng/cột theo schema. Timestamp và computed column do database sinh; sau flush cần refresh/reload. Production cần cấu hình TLS và secret riêng.

Backend mặc định tại `http://localhost:8080`; `/actuator/health` cho phép kiểm tra trạng thái, không public toàn bộ actuator. Endpoint khác vẫn yêu cầu xác thực; chưa có flow login/JWT/Google.

Frontend chạy ở **cửa sổ PowerShell khác**, từ root:

```powershell
cd frontend
npm ci
Copy-Item .env.example .env.local
npm run dev
```

Mở URL Vite in ra, mặc định `http://localhost:5173`. Axios đọc `VITE_API_BASE_URL`, mẫu `http://localhost:8080`; hiện chưa gửi request nghiệp vụ. Trên Windows có đường dẫn chứa `#`, npm scripts dùng junction tạm để Vite nạp source/client đúng. Trên Linux launcher chạy ở root frontend bình thường, không tạo junction. Hosting SPA sau này cần fallback về index.html cho BrowserRouter.

## Kiểm tra local

Compile riêng, từ **backend/**:

```powershell
.\mvnw.cmd clean compile
```

Compile không xác nhận database/runtime sẵn sàng. Integration test cần SQL Server Docker healthy. Từ **root**, chọn thư mục kết quả bên ngoài repo:

```powershell
.\scripts\Test-Backend.ps1 -ReportDirectory "$env:USERPROFILE\Cinema-test-results"
git diff --check
```

Script chạy Maven clean verify tuần tự trên `QuanLiCinemaMappingTest` riêng; không H2 và không làm bẩn database ứng dụng. Nó kiểm tra tổng test > 0 và đủ suite Spring context/persistence/schema contract, không cố định số test. Failure/error/skipped hoặc thiếu suite làm lệnh thất bại. Nội dung kiểm tra gồm JPA scan 27 entity, Hibernate validate, Unicode/UUID/hash/decimal/enum, timestamp/trigger/computed, FK ghép/vòng và AuthSession. Các kết quả test lưu ngoài repo.

Lint/build frontend, từ **frontend/**:

```powershell
npm run lint
npm run build
```

Build đã chạy `tsc -b`; không cần script typecheck riêng. Có thể xem bản build local bằng `npm run preview`.

SSMS: server `localhost,14330`, SQL Server Authentication, chọn `QuanLiCinema`; dùng login phù hợp và mật khẩu từ `.env` trên máy. Encrypt + Trust server certificate chỉ cho local. `sa` chỉ dành cho bootstrap/quản trị container.

Dừng backend/frontend bằng Ctrl+C. Từ **root**, dừng database nhưng giữ dữ liệu:

```powershell
docker compose stop
docker compose up -d --wait
```

Named volume giữ `/var/opt/mssql`; không dùng `docker compose down -v` hoặc xóa volume/database. SQL Server Windows và Logistics nằm ngoài môi trường Cinema.

## GitHub Actions CI

Workflow chạy khi push vào `main`, pull request vào `main` và khi chọn Run workflow trong tab **Actions**. Hai job Linux độc lập:

- **Backend:** JDK 21, cache Maven, Maven Wrapper clean verify; một container SQL Server 2025 Express được pin digest, credential tạm sinh/mask trong job, cổng Docker thực tế được đọc động. Chờ truy vấn SELECT 1 có deadline rồi dùng bootstrap chung tạo database/login test. Flyway và Hibernate validate chạy qua cùng bộ integration test local; không cần GitHub secrets hoặc `.env` local. Container được dọn khi hoàn tất/thất bại.
- **Frontend:** Node 24, cache npm theo package-lock, npm ci → lint → build. Không cache database hoặc node_modules.

Workflow dùng pull_request, quyền contents: read, timeout, concurrency hủy lượt cũ và action pin SHA. Artifact test được upload cả khi job lỗi, lưu 7 ngày; chỉ XML đã loại system properties/stdout/stderr và redact credential, không upload `.env`/raw environment. Xem log từng job và tải artifact trong trang run.

Workflow chưa được xác minh trên GitHub khi chưa commit/push; không có badge tuyên bố CI xanh. Các kết quả kiểm chứng local/Linux được bàn giao riêng ngoài repo. Sau khi đưa thay đổi lên GitHub, cần kiểm tra một run push/PR thực tế và đặt required checks khi CI đã ổn định.

## Roadmap

1. Xác minh workflow trên GitHub, sau đó triển khai use case/port/repository/API từng nghiệp vụ và mở rộng test.
2. Tích hợp auth/email OTP, nội dung/lịch chiếu, giữ ghế/đặt vé, VNPay sandbox/hoàn tiền, QR, thông báo và báo cáo; kiểm thử cạnh tranh và idempotency ở tầng use case.
3. Hoàn thiện UI và nối API thật.
4. Container hóa backend/frontend, cấu hình production/TLS/secret, backup/restore, quan sát và CD; chưa deploy/publish registry trong bước hiện tại.
