# Quyết định cập nhật nền tảng Cinema

Tài liệu gốc: `Cinema_Tong_Hop_Du_An.docx`, phiên bản 1.0, ngày 21/10/2026. SHA-256: `853857cf49cc82bbe1ad6fce5868d8bfd50efb140ec317205bf25552cc904598`.

Bản `Cinema_Tong_Hop_Du_An.md` là bản trích toàn văn để agent đọc; không phải một đặc tả mới thay thế nội dung gốc. Các quyết định dưới đây chỉ thay thế đúng phần được ghi rõ. Source và kết quả test phải được kiểm tra riêng khi đánh giá trạng thái triển khai.

## 2026-10-21 — Chọn tài liệu nền tảng và cách xem xét thay đổi

- **Người quyết định:** chủ dự án, qua yêu cầu trong chat Cinema ngày 21/10/2026.
- **Quyết định:** lấy tài liệu Word này làm nền tảng toàn dự án; yêu cầu agent đọc lại/sử dụng cho mỗi yêu cầu, tự đối chiếu các quyết định mới thay vì mặc nhiên đồng ý và báo lại những thay đổi do chủ dự án chốt.
- **Phần thay thế:** chưa thay quy tắc nghiệp vụ, kiến trúc hay schema nào trong tài liệu v1.0. Bổ sung cách làm việc tại AGENTS.md.
- **Triển khai:** lưu bản Word nguyên gốc trong repo, trích toàn văn Markdown, tạo AGENTS.md và sổ quyết định này. Không sửa tài liệu Word gốc trong Downloads.
- **Kiểm chứng:** bản Word lưu trong repo khớp byte/hash với file người dùng cung cấp; bản Markdown giữ đủ 148 đoạn và 14 bảng. Đây là kiểm chứng tài liệu, không phải một lượt kiểm thử ứng dụng hoặc xác nhận trạng thái GitHub hiện thời.

## 2026-10-25 — Hoàn thiện UI chặng 1 trước backend bằng adapter mock/demo

- **Người quyết định/căn cứ:** chủ dự án yêu cầu trực tiếp trong chat, thay thế chỉ dẫn trước khiến thiếu API ngăn hoàn thiện UI.
- **Trước → sau:** trước đây Homepage/chi tiết/login/reset dừng ở trạng thái thiếu API; nay hoàn thiện UI và thao tác demo với nguồn mock/API chọn rõ qua cấu hình, không tự fallback khi API lỗi. Đăng ký/OTP giữ tích hợp thật.
- **Phần thay thế:** điều chỉnh trình tự nghiệm thu frontend ở mục 5, 8, 12, 14, 16 của tài liệu nền tảng; không thay invariant nghiệp vụ, chính sách ghế/tiền/review, kiến trúc backend hoặc schema.
- **Lý do:** chủ dự án ưu tiên hoàn thiện giao diện đồng bộ và trải nghiệm demo trước khi triển khai backend ngoài đăng ký/OTP.
- **Tác động:** thêm fixture/service và contract frontend đề xuất; ID dạng chuỗi; bộ chọn phim/ngày/suất dùng chung. Phiên demo tách biệt, không JWT/role thật, không gọi API bảo vệ, không lưu mật khẩu. Không sửa backend/migration/database. Chưa triển khai chặng 2, không push/merge/deploy.
- **Trạng thái kiểm chứng:** triển khai và kiểm tra frontend trong lượt hiện tại; kết quả cụ thể được lưu tại checkpoint/design QA ngoài repo. Contract mock chưa phải contract backend xác nhận, UI demo không chứng minh nghiệp vụ server hoạt động.

## Cách ghi quyết định tiếp theo



Chỉ thêm khi chủ dự án đã chốt một thay đổi và task cho phép ghi file. Mỗi mục ghi ngày, người quyết định/căn cứ, nội dung trước và sau, mục tài liệu bị thay thế, lý do, tác động source/migration/API/UI/test và phần đã/chưa kiểm chứng. Không điền giả lý do hoặc kết quả; không tự nâng một đề xuất thành quyết định.

## 2026-10-25 — UI/demo chặng 2 và gom PR sau khi UI hoàn tất

- **Người quyết định:** chủ dự án qua prompt chặng 2.
- **Trước → sau:** bỏ kế hoạch tách PR đăng ký/UI; tiếp tục feature/customer-ui, hoàn thiện UI rồi mới cập nhật PR #2 trong task sau. Không push/sửa PR/merge trong lượt này.
- **Phạm vi thay thế:** trình tự frontend và PR nhỏ ở mục 5, 8–12, 14–16; không thay invariant giữ 1–8 ghế, deadline min(5 phút, suất−15 phút), hủy toàn đơn trước ít nhất 60 phút hoặc bảo mật backend.
- **Lý do/tác động:** UI khách hàng đầy đủ bằng adapter demo (ghế/món/thanh toán/đơn/vé/tài khoản/thông báo/nội dung), cùng cấu hình mock/api đã có; API chưa triển khai báo capability, không gọi tài chính phỏng đoán. Contract mới chỉ frontend đề xuất. Đăng ký/OTP thật giữ nguyên, không test gửi mail/DB.
- **Triển khai/kiểm chứng:** không sửa backend/schema. Theo dõi kiểm tra và QA cụ thể ở checkpoint ngoài repo; demo không chứng minh khóa ghế, thanh toán hay quyền thật. Commit local chỉ khi snapshot nhất quán và kiểm tra đạt.

## 2026-10-26 — Tích hợp UI Admin demo vào frontend Cinema

- **Người quyết định:** chủ dự án yêu cầu đưa bản Admin đã điều chỉnh vào repo, tạo nhánh feature mới, không commit/push.
- **Trước → sau:** bản thử Admin độc lập được tích hợp tại `/admin/*`, theo cấu trúc feature/router chung; giữ dữ liệu demo độc lập và chọn nguồn bằng `VITE_CINEMA_ADMIN_DATA_SOURCE`. Chọn API chưa triển khai thì báo capability, không fallback mock.
- **Phạm vi:** bổ sung trình tự hoàn thiện UI quản trị trước backend ở mục 5, 12, 14–16; không thay nghiệp vụ, schema, kiến trúc backend hoặc quyền truy cập thật. Bỏ màn quản lý sự kiện/hàng đợi theo yêu cầu chủ dự án, không bỏ cơ chế backend.
- **Tác động:** mock contract chỉ là đề xuất frontend; phiên khách không cấp quyền Admin, không gọi API bảo vệ, không xử lý tiền thật. CSS và theme tách biệt, dùng lại asset hiện có; báo cáo kiểm chứng duy nhất lưu ngoài repo.
- **Kiểm chứng:** kiểm tra dữ liệu/ID/cache và Playwright trên bản tích hợp; kết quả đầy đủ và giới hạn môi trường được ghi trong báo cáo ngoài repo. Không dùng UI demo làm bằng chứng nghiệp vụ server.

## 2026-10-27 — Đăng nhập mật khẩu và phiên thật CUSTOMER/ADMIN

- **Người quyết định/căn cứ:** chủ dự án gửi yêu cầu triển khai email/password auth và tạo nhánh `feature/email-password-auth`; cho phép sửa source/config/test và cập nhật sổ quyết định, không commit/push/PR/merge/deploy.
- **Trước → sau:** chốt phần tham số phiên còn mở ở mục 2, 8, 14, 16: access JWT RS256 15 phút; refresh CSPRNG 32 byte, hash SHA-256, cookie HttpOnly, family tuyệt đối 7 ngày; rotation một lần, replay USED thu hồi family; logout thu hồi family. Access token cũ bị chặn ngay sau logout/khóa tài khoản; quyền hiệu lực lấy từ Account hiện tại cho từng request.
- **Đăng ký thực tế:** luồng hiện có xác minh RegistrationChallenge trước rồi mới tạo Account CUSTOMER/ACTIVE/EmailVerified=true; thay mô tả tạo Account chờ xác minh trước OTP ở mục 8. Lượt này không đổi luồng đăng ký và không tự đăng nhập sau đăng ký.
- **Chi tiết kỹ thuật trong phạm vi được giao:** dùng Nimbus/Resource Server sẵn có; RSA PEM cấu hình ngoài git, thiếu/sai key dừng khởi động. Transaction SQL Server khóa theo family bằng application lock; đọc lại sau khóa, flush USED trước insert child; replay trả lỗi sau commit thu hồi. Không thêm migration/dependency. Giới hạn mặc định mỗi email 10 và IP 50 lần/15 phút; tối đa 20.000 khóa trong bộ nhớ, dọn window hết hạn khi nhận request, restart xóa bộ đếm; đầy dung lượng từ chối thay vì bỏ giới hạn. Không tin forwarding header hoặc khóa Account vì nhập sai.
- **HTTP/UI:** CORS một origin cụ thể với credentials; CSRF token cookie HttpOnly + token/header lấy qua GET /api/auth/csrf, kiểm tra login/refresh/logout; registration/OTP tiếp tục ranh giới không cookie authority. Secure mặc định true, local HTTP cần opt-in rõ. Frontend `VITE_CINEMA_AUTH_SOURCE=api|demo` độc lập nguồn dữ liệu; API mặc định, không fallback demo; token trong bộ nhớ; Web Locks/BroadcastChannel phối hợp tab, thiếu khả năng này từ chối thao tác phiên với thông báo; không lưu token. Dữ liệu nghiệp vụ demo vẫn ghi rõ demo, admin guard dựa role thật trong chế độ API. Google/reset backend nằm ngoài phạm vi và không giả thành công.
- **Tác động:** bổ sung API login/refresh/logout/me/csrf, application port/use case, persistence adapter, JWT/security, auth state/guards/HTTP client và kiểm thử. Giữ schema/reference/V1/V2 và UI hiện hành.
- **Kiểm chứng:** Maven verify 58 test đạt trên database QuanLiCinemaMappingTest cô lập, gồm transaction/race SQL Server thật, JWT/CSRF/quyền/rate limit, hồi quy đăng ký/OTP/schema/mapping. Frontend regression 74 test đạt, gồm 5 test auth Playwright với HTTP giả lập; lint/typecheck/build đạt. Sau bổ sung thông báo logout lỗi, kiểm tra auth liên quan được chạy lại; kết quả cuối và giới hạn ghi tại báo cáo ngoài repo. Chưa xác nhận HTTPS topology thực tế hoặc một hành trình trình duyệt nối trực tiếp backend, không coi mock HTTP là bằng chứng backend.

## 2026-10-27 — Google OIDC và phiên Cinema dùng chung

- **Người quyết định/căn cứ:** chủ dự án yêu cầu triển khai đầy đủ Google login trên backend/frontend, tạo `feature/google-login` từ main hiện tại; chỉ code/config mẫu/test, không đọc/sửa credential thực, không commit/push/PR/merge/deploy.
- **Phần chốt/thay thế:** cụ thể hóa chính sách Google ở mục 8, cùng phạm vi kiểm thử mục 14/16. Subject đã liên kết đăng nhập đúng Account hiện có, không cập nhật email/role/hồ sơ tự động. Subject mới/email mới, Google xác minh hợp lệ và email_verified=true: CUSTOMER/ACTIVE/email verified, PasswordHash/Phone/DateOfBirth null. Email trùng bất kỳ phương thức khác: từ chối, không tự link/gộp; khóa tài khoản từ chối. Thiếu tên hợp lệ yêu cầu bổ sung tên trong flow đã xác minh, không bịa dữ liệu. Không có API link/unlink.
- **Thiết kế trong phạm vi được giao:** Spring Security OAuth2 Client/OIDC Authorization Code, PKCE S256, state/nonce/ID token validator framework; issuer/endpoints Google cố định. Callback local giữ `http://localhost:8080/login/oauth2/code/google`; backend origin cấu hình cố định, không dựa Host/forwarded header. Không lưu Google tokens lâu dài, không gọi provider trong transaction, không thêm dependency/migration.
- **Phiên/browser:** flow tạm 5 phút, tối đa 1.000 entry/process, cookie HttpOnly/SameSite=Lax, Secure theo cấu hình local/HTTPS hiện có; state/request chỉ trong backend memory, dùng một lần. Không HttpSession/security context OAuth làm quyền API. POST start/complete/finish/cancel đều CSRF như login/refresh/logout; không nới refresh cookie Strict.
- **Chống callback cũ:** callback chỉ xác minh OIDC và lưu identity tối thiểu vào flow tạm, redirect route frontend cố định không credential. POST complete sau redirect kiểm tra lại flow/phiên rồi tạo Account+AuthSession cùng transaction, frontend refresh nhận JWT memory qua cơ chế có sẵn. Login/logout hủy flow (kể cả đang trao đổi provider); complete cùng flow serialize, không tạo phiên lặp; chỉ retry metadata khi refresh cookie chứng minh đúng family đã cấp. Đây là bước hoàn tất bổ sung để callback cross-site không ghi đè cookie phiên mới. Tài khoản đang đăng nhập phải logout trước khi khởi tạo Google. ReturnTo nội bộ gắn flow, CUSTOMER không vào admin.
- **Frontend:** capability bật/tắt nút, full-page redirect, callback pending/error/retry/bổ sung tên; Web Locks/BroadcastChannel/epoch hiện có dùng chung, clear cache khi phiên mới, lỗi callback cũ không phát reset cho phiên mới ở tab khác. Chỉ lưu marker UX boolean trong sessionStorage, không lưu state/nonce/credential/token; không fallback demo.
- **Triển khai/kiểm chứng:** source/config mẫu/test đã triển khai; lượt Maven verify 75 test đạt trên SQL Server test cô lập, gồm provider OIDC giả qua HTTP, PKCE/state/nonce/JWK/token validation, timeout/cancel, concurrency/callback/logout và regression auth/OTP/schema. Frontend regression cuối 79/79 đạt (gồm 4 test Google, kiểm tra F5 và thử lại ngay sau lỗi form), lint/typecheck/build đạt; kết quả chi tiết ghi trong báo cáo ngoài repo. Chưa kiểm chứng Google thật, credential/Google Console thực hoặc môi trường HTTPS. Flow store là một backend/process; restart mất flow tạm và yêu cầu bắt đầu lại.

## 2026-10-27 — Bỏ màn hình chờ F5 và thời gian chờ tự thêm khi form lỗi

- **Người quyết định/căn cứ:** chủ dự án yêu cầu bỏ trang chờ khi refresh và bỏ việc nhập sai thông tin lại phải đợi một phút, trong lúc triển khai Google.
- **Trước → sau:** AuthGuard/lazy router không render trang “Đang khôi phục phiên/Đang mở Cinema” khi tải lại; giữ nội dung riêng tư chưa render tới khi xác định phiên. Form đăng ký trước đây áp sàn 60 giây sau mọi lỗi gửi OTP; nay không tự thêm thời gian chờ khi lỗi dữ liệu/mạng, cho sửa và gửi lại thủ công ngay. Form login sai credential không có countdown và tiếp tục cho thử lại.
- **Phạm vi tác động:** UX frontend ở mục 5/8/14; không đổi thời hạn OTP hoặc quy tắc phát/tiêu thụ OTP, không tự retry email. Retry-After do backend trả và các giới hạn bảo mật theo yêu cầu auth trước vẫn được thực thi; không diễn giải yêu cầu này thành bỏ toàn bộ bảo vệ chống dò mật khẩu/gửi email.
- **Kiểm chứng:** regression retry thủ công ngay sau lỗi và khôi phục route riêng tư không có trang chờ/không nháy dữ liệu đạt trong bộ frontend 79/79; kết quả chi tiết ghi trong báo cáo bàn giao ngoài repo.

## 2026-10-27 — Bỏ trang callback Google riêng, dùng form đăng nhập và thêm header auth

- **Người quyết định/căn cứ:** chủ dự án không muốn trang `/auth/google/callback` xuất hiện/chớp khi dùng Google; yêu cầu thông báo bằng cách khác và bổ sung header cho trang đăng nhập/đăng ký.
- **Trước → sau:** xóa component/route callback frontend. Backend sau OIDC redirect về `/login` với cờ kết quả công khai allowlist; frontend xóa cờ khỏi URL, hoàn tất phiên không render trang trung gian, rồi replace tới returnTo an toàn. Lỗi/hủy/trùng email hiển thị trong form đăng nhập hiện có; retry mạng và bổ sung tên cũng ở cùng bố cục. Không tự liên kết email trùng.
- **Header/UI:** login/register toàn màn hình dùng SiteHeader chung; modal tài khoản dùng header của trang nền, không chèn thêm header trùng. Thành công Google không cho form login chớp lên khi trang đích lazy-load.
- **Phần thay thế:** điều chỉnh UX/route frontend của quyết định Google cùng ngày (mục 5/8/14). Callback Google Console ở backend `http://localhost:8080/login/oauth2/code/google` giữ nguyên; CSRF/PKCE/state/nonce, flow 5 phút, POST complete, JWT/refresh/family và chống callback cũ vẫn giữ. Không đưa credential vào URL frontend, không đổi schema/dependency/credential thực.
- **Kiểm chứng:** 7 test Google UI liên quan đạt; toàn bộ frontend 82/82 và backend 75/75 đạt, lint/typecheck/build đạt. Kết quả cuối ghi trong báo cáo ngoài repo. Google thật cần người dùng restart backend để áp dụng redirect mới và tự kiểm tra; không tự restart process ứng dụng của người dùng.

## 2026-10-27 — Tự động nhớ email đăng nhập gần nhất

- **Người quyết định/căn cứ:** chủ dự án yêu cầu tự động điền lại email khi logout rồi mở đăng nhập, áp dụng cả mật khẩu và Google, không cần checkbox.
- **Trước → sau:** form login trước đây khởi tạo email trống; nay nhớ email từ phiên được xác nhận thành công, giữ qua logout/reload trên cùng trình duyệt. Đăng nhập thất bại không ghi đè email đã nhớ. Người dùng vẫn sửa email được và mật khẩu luôn khởi tạo trống.
- **Phạm vi thay thế/tác động:** bổ sung UX và chính sách lưu dữ liệu frontend ở mục 5/8/14; localStorage chỉ giữ một chuỗi email gần nhất, không mật khẩu/token/role; không dùng dữ liệu này làm quyền đăng nhập. Nguồn demo dùng key riêng. Không đổi backend/API/schema/refresh cookie. Nếu storage bị chặn thì giữ trong bộ nhớ tab, không chặn đăng nhập.
- **Kiểm chứng:** lint/typecheck/build đạt; 15/15 test trình duyệt auth/Google với HTTP giả đạt, gồm email sau logout/reload và lỗi đăng nhập không ghi đè. Kết quả cuối ghi báo cáo ngoài repo. Không gọi Google thật hoặc đọc credential thực.
