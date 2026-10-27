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
