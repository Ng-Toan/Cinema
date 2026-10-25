<!-- Bản trích toàn văn từ Cinema_Tong_Hop_Du_An.docx; không phải bản tóm tắt. -->
<!-- Nguồn: phiên bản 1.0, ngày 21/10/2026. SHA-256 DOCX: 853857cf49cc82bbe1ad6fce5868d8bfd50efb140ec317205bf25552cc904598 -->
<!-- Nếu khác biệt do trích xuất, đọc bản Word gốc; không tự sửa nghiệp vụ theo bản trích. -->

# Hệ thống đặt vé xem phim online Cinema

Tổng hợp nghiệp vụ công nghệ luồng xử lý và kế hoạch kiểm thử

Phiên bản 1.0 • Ngày tổng hợp 21 tháng 10 năm 2026

Tài liệu dành cho người thực hiện đồ án cá nhân và phục vụ giải thích thiết kế với giảng viên. Nội dung tập hợp các quyết định trong quá trình phân tích, schema SQL đã cung cấp và báo cáo triển khai của Codex. Mục tiêu là hiểu dự án cần làm gì, từng công nghệ phục vụ việc gì và cần chứng minh tính đúng bằng những kiểm thử nào.

### Cách đọc trạng thái

| Ký hiệu | Ý nghĩa |
| --- | --- |
| Đã có | Được mô tả trong báo cáo triển khai; không đồng nghĩa mọi dòng source đã được kiểm tra độc lập trong tài liệu này. |
| Đã chốt thiết kế | Quy tắc đã thống nhất để triển khai; chưa được xem là chức năng hoạt động. |
| Đề xuất cần xác nhận | Chi tiết triển khai hoặc tham số chưa có quyết định đầy đủ; cần chốt trước khi code. |


Kết luận hiện tại: môi trường SQL Server Docker, Flyway, 27 entity và CI đã có nền tảng. Chức năng tài khoản, quản trị nội dung, đặt vé, thanh toán và hoàn tiền chưa được xác nhận triển khai. Các kiểm thử mapping không chứng minh hệ thống đã chống đặt trùng ghế hoặc xử lý thanh toán an toàn ở tầng use case.

### Phạm vi bằng chứng

Báo cáo đơn giản hóa ngày 18 tháng 10 ghi nhận 11 test đạt và CI backend/frontend xanh trên commit c32fb45, PR số 1 chưa merge tại thời điểm báo cáo. Tài liệu không khẳng định trạng thái hiện thời của PR. Ảnh thiết lập GitHub ngày 21 tháng 10 cho thấy hạn chế thực thi bảo vệ nhánh trên repo private với gói đang dùng.


## 1 Mục tiêu và phạm vi dự án

Cinema là website đặt vé trực tuyến cho một rạp có nhiều phòng chiếu. Đây là đồ án môn học cá nhân với thời gian mục tiêu một tháng. Sản phẩm cần thể hiện nghiệp vụ gần thực tế và cách phát triển có kiểm thử, quản lý thay đổi database, tích hợp liên tục và vận hành.

| Vai trò | Khả năng dự kiến |
| --- | --- |
| Khách chưa đăng nhập | Xem phim công khai, thông tin suất chiếu, giá, sơ đồ ghế và tin tức; đăng ký hoặc đăng nhập. |
| Khách hàng | Giữ ghế và đặt vé, thêm bắp/nước, thanh toán sandbox, xem vé và lịch sử, hủy theo chính sách, nhận thông báo, đánh giá phim đủ điều kiện. |
| Quản trị viên | Quản lý tài khoản theo quyền, phim, thể loại, phòng, ghế, suất chiếu, giá, món ăn, tin tức, kiểm duyệt đánh giá, xem giao dịch và báo cáo. |


### Các nhóm chức năng đã chốt

- Tài khoản email và mật khẩu; xác minh và khôi phục mật khẩu qua OTP Brevo; Google login; JWT và refresh token.

- Phim và thể loại, tin tức, đánh giá phim; lịch chiếu và giá theo suất cộng loại ghế.

- Giữ ghế có hạn, đặt vé 1 đến 8 ghế, bắp/nước đi cùng đơn, vé QR để khách xem hoặc tải.

- VNPay sandbox, đối soát giao dịch, hủy toàn đơn và hoàn tiền tự động theo chính sách; thông báo tài khoản bằng WebSocket và có lịch sử.

- Báo cáo phân tích; triển khai server và vận hành ở giai đoạn sau.

### Ngoài phạm vi hoặc không ưu tiên

Không bán vé tại quầy, không thiết kế quy trình quét vé tại cửa. Không quản lý nguyên liệu hoặc tồn kho chi tiết cho bắp/nước. Không hoàn tiền từng ghế, không đổi vé hoặc hủy một phần. Luồng rạp chủ động hủy suất đã bán và hoàn tiền hàng loạt không thuộc phạm vi đã chốt. Không mở rộng thành chuỗi nhiều rạp trong bản hiện tại.

Chất lượng nghiệp vụ cần bám thực tế, nhưng tài liệu này không thay cho hồ sơ khảo sát website. Cần lưu nguồn tham khảo và ngày khảo sát khi viết báo cáo môn học; không gán các chính sách thiết kế của Cinema thành chính sách chính thức của một thương hiệu rạp.


## 2 Quy tắc nghiệp vụ nền tảng

| Nội dung | Quy tắc thiết kế đã chốt |
| --- | --- |
| Giữ ghế | Một yêu cầu chọn từ 1 đến 8 ghế; giữ toàn bộ hoặc không giữ ghế nào. |
| Hạn giữ | Hết hạn tại thời điểm sớm hơn giữa lúc giữ cộng 5 phút và giờ chiếu trừ 15 phút. |
| Đổi hoặc tải lại | Không gia hạn bằng reload hoặc thay lựa chọn ghế; thao tác đổi phải nguyên tử và giữ hạn cũ. |
| Đóng bán | Dừng bán từ 15 phút trước khi suất bắt đầu; không tạo hold có hạn không còn hợp lệ. |
| Giá | Theo suất và loại ghế; tên/giá tại lúc đặt được snapshot vào dòng đơn. |
| Hủy đơn | Khách chỉ hủy toàn bộ booking đã xác nhận, còn ít nhất 60 phút trước giờ chiếu. |
| Hoàn tiền | Hoàn toàn bộ tiền vé và bắp/nước thuộc đơn đủ điều kiện; không hoàn từng phần. |
| Lịch phòng | Không trùng khoảng sử dụng phòng; dành 15 phút dọn phòng sau khi phim kết thúc. |
| Đánh giá | Một khách một đánh giá trên một phim; có vé hợp lệ từ đơn đã xác nhận không bị hủy và suất đã kết thúc. |
| Sửa suất | Không đổi phim/phòng/giờ khi đã có vé thanh toán. Hold hoặc giao dịch đang chờ/chưa rõ cần được xử lý trước thay đổi ảnh hưởng. |


### Các quy tắc phải được kiểm tra ở đúng thời điểm

Giá và hạn giữ do backend quyết định, không tin tổng tiền hoặc đồng hồ trình duyệt. Điều kiện hủy phải kiểm tra lại trong transaction khi thực hiện, không chỉ khi hiển thị nút. Lịch phòng phải kiểm tra cả trường hợp hai quản trị viên tạo suất đồng thời.

Trong schema hiện có, Booking dùng trạng thái PENDING_PAYMENT, CONFIRMED, EXPIRED và CANCELLED. Không tự thêm trạng thái HOLDING chỉ vì giao diện có bước chọn ghế; giai đoạn giữ đang được biểu diễn bằng hạn giữ và thế hệ giữ trong booking.

### Chi tiết còn phải chốt trước triển khai

Thời hạn OTP, khoảng cách gửi lại, số lần nhập sai, giới hạn gửi; độ dài access/refresh token; quy tắc mật khẩu; chiến lược hai tab đồng thời refresh; định dạng API lỗi và chính sách lưu dữ liệu. Không có giá trị cụ thể trong tài liệu này được xem là đã cấu hình nếu chưa có bằng chứng.


## 3 Kiến trúc và trách nhiệm các lớp

Dự án dùng một backend Maven, tổ chức theo lớp và dùng chung entity nghiệp vụ với entity JPA. Đây là thiết kế theo hướng Clean Architecture có điều chỉnh thực dụng: domain phụ thuộc annotation JPA/Hibernate, không phải domain hoàn toàn độc lập framework.

| Lớp hoặc thư mục | Trách nhiệm và ví dụ |
| --- | --- |
| domain/entity | 27 entity như Account, Booking, Movie; ánh xạ bảng bằng annotation; bổ sung hành vi khi triển khai nghiệp vụ. |
| domain/enums | 21 enum hiện hành như BookingStatus, AuthSessionStatus, AccountRole; giữ giá trị tương thích CHECK. |
| application | Use case và port cần cho nghiệp vụ. Ví dụ CancelBookingUseCase phối hợp kiểm tra chủ đơn, hủy và lưu; không đưa JpaRepository vào đây. |
| infrastructure/persistence | Spring Data repository và adapter triển khai port; thực hiện truy vấn, khóa, cập nhật có điều kiện và lưu SQL Server. |
| infrastructure khác | Bảo mật, gửi email, VNPay, WebSocket và tích hợp bên ngoài. |
| api | Controller, request/response DTO, validation giao tiếp; gọi application, không gọi JPA repository trực tiếp. |
| frontend | React hiển thị trạng thái và gọi API; không có quyền quyết định giá, quyền truy cập hoặc ghế đã bán. |


### Ví dụ một yêu cầu hủy đơn

Controller đọc yêu cầu và danh tính đã xác thực. Use case tải booking qua port, kiểm tra quyền sở hữu và thời gian, yêu cầu đối tượng chuyển trạng thái hợp lệ, tạo yêu cầu hoàn tiền và lưu trong transaction. Adapter ghi SQL Server. Worker xử lý giao tiếp hoàn tiền bên ngoài; kết quả được đối soát và thông báo sau commit.

Không tạo thêm một bộ BookingEntity riêng để sao chép Booking. MapStruct dùng khi chuyển dữ liệu giữa entity, DTO hoặc kết quả use case nếu cần. Không tạo interface/adapter rỗng cho toàn bộ bảng trước khi có use case thật.

### Giới hạn của entity hiện tại

Các FK chủ yếu được ánh xạ bằng trường ID scalar như accountId và showtimeId. Không có @ManyToOne không đồng nghĩa mất FK: database vẫn giữ các khóa. Truy vấn join cần được repository viết rõ. Entity không trả trực tiếp ra HTTP và không dùng @Data hoặc toString kéo thông tin nhạy cảm vào log.


## 4 Công nghệ và thư viện backend

Phiên bản dưới đây là phiên bản ghi nhận trong báo cáo đã cung cấp, không phải cam kết về bản mới nhất. Dependency có trong POM không đồng nghĩa chức năng tương ứng đã tích hợp.

| Công nghệ hoặc thư viện | Áp dụng vào đâu | Trạng thái |
| --- | --- | --- |
| Java 21 và Maven Wrapper | Ngôn ngữ, build và quản lý dependency nhất quán | Đã dùng |
| Spring Boot 4.1.1 và Web MVC | Khởi động ứng dụng, REST API, Tomcat | Nền đã chạy; API chờ |
| Spring Data JPA và Hibernate 7.4.5 | Repository, ORM, entity và transaction persistence | Mapping đã thử |
| Microsoft mssql-jdbc 13.4 | Kết nối Java tới SQL Server | Đã dùng |
| Flyway và flyway-sqlserver | Chạy migration SQL có phiên bản; lịch sử schema | Đã dùng |
| Lombok | Getter, constructor, builder/setter có chọn lọc | Đã dùng |
| MapStruct và Lombok binding | Sinh mapper lúc compile; DTO và model khi cần | Đã cài; chờ dùng |
| Security và OAuth2 Resource Server | Xác thực Bearer JWT, kiểm tra chữ ký và phân quyền | Dependency có; auth chờ |
| OAuth2 Client | Google login qua OAuth2/OIDC | Dependency có; chờ |
| JOSE và Nimbus trong stack Security | Đọc/xác minh và phát hành JWT bằng cấu hình phù hợp | Dự kiến; kiểm tra tree |
| Bean Validation | @NotBlank, @Email, @Size trên request | Đã cài; API chờ |
| WebSocket và STOMP | Ghế realtime và thông báo theo tài khoản | Đã cài; chờ |
| springdoc OpenAPI 3.1.1 | Tài liệu và thử REST API | Đã cài; chờ API |
| ZXing core và javase 3.5.4 | Sinh QR cho vé | Đã cài; chờ |
| Actuator | Health endpoint, nền giám sát | Health local đã thử |
| Spring Boot Test JUnit Mockito | Test context, mapping, schema và use case | Đã có test nền |


JPA là chuẩn ánh xạ object quan hệ; Hibernate là framework thực thi ORM. Spring Data JPA giúp tạo repository và suy ra một số truy vấn theo tên phương thức, ví dụ findByNormalizedEmail. Không thêm JJWT song song chỉ để xử lý JWT khi stack Security hiện có đã đáp ứng.

Các dependency Testcontainers và hai class khởi chạy thử đã được báo cáo gỡ bỏ trong đợt đơn giản hóa. Apache POI, MySQL driver, WebFlux/WebClient và Google API Client trong dự án phone-store cũ không tự động được coi là dependency của Cinema; chỉ bổ sung khi nhu cầu thực tế được xác nhận.


## 5 Frontend tích hợp ngoài và công cụ

| Thành phần | Ứng dụng cụ thể | Trạng thái |
| --- | --- | --- |
| React và TypeScript | Trang khách/admin, mô hình dữ liệu phía trình duyệt | Scaffold có |
| Vite và Node.js 24 | Chạy dev server, kiểm tra/build frontend; Node không phải backend thứ hai | Đã dùng |
| React Router | Điều hướng trang, home và 404 | Nền đã có |
| TanStack Query | Cache dữ liệu API, loading/error, đồng bộ dữ liệu server | Provider có; API chờ |
| Axios | HTTP client, access token và xử lý refresh có kiểm soát | Client nền; chờ auth |
| React Hook Form và Zod | Form, kiểm tra dữ liệu nhập phía client | Đã cài; chờ form |
| STOMP client | Kết nối WebSocket, subscribe ghế/thông báo | Đã cài; chờ |
| Lucide | Icon giao diện | Đã cài |
| ESLint Oxlint và tsc | Lint JavaScript/TypeScript, kiểm tra kiểu khi build | Đã chạy |
| Brevo | Gửi OTP email xác minh và đặt lại mật khẩu | Đã chọn; chưa tích hợp |
| Google OAuth2 OIDC | Đăng nhập tài khoản Google, nhận danh tính đã xác minh | Đã chọn; chưa tích hợp |
| VNPay sandbox | Tạo giao dịch, nhận IPN, truy vấn và yêu cầu hoàn tiền | Đã chọn; chưa tích hợp |
| Docker Desktop và Compose | SQL Server local, volume, healthcheck | Đã dùng |
| GitHub Actions | Backend SQL integration test; frontend lint/build | Đã có run đạt |
| SSMS Gaphor Git | Xem database, UML, quản lý phiên bản và PR | Đã sử dụng |


### Những điểm không được nhầm

Brevo, Google và VNPay cần tài khoản/cấu hình của nhà cung cấp. Bộ test CI không được phụ thuộc gửi email thật hoặc thực hiện giao dịch thật; dùng adapter giả ở ranh giới khi kiểm thử logic. Tích hợp sandbox phải được kiểm tra riêng.

Không có Redis, message broker, Redux, Tailwind hoặc nền tảng container orchestration nào được xem là bắt buộc trong thiết kế này. Xuất Excel bằng POI chỉ là khả năng cần lựa chọn nếu yêu cầu báo cáo đòi hỏi; không mặc định cài từ dự án cũ.

Vé QR hiện phục vụ khách xem/tải, chưa có chức năng kiểm soát cửa. QR nên chứa mã tra cứu khó đoán hoặc nội dung xác minh được; không đưa thông tin nhạy cảm không cần thiết vào QR.


## 6 Database và cơ chế migration

Database QuanLiCinema chạy trên SQL Server Express 2025 trong Docker, compatibility 170. Cổng Windows 127.0.0.1:14330 được chuyển tới 1433 trong container. Backend hiện chạy trên Windows, không nằm trong container. Volume giữ dữ liệu độc lập với vòng đời container.

| Nhóm | Bảng và vai trò chính |
| --- | --- |
| Danh tính | Account chứa tài khoản/quyền; OtpChallenge lưu thử thách OTP; AuthSession lưu từng thế hệ refresh token. |
| Nội dung | Movie, Genre, MovieGenre quản lý phim/thể loại; NewsArticle tin tức; Review đánh giá và kiểm duyệt. |
| Chiếu phim | Room, SeatType, Seat mô tả phòng/ghế; Showtime lịch; ShowtimePrice giá; ShowtimeSeat trạng thái mỗi ghế trong mỗi suất. |
| Đặt vé | Booking đơn và hạn giữ; BookingSeat lựa chọn ghế/snapshot; FoodProduct món; BookingFood dòng món; Ticket vé phát hành. |
| Tài chính | PaymentAttempt từng giao dịch; Refund yêu cầu hoàn tiền; RefundAttempt từng lần gửi/xử lý hoàn tiền. |
| Tin cậy và báo cáo | IdempotencyRequest chống lặp yêu cầu; ProcessedEvent chống xử lý lặp sự kiện; OutboxEvent hàng đợi sự kiện bền; Notification lịch sử; AuditRecord dấu vết thao tác. |


Schema xuất đã kiểm tra có 27 bảng, 27 PK, 31 UNIQUE constraint, 4 unique filtered index và tổng 19 index khai báo riêng; 34 FK, 60 CHECK, 27 trigger. Các con số là mốc V1, không phải quy định bất biến cho mọi migration sau này. Chưa có procedure/function nghiệp vụ tự tạo trong bản xuất này.

### Ba file SQL có ba mục đích

- database/bootstrap/create-database.sql tạo database, login, user, quyền và options; không tạo bảng nghiệp vụ.

- database/reference/cinema_schema_reference.sql là bản xuất gốc V1 để lưu và đối chiếu; sau đơn giản hóa test không còn phải đọc nó.

- backend/src/main/resources/db/migration/V1__cinema_schema.sql là migration schema được Flyway thực thi. Thay đổi tiếp theo thêm V2, V3; không sửa V1 đã áp dụng.

Flyway được Maven đưa vào backend. Khi Spring Boot khởi động, Flyway kết nối SQL Server, đọc flyway_schema_history và chạy migration còn thiếu. Không cần Flyway Docker image trong cấu hình hiện tại. Chỉ bật SQL Server container không tự chạy migration của backend.


## 7 Mapping dữ liệu và toàn vẹn

### Ai bảo đảm điều gì

PK, UNIQUE, FK và CHECK bảo vệ tính hợp lệ trong phạm vi database. Use case và transaction bảo vệ quy trình nhiều bước. Không có một annotation hoặc trigger timestamp nào tự giải quyết toàn bộ chống đặt trùng, hoàn tiền đúng số tiền hay điều kiện đánh giá.

| Cơ chế | Cách áp dụng và điều phải kiểm tra |
| --- | --- |
| ID và quan hệ | Mỗi bảng có bigint IDENTITY đơn. FK ghép kiểm tra cùng suất, cùng phòng và đúng chủ giữ; không đổi thành PK ghép cho dễ viết ORM. |
| FK vòng | ShowtimeSeat giữ con trỏ tới booking/booking seat. Phải tạo dữ liệu và cập nhật con trỏ đúng thứ tự trong transaction. |
| Snapshot | Giá/tên vé và món được lưu trong dòng đơn; cập nhật danh mục sau này không làm đổi lịch sử đơn. |
| Thời gian | LocalDateTime và datetime2(3) theo quy ước UTC; hiển thị giờ Việt Nam ở giao diện. Không lấy đồng hồ client làm nguồn quyết định. |
| Timestamp | CreatedAt do default sinh, bất biến; UpdatedAt do trigger cập nhật. ORM không insert/update các cột này. |
| Computed | BookingFood.LineAmount là decimal(29,2); Showtime.SalesCloseAt do SQL tính. ORM chỉ đọc. |
| Kiểu SQL | BigDecimal cho tiền, UUID cho uniqueidentifier, byte[] cho hash; nvarchar/varchar/char và độ dài phải đúng. |
| Nạp lại giá trị | flush gửi SQL, refresh hoặc clear/find đọc lại giá trị database sinh; timestamp có thể chưa có ngay trong object vừa persist. |


### Cấu hình phải hiểu trước khi bỏ

ddl-auto=validate kiểm tra mapping lúc khởi động, không tự tạo/sửa bảng. Naming strategy giữ đúng tên PascalCase. Các SET option cho phiên app, migration và bootstrap có thể lặp vì đó là các kết nối khác nhau. UTC/direct JDBC và đường lấy generated keys đã có kiểm thử nền; thay đổi phải chạy round-trip thật.

### Trigger và index không phải mục tiêu số lượng

27 trigger hiện tại chủ yếu quản lý timestamp. Tài liệu ghi nhận hiện trạng, không khẳng định tất cả đều tối ưu. Không thêm trigger nghiệp vụ hoặc index chỉ vì có thể viết. Mọi đề xuất mới phải chỉ ra invariant hoặc truy vấn cần phục vụ, chi phí ghi và kiểm thử. Nếu giảm trigger, cần kế hoạch migration và cơ chế timestamp thay thế; không xóa tùy tiện từ V1.


## 8 Luồng tài khoản và phiên đăng nhập

Các luồng dưới đây là thiết kế cần triển khai, chưa phải chức năng đã hoạt động. Ba bảng chính là Account, OtpChallenge và AuthSession.

### Đăng ký và xác minh email

Nhận email/mật khẩu và dữ liệu hồ sơ → chuẩn hóa email, validate → kiểm tra trùng bằng cả logic và UNIQUE → hash mật khẩu → tạo tài khoản chờ xác minh → tạo OTP có mục đích VERIFY_EMAIL, hạn và hash → gửi qua Brevo. Khi nhập OTP, kiểm tra đúng tài khoản/mục đích, trạng thái, hạn và số lần sai; tiêu thụ OTP một lần rồi kích hoạt tài khoản trong transaction.

Không gửi email trong lúc giữ khóa database kéo dài. Cần chọn cách xử lý lỗi gửi: retry qua hàng đợi/outbox hoặc gửi sau commit và cho phép yêu cầu gửi lại. Chính sách resend phải làm rõ OTP cũ còn hiệu lực hay bị vô hiệu.

### Đăng nhập và refresh token

Kiểm tra mật khẩu, trạng thái và email đã xác minh → phát access JWT ngắn hạn → sinh refresh token ngẫu nhiên, chỉ lưu hash SHA-256 vào AuthSession → trả refresh token bằng cookie HttpOnly. Cookie Secure dùng khi có HTTPS; cấu hình local cần tách rõ. Backend kiểm tra chữ ký, expiry, issuer/audience theo cấu hình và quyền của JWT.

Mỗi lần refresh: kiểm tra hash, hạn, tài khoản và trạng thái ACTIVE → đánh dấu bản cũ USED → tạo bản con ACTIVE cùng TokenFamilyID trong một transaction. Dùng lại token USED được coi là dấu hiệu replay và cần thu hồi family theo chính sách. UNIQUE chỉ cho một ACTIVE/family và một con/parent; ứng dụng vẫn phải xử lý race và xung đột an toàn.

### Đăng xuất và đổi mật khẩu

Đăng xuất thu hồi family và xóa cookie. Đặt lại mật khẩu dùng OTP RESET_PASSWORD, không dùng lẫn OTP xác minh. Sau reset nên thu hồi các phiên refresh liên quan; quyết định access JWT cũ bị vô hiệu ngay hay sống tới hết hạn phải được chốt. Frontend không dùng localStorage làm kho refresh token.

### Google login

Backend thực hiện flow OAuth2/OIDC phù hợp và xác minh danh tính Google, sau đó ánh xạ Google subject với tài khoản nội bộ. Không tự gộp tài khoản chỉ vì client gửi cùng email; chính sách liên kết email đã xác minh và tài khoản mật khẩu cần thiết kế rõ. Role ADMIN không lấy từ request đăng ký hoặc thông tin do client tự khai.


## 9 Luồng lịch chiếu giữ ghế và đặt vé

### Tạo suất và giá

Admin chọn phim, phòng và giờ bắt đầu → tính/kiểm tra kết thúc và 15 phút dọn → kiểm tra lịch phòng không chồng lấn → tạo suất, giá từng loại ghế và trạng thái ghế theo suất trong transaction. Chặn chỉnh sửa ảnh hưởng khi có giao dịch/vé/hold theo chính sách. Quy tắc overlap cần chịu được hai yêu cầu admin đồng thời.

### Xem và giữ ghế

Khách tải sơ đồ ghế và giá → gửi danh sách ghế cùng mã idempotency → backend kiểm tra quyền, suất còn mở bán, từ 1 đến 8 ghế và đúng suất → bắt đầu transaction → khóa hoặc cập nhật có điều kiện tập ghế theo thứ tự ổn định → tạo Booking/BookingSeat và gắn chủ giữ → commit toàn bộ → phát cập nhật ghế sau commit.

Chỉ phản hồi thành công nếu tất cả ghế giữ được. Nếu một ghế đã bán/bị chặn/đang được giữ hợp lệ bởi khách khác, rollback toàn bộ. Có thể dùng conditional UPDATE và kiểm tra số hàng, hoặc locking phù hợp SQL Server; phương án cuối phải được kiểm thử đồng thời. WebSocket chỉ phản ánh trạng thái, không phải nguồn chống tranh chấp.

### Hạn giữ và thay lựa chọn

Deadline bằng min(thời điểm giữ cộng 5 phút, giờ chiếu trừ 15 phút). Backend không gia hạn khi reload hoặc đổi ghế. HoldGeneration phân biệt thế hệ giữ, tránh request/worker cũ tác động lên lựa chọn mới. FK kiểm tra tức thời nên đổi ghế phải gỡ các con trỏ liên quan rồi cập nhật trong cùng transaction; rollback phục hồi trạng thái cũ nếu thất bại.

Khi đã có payment PENDING/UNKNOWN, không cho sửa lựa chọn tùy tiện. Hết hạn phải kiểm tra lại trạng thái và generation trước giải phóng. Worker dọn hạn phục vụ thu hồi tài nguyên; API vẫn tự kiểm tra expiry, không phụ thuộc worker chạy đúng từng giây.

### Bắp nước và tổng tiền

Khách chọn sản phẩm còn bán; backend lấy giá và tên từ database, lưu snapshot và tính tổng. Không tin đơn giá/tổng từ frontend. Cần chốt thời điểm khóa snapshot và thay đổi món trước thanh toán; khi giao dịch đã khởi tạo, số tiền của giao dịch phải nhất quán với đơn.


## 10 Thanh toán đối soát và phát hành vé

### Khởi tạo thanh toán

Backend kiểm tra chủ booking, trạng thái, deadline và tổng tiền → tạo PaymentAttempt với MerchantReference duy nhất → tạo URL VNPay sandbox có chữ ký → trả URL cho trình duyệt. Không xác nhận đơn chỉ vì khách quay về trang thành công.

### Nhận kết quả từ nhà cung cấp

Endpoint IPN xác minh chữ ký và thông tin merchant/reference, số tiền, tiền tệ và trạng thái theo tài liệu VNPay → chống xử lý lặp bằng ProcessedEvent và điều kiện trạng thái → khóa/cập nhật payment và booking liên quan trong transaction. Return URL chủ yếu phục vụ giao diện; trạng thái hiển thị phải lấy lại từ backend.

### Thanh toán thành công trong hạn

Nếu payment hợp lệ và booking vẫn được phép xác nhận, chuyển payment SUCCEEDED, booking CONFIRMED, ghế SOLD và phát hành Ticket duy nhất cho mỗi BookingSeat. Lưu OutboxEvent cho thông báo/QR hoặc tác vụ sau commit. Callback lặp phải trả kết quả nhất quán, không sinh thêm vé hoặc cộng doanh thu lần hai.

### Thanh toán muộn hoặc trả tiền dư

Nếu tiền về khi hold đã hết hạn hoặc ghế không còn thuộc booking, không lấy lại ghế của người khác. Ghi nhận tiền đã nhận và tạo Refund với lý do LATE_PAYMENT. Nếu nhiều giao dịch cùng thành công cho một đơn, chỉ một giao dịch được dùng xác nhận; khoản dư đưa vào luồng EXCESS_PAYMENT. Cần quyết định rõ ranh giới thời gian và cách đối soát trường hợp callback đến trễ nhưng thời điểm trả tiền khác nhau.

### Timeout và trạng thái chưa rõ

Timeout mạng không đồng nghĩa thất bại tài chính. PaymentAttempt UNKNOWN/PENDING được truy vấn lại bằng querydr theo lịch. Không tạo payment mới một cách mù quáng sau timeout. Đối soát phải chịu được nhiều worker và callback cùng cập nhật một payment; khóa/conditional transition ngăn ghi đè kết quả đã kết luận.

### Phụ thuộc sandbox cần xác minh

Khả năng query/refund, tài khoản merchant, URL IPN có thể được truy cập và phản hồi sandbox phải xác minh theo tài liệu/credential thực tế khi triển khai. Không tuyên bố hoàn tiền tự động đã hoạt động chỉ vì đã có bảng Refund. Không gọi hệ thống ngoài trong transaction database dài.


## 11 Hủy đơn hoàn tiền và sự kiện

### Khách hủy vé

Xác thực khách và chủ đơn → kiểm tra booking CONFIRMED và còn ít nhất 60 phút trước suất → trong transaction chuyển CANCELLED, vô hiệu vé, cập nhật ghế phù hợp và tạo Refund cho payment đã dùng cùng outbox. Tổng refund là vé cộng bắp/nước của toàn đơn. Nếu đã có refund thì trả trạng thái hiện có thay vì tạo yêu cầu thứ hai.

### Worker hoàn tiền

Worker nhận/claim refund đến hạn bằng lease hoặc cập nhật có điều kiện → tạo RefundAttempt và merchant reference ổn định theo chiến lược tích hợp → gọi VNPay ngoài transaction dài → ghi kết quả thành công/thất bại/chưa rõ trong transaction mới. Kết quả chưa rõ phải đối soát trước khi retry tạo một lần hoàn tiền khác. Ghi lịch sử từng attempt phục vụ kiểm toán và truy tìm lỗi.

Hoàn tiền và hủy booking là hai tiến trình có trạng thái riêng. Giao diện phải nói được đơn đã hủy nhưng tiền đang xử lý. Tổng hoàn không vượt tiền thực nhận; không hoàn lại khoản chưa thanh toán. Race giữa hủy, callback và worker phải có chuyển trạng thái hợp lệ và idempotency.

### Ba cơ chế chống lặp khác nhau

| Cơ chế | Giải quyết |
| --- | --- |
| IdempotencyRequest | Khách gửi lại cùng thao tác. Cùng key và cùng payload trả cùng kết quả; khác payload phải báo xung đột. |
| ProcessedEvent | Nhà cung cấp gửi lại sự kiện. Không áp dụng tác động nghiệp vụ hai lần; cùng ID khác payload phải được kiểm tra. |
| OutboxEvent | Ghi thay đổi nghiệp vụ và ý định phát sự kiện trong cùng transaction; worker gửi lại an toàn sau commit. |


### WebSocket và thông báo

Ghế cập nhật theo topic suất; thông báo riêng gửi đúng tài khoản đã xác thực. Lưu Notification và SourceEventID để chống lặp, có ReadAt cho trạng thái đã đọc. Worker outbox cần retry, lease và xử lý khi bị dừng giữa chừng. Không coi gửi thành công WebSocket là bằng chứng khách đã đọc.

Khi mất kết nối, frontend tải lại snapshot ghế và lịch sử thông báo qua API. Kiểm tra subscribe không được cho khách đọc thông báo của tài khoản khác. Triển khai nhiều backend về sau cần đánh giá cơ chế phân phối sự kiện; broker chỉ bổ sung nếu yêu cầu thực tế cần.


## 12 Nội dung đánh giá và báo cáo

### Phim tin tức và món ăn

Admin quản lý thông tin phim, thời lượng, giới hạn tuổi, poster và trạng thái công bố; danh mục thể loại vẫn là dữ liệu mở rộng được. Tin tức có trạng thái DRAFT/PUBLISHED/HIDDEN và thời điểm xuất bản. Món ăn có giá hiện tại và trạng thái bán, nhưng lịch sử đơn giữ snapshot riêng.

Không xóa dữ liệu lịch sử chỉ vì phim hoặc món ngừng bán. API công khai chỉ trả nội dung được công bố; API admin kiểm tra quyền trên server. Nếu cho nhập HTML tin tức, phải có chính sách làm sạch nội dung để tránh XSS; đây là yêu cầu triển khai, chưa có bộ xử lý được xác nhận.

### Đánh giá phim

Khi gửi đánh giá, backend tìm bằng chứng mua vé: đúng khách, đúng phim, booking đã xác nhận và không bị hủy, suất đã kết thúc. Dùng UNIQUE cho một khách một phim và xử lý race khi gửi hai request. Rating từ 1 đến 5; khách sửa/xóa đánh giá của mình; admin ẩn theo lý do kiểm duyệt. Trạng thái DELETED/HIDDEN/VISIBLE cần nhất quán với quy tắc tạo lại và điểm trung bình.

### Báo cáo phân tích

Các chỉ số đề xuất: doanh thu vé và bắp/nước theo kỳ/phim/suất; số đơn/vé xác nhận; tỷ lệ lấp đầy; tiền đã hoàn và đang chờ; giao dịch UNKNOWN; hiệu quả món bán kèm. Công thức và thời điểm ghi nhận phải chốt trước khi viết query.

Phải phân biệt doanh thu đơn, tiền thanh toán thành công và doanh thu ròng sau hoàn. Ví dụ một đơn có hai payment thành công không được tính thành hai lần doanh thu vé. Báo cáo theo ngày Việt Nam phải đổi khoảng thời gian sang UTC trước lọc. Dữ liệu hoàn tiền theo ngày hoàn và ngày mua có ý nghĩa khác nhau; cần nêu rõ cách đọc.

### Audit và quyền truy cập

AuditRecord lưu ai thao tác, hành động, đối tượng, thời gian và trace code khi cần. Không lưu mật khẩu, OTP rõ, refresh token hoặc secret vào audit/log. Báo cáo chỉ dành cho admin theo quyền; URL khó đoán không thay thế authorization.

### Chưa chốt

Định dạng xuất báo cáo, biểu đồ frontend, yêu cầu Excel/PDF, phân trang và quy mô dữ liệu demo. Chỉ chọn thư viện chart/export sau khi yêu cầu rõ; không coi Apache POI đã được dùng vì dự án cũ có dependency này.


## 13 Ma trận bài toán trọng điểm

Mỗi bài toán cần có invariant rõ và bằng chứng kiểm thử. Constraint database và test mapping chỉ là một phần của bằng chứng.

| Mã | Bài toán và điều phải giữ đúng | Cách giải quyết dự kiến |
| --- | --- | --- |
| P01 | Hai khách không cùng giữ/bán một ghế của một suất | Transaction, khóa/conditional UPDATE, kiểm tra số hàng; không dựa vào WebSocket. |
| P02 | Giữ nhiều ghế không thành công một phần | Một transaction cho cả tập ghế, khóa thứ tự ổn định, rollback khi xung đột. |
| P03 | Request cũ không giải phóng hold mới | HoldGeneration, deadline và chủ sở hữu trong điều kiện cập nhật. |
| P04 | Không có hai suất chồng lấn cùng phòng | Kiểm tra khoảng có dọn phòng; serialize/lock phù hợp khi tạo đồng thời. |
| P05 | Giá/tổng không bị client thay hoặc lịch sử thay đổi | Tính server-side, snapshot; quy tắc bất biến sau khởi tạo payment. |
| P06 | Callback/retry không sinh nhiều vé hoặc ghi nhận tiền lặp | Chữ ký, reference, số tiền, unique key và transition idempotent. |
| P07 | Không mất dấu tiền khi timeout/thanh toán muộn | UNKNOWN, querydr, refund muộn/dư và lịch đối soát. |
| P08 | Không hoàn trùng hoặc vượt tiền đã nhận | Refund duy nhất theo quy tắc, attempt history, lease và truy vấn trước retry. |
| P09 | Refresh/OTP chỉ được tiêu thụ đúng chính sách | Hash, expiry, transaction/conditional update, giới hạn thử và thu hồi family. |
| P10 | Không lộ dữ liệu tài khoản khác | Authorization API và subscribe WebSocket, DTO không lộ hash/secret. |
| P11 | Sự kiện không mất khi commit xong rồi process chết | Outbox cùng transaction, retry và consumer idempotent. |
| P12 | Ngày giờ/tiền/thống kê không sai giữa môi trường | UTC, datetime2(3), BigDecimal, round-trip và đối chiếu báo cáo. |


Deadlock hoặc unique violation là kết quả có thể xảy ra khi cạnh tranh; backend phải chuyển thành lỗi nghiệp vụ rõ hoặc retry hữu hạn khi phù hợp. Không trả thành công trước commit. Thay đổi isolation hoặc thêm index phải có chứng minh bằng workload/query thực tế, không thêm theo cảm tính.


## 14 Kế hoạch kiểm thử chức năng

| Nhóm | Ca kiểm thử bắt buộc trước khi coi hoàn thành |
| --- | --- |
| Tài khoản | Email trùng đồng thời; OTP sai/hết hạn/đã dùng/sai mục đích; gửi lại; email gửi lỗi; tài khoản khóa; không nâng role từ client. |
| JWT và refresh | JWT hết hạn/chữ ký sai; refresh dùng một lần; replay USED; hai request refresh đồng thời; logout/reset thu hồi theo chính sách; cookie/CSRF/CORS. |
| Giữ ghế | Nhiều client cùng ghế chỉ một bên thắng; nhiều ghế có một ghế xung đột phải rollback toàn bộ; ghế sai suất; quá 8 ghế. |
| Hết hạn | Tại ranh giới 5 phút/đóng bán; reload không gia hạn; worker cũ sau đổi generation; API kiểm tra expiry dù worker chậm. |
| Lịch và giá | Hai request tạo suất overlap; đúng 15 phút dọn; loại ghế chưa có giá; sửa giá không đổi snapshot; không tin total client. |
| Thanh toán | IPN lặp/chữ ký sai/sai amount/reference; return trước IPN; IPN và query cùng lúc; timeout; callback sau hết hạn; hai payment thành công. |
| Hủy và hoàn | Đúng mốc 60 phút; sai chủ; hủy lặp; hủy và xác nhận đồng thời; worker chết sau gửi refund; provider timeout; không hoàn vượt. |
| WebSocket và outbox | Thông báo đúng chủ; subscribe trái phép bị chặn; reconnect tải lại; gửi sự kiện lặp; lease hết hạn; process chết sau commit. |
| Nội dung và báo cáo | Review không có vé/bị hủy/chưa kết thúc; review trùng; kiểm duyệt; XSS; tổng báo cáo khớp payment/refund và ngày Việt Nam. |
| Phục hồi vận hành | Khởi động từ DB mới, restart không mất dữ liệu; migration thất bại; thiếu env; backup rồi restore và kiểm tra dữ liệu. |


### Cách tổ chức test

Unit test cho quy tắc thuần như điều kiện hủy và tính deadline. Integration test SQL Server thật cho transaction, constraint, khóa và race; dùng nhiều connection/transaction độc lập để mô phỏng cạnh tranh. Test HTTP/security cho quyền, validation và status code. End to end cho hành trình đặt vé; sandbox test riêng để xác nhận tích hợp provider.

Mốc đã báo cáo là 11 test nền: 1 context, 5 persistence và 5 schema, không failure/error/skipped. Bộ này đã kiểm tra round-trip, trigger/computed và hợp đồng schema; chưa thay thế các test nghiệp vụ nêu trên. Chưa có bằng chứng frontend end to end hoặc load test chức năng.


## 15 Môi trường local và CI

### Luồng chạy local

Lần đầu: Initialize-LocalEnv.ps1 tạo .env nếu thiếu → Compose khởi động SQL Server → Bootstrap-Database.ps1 tạo database/login → backend khởi động, Flyway migrate rồi Hibernate validate. Hằng ngày chỉ cần Docker, backend và frontend; không bootstrap lại hoặc nhập reference thủ công.

| Thành phần hỗ trợ | Mục đích thực tế |
| --- | --- |
| LocalEnvironment.ps1 | Đọc .env vào process, helper SQL và kiểm tra Java 21; không sửa biến môi trường toàn máy. |
| Run-Backend.ps1 | Shortcut chạy Maven với local profile và JVM UTC; IDE/Maven trực tiếp vẫn được. |
| Test-Backend.ps1 | Chuẩn bị DB test, gọi Maven, lưu kết quả ngoài repo và dọn junction. |
| Junction báo cáo | Liên kết thư mục Windows để truyền đường dẫn ASCII cho công cụ lỗi Unicode; không phải framework. |
| Launcher Vite | Workaround cho đường dẫn D:\C#\Project\Cinema; không dùng junction trên Linux. |
| CI backend.py | Dựng SQL Server tạm, readiness, bootstrap, Maven và cleanup trên runner. |
| CI verify_test_reports.py | Kiểm tra suite bắt buộc và lọc artifact khỏi log/thuộc tính nhạy cảm. |


### GitHub Actions

Hai job độc lập chạy trên Ubuntu: backend dùng Java 21 và SQL Server container riêng; frontend dùng Node 24, npm ci, lint và build. Trigger khi PR vào main, push main và chạy thủ công. Cache Maven/npm giảm tải dependency. Không dùng database hoặc .env của máy cá nhân trên runner. Credential CI sinh tạm và được mask; container được dọn sau job.

Local dùng database QuanLiCinemaMappingTest trong instance Compose hiện có. CI tạo instance/container cô lập. Fixture rollback không có nghĩa database, login và Flyway history bị xóa; local giữ lại môi trường test. CI kết thúc thì bỏ container test.

### Quy trình Git

Nhánh feature/fix/chore → commit và push nhánh → PR vào main → backend/frontend xanh → người dùng kiểm tra và merge. Push thêm vào cùng nhánh cập nhật PR, không tạo PR mới. Chỉ workflow không thể cấm push thẳng main. Theo ảnh người dùng cung cấp, giới hạn gói private đang ngăn thực thi ruleset; vẫn tự tuân thủ quy trình, không tuyên bố main được bảo vệ.


## 16 Trạng thái lộ trình và tiêu chí bàn giao

| Giai đoạn | Trạng thái và đầu ra cần có |
| --- | --- |
| Phân tích và thiết kế | Use case được chấp nhận, đã có đặc tả/luồng UML và schema. Cần đối chiếu lại tài liệu nếu thay quy tắc khi code. |
| Nền phát triển | Docker SQL Server, Flyway, entity và test nền đã có báo cáo đạt. Đợt đơn giản hóa có PR/CI; cần xác nhận merge trước tạo tính năng mới. |
| Tài khoản | Chưa xác nhận triển khai. Làm đăng ký/OTP, JWT/refresh/logout, reset và Google theo PR nhỏ. |
| Danh mục và lịch | Phim, phòng/ghế, món, suất và giá; test quyền, lịch overlap và snapshot. |
| Đặt vé | Luồng giữ ghế/hết hạn/đổi ghế và giao diện; chứng minh đồng thời trước nối payment. |
| Tài chính và sự kiện | VNPay sandbox, callback, query/refund, outbox, thông báo và vé QR; test lỗi mạng và idempotency. |
| Hoàn thiện | Tin tức/review, báo cáo, frontend đủ hành trình và kiểm thử liên tầng. |
| Vận hành sau cùng | Container hóa app, server/domain/HTTPS, secrets, CD, log/health và backup/restore; chưa làm hiện tại. |


### Tiêu chí hoàn thành một chức năng

Có quy tắc rõ và API contract; backend thực thi quyền/validation/transaction; frontend xử lý loading/error/retry; có test đúng rủi ro; CI đạt trên commit PR mới nhất; log không lộ secret; không tạo dữ liệu test trong database ứng dụng. Với tính năng tích hợp, phải phân biệt test adapter giả với xác nhận sandbox thật.

### Điều còn cần quyết định

Tham số OTP/token, chính sách liên kết Google, giới hạn/rate limit, thời điểm chốt giá, ranh giới payment đúng hạn, quyền admin chi tiết, công thức báo cáo, lưu trữ ảnh và định dạng export. Server, domain, ngân sách, tải dự kiến, cách backup và rollback deployment chưa chốt. Cân bằng tải là phần học mở rộng, không phải điều kiện để bắt đầu tính năng.

### Ứng dụng khi trình bày với giảng viên

Tập trung chứng minh ba nội dung: mô hình nghiệp vụ có chính sách rõ; xử lý cạnh tranh và tiền có kiểm thử tái hiện được; repo có migration, PR và CI có bằng chứng. Không lấy số lượng bảng, trigger, thư viện hay script làm thước đo độ hoàn thiện.


## 17 Nguồn đối chiếu và thuật ngữ

### Hồ sơ dự án được dùng

- Các quyết định trong đoạn trao đổi Cinema đến ngày 21 tháng 10 năm 2026; quyết định mới nhất ưu tiên hơn cấu trúc cũ.

- cinema_schema_reference.sql xuất ngày 14 tháng 10 năm 2026: nguồn schema V1, 27 bảng và các ràng buộc.

- docker-sqlserver-jpa-handoff-20261014-194948.md và domain-entity-refactor-20261014-202347.md: nền Docker/JPA và chuyển entity vào domain.

- github-actions-readme-handoff-20261014-212629.md: thiết kế CI ban đầu và giới hạn xác minh lúc đó.

- cinema-simplification-review-20261016.md và cinema-file-inventory-20261016.csv: source audit, caller và phần dư.

- cinema-simplification-handoff-20261018.md và cinema-ide-maven-guide-20261018.md: kết quả mới nhất được cung cấp, 11 test và hướng dẫn chạy.

- Ảnh GitHub Rulesets ngày 21 tháng 10: tình trạng giới hạn gói và khác biệt giữa luật được cấu hình với luật có hiệu lực.

Bằng chứng CI trong báo cáo: PR https://github.com/Ng-Toan/Cinema/pull/1 và run https://github.com/Ng-Toan/Cinema/actions/runs/39111724757 trên commit c32fb452062e48ba08f7b1f6af3bcd1e6e8c5c2c. Đây là mốc lịch sử, chưa kiểm tra lại trạng thái online trong lần tổng hợp này.

| Thuật ngữ | Giải thích trong Cinema |
| --- | --- |
| Persistence | Trách nhiệm lưu/đọc dữ liệu lâu dài; repository là một thành phần trong phần này. |
| ORM và mapping | Ánh xạ class/trường Java sang bảng/cột; Hibernate chuyển thao tác entity thành SQL. |
| Migration và bootstrap | Migration đổi schema có lịch sử; bootstrap chuẩn bị database và tài khoản ban đầu. |
| Idempotency | Thực hiện lại cùng yêu cầu không tạo thêm tác động nghiệp vụ ngoài lần hợp lệ đầu tiên. |
| Outbox và lease | Ý định phát sự kiện ghi cùng transaction; lease cho worker quyền xử lý tạm có thời hạn. |
| CI và CD | CI build/test thay đổi; CD triển khai phiên bản đã kiểm tra. Cinema hiện mới có CI. |
| Snapshot | Bản sao tên/giá tại thời điểm đặt, giữ lịch sử độc lập với danh mục hiện tại. |


Tài liệu tổng hợp phục vụ học tập và triển khai. Các mục đề xuất cần xác nhận không tự trở thành yêu cầu đã chốt; thay đổi nghiệp vụ phải được phản ánh trong use case, code, migration khi cần và kiểm thử tương ứng.
