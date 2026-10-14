# Cinema frontend

React + TypeScript + Vite. Hướng dẫn chạy, biến môi trường, yêu cầu Node và cấu trúc nằm trong [README repo](../README.md). Tài liệu bàn giao/kiểm tra được lưu ngoài repo; không cần các tài liệu đó để clone hoặc chạy frontend.

```powershell
npm ci
Copy-Item .env.example .env.local
npm run dev
npm run build
npm run lint
npm run preview
```

Dùng script npm để launcher xử lý đường dẫn Windows chứa `#`. TypeScript và Oxlint giữ từ template create-vite; ESLint được bổ sung. Phiên bản cài đặt được khóa trong `package-lock.json`. Chưa có API request hoặc logic auth/thanh toán.
