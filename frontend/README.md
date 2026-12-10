# Cinema frontend

React + TypeScript + Vite. Hướng dẫn chạy, biến môi trường, yêu cầu Node và cấu trúc nằm trong [README repo](../README.md). Tài liệu bàn giao/kiểm tra được lưu ngoài repo; không cần các tài liệu đó để clone hoặc chạy frontend.

```powershell
npm ci
if (-not (Test-Path -LiteralPath .env.local)) {
    Copy-Item -LiteralPath .env.example -Destination .env.local
}
npm run dev
npm run build
npm run lint
npx playwright install chromium
npm test
npm run preview
```

Dùng script npm để launcher xử lý đường dẫn Windows chứa `#`. Phiên bản cài đặt được khóa trong `package-lock.json`. Frontend đã có các luồng API về tài khoản, nội dung, đặt vé, giao dịch và quản trị; vẫn giữ adapter demo theo từng phân hệ. Xem README root để chọn đúng nguồn dữ liệu, đặc biệt giữ cờ shell `VITE_CINEMA_ADMIN_DATA_SOURCE=mock` khi dùng cấu hình API hiện hành.
