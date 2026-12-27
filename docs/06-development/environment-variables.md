# Giải thích biến môi trường local

Tài liệu này giải thích các biến trong [`.env.example`](../../.env.example). Sao chép file mẫu thành `.env` tại root và điền giá trị local. Không commit `.env`, private signing keys hoặc credentials thật. Các giá trị mẫu không phải cấu hình production.

Xem [README](../../README.md) để chạy ứng dụng đúng local profile. Docker Compose, Spring Boot local profile và Vite đọc cấu hình theo cơ chế riêng; không mặc định mọi lệnh đều tự nạp `.env`. Cấu hình trong `application.yaml` của từng service là nguồn tham chiếu cho các biến nâng cao chưa có trong file mẫu.

## PostgreSQL và Redis

| Biến | Ý nghĩa |
| --- | --- |
| `POSTGRES_DB` | Database ban đầu khi khởi tạo PostgreSQL container. |
| `POSTGRES_USER` | User PostgreSQL được tạo khi khởi tạo container. |
| `POSTGRES_PASSWORD` | Password của user đó. |
| `POSTGRES_PORT` | Port PostgreSQL expose ra máy local, mặc định `5432`. |
| `REDIS_PASSWORD` | Password Redis container. |
| `REDIS_PORT` | Port Redis expose ra máy local, mặc định `6379`. |

Thay đổi `POSTGRES_*` không tự sửa database/user trên volume đã tồn tại. Nếu đổi port expose, cần cập nhật các JDBC URL hoặc cấu hình Redis của ứng dụng tương ứng. Xem [hướng dẫn hạ tầng](../../infra/README.md).

## Ecommerce

| Biến | Ý nghĩa |
| --- | --- |
| `ECOMMERCE_DB_URL` | JDBC URL tới database Ecommerce. |
| `ECOMMERCE_DB_USERNAME` | User ứng dụng dùng kết nối database. |
| `ECOMMERCE_DB_PASSWORD` | Password của user kết nối. |

`POSTGRES_*` cấu hình container; `ECOMMERCE_DB_*` cấu hình ứng dụng kết nối vào PostgreSQL. Hai nhóm phải tương thích nhưng không tự đồng bộ.

## Identity

| Biến | Ý nghĩa |
| --- | --- |
| `IDENTITY_DB_URL` | JDBC URL tới database riêng của Identity. |
| `IDENTITY_DB_USERNAME`, `IDENTITY_DB_PASSWORD` | Credentials kết nối database Identity. |
| `IDENTITY_PORT` | Port HTTP của Identity, mặc định `9000`. |
| `IDENTITY_ISSUER` | Định danh authorization server. Phải khớp chính xác issuer trong token và cấu hình xác thực của các service. |
| `IDENTITY_BACKOFFICE_URL` | Đích khi bấm logo trên trang đăng nhập; khác với OAuth callback. |
| `IDENTITY_JWK_SET_PATH` | File RSA JWK set chứa private signing key để ký JWT. Đường dẫn tương đối tính theo working directory của Identity. Với cách chạy trong README, `../../secrets/identity/signing-keys.jwks` trỏ về thư mục `secrets/` tại root. |
| `IDENTITY_ACTIVE_KEY_ID` | `kid` của key đang dùng ký JWT; phải khớp key hợp lệ trong JWK set. |
| `IDENTITY_CLIENT_ID` | ID OAuth client khi đăng ký bằng CLI, hiện là `backoffice-bff`. |
| `IDENTITY_CLIENT_NAME` | Tên hiển thị của OAuth client. |
| `IDENTITY_CLIENT_REDIRECT_URIS` | Callback URL được phép sau đăng nhập; phải khớp chính xác callback BFF. |
| `IDENTITY_REFRESH_GRANT_ENABLED` | Cho phép refresh-token grant khi đăng ký client. |
  Set this to `true` before the audited interactive registration upgrade to enable server-side Backoffice refresh. Existing BFF sessions need a fresh sign-in to receive a refresh token.
| `IDENTITY_CLIENT_POST_LOGOUT_REDIRECT_URIS` | Allowlist chính xác sau khi kết thúc Identity SSO từ Backoffice; local mặc định là `http://localhost:3000/bff/logout/callback`. Existing clients không tự cập nhật khi sửa `.env`; dùng command `add-bff-post-logout-uri` trong [Identity README](../../services/identity/README.md). |

Các biến `IDENTITY_CLIENT_*` phục vụ cấu hình đăng ký client; sửa `.env` không tự ghi đè client đã lưu. Secret được nhập tương tác khi đăng ký. Xem [Identity README](../../services/identity/README.md).

## Backoffice BFF

| Biến | Ý nghĩa |
| --- | --- |
| `BFF_CLIENT_SECRET` | OAuth client secret; phải trùng secret đã đăng ký tại Identity. Chỉ backend giữ giá trị này. |
| `BFF_PORT` | Port nội bộ BFF, mặc định `8081`. |
| `BFF_PUBLIC_ORIGIN` | Origin trình duyệt truy cập Backoffice, local là `http://localhost:3000`; dùng cho OAuth callback và browser boundary. |
| `BFF_REDIS_HOST` | Host Redis lưu session. |
| `BFF_REDIS_PORT` | Port Redis mà BFF kết nối tới. |
| `BFF_REDIS_PASSWORD` | Password Redis; phải khớp Redis đang chạy. |
| `BFF_ECOMMERCE_URI` | Địa chỉ Ecommerce nhận request được BFF proxy. |
| `BFF_MEDIA_URI` | Địa chỉ Media nhận các request trong allowlist của BFF. |
| `ECOMMERCE_MEDIA_URI` | Origin Media mà Ecommerce gọi để xác minh protected metadata khi gán ảnh Category/Brand; mặc định local `http://localhost:9001`. |

Trong local setup, browser truy cập Vite port `3000`, Vite proxy các request session/OAuth/API tương ứng sang BFF port `8081`. Các URI backend là địa chỉ BFF truy cập, không phải URL browser gọi trực tiếp. Xem [BFF README](../../services/backoffice-bff/README.md).

## Media và Cloudinary

| Biến | Ý nghĩa |
| --- | --- |
| `MEDIA_DB_URL` | JDBC URL tới database Media. Local setup theo README dùng `jdbc:postgresql://localhost:5432/media`. |
| `MEDIA_DB_USERNAME`, `MEDIA_DB_PASSWORD` | Credentials kết nối database Media. |
| `MEDIA_PORT` | Port HTTP Media, mặc định `9001`. |
| `IDENTITY_JWK_SET_URI` | Endpoint public keys để Media kiểm tra chữ ký JWT; không phải đường dẫn private signing keys của Identity. |
| `MEDIA_AUDIENCE` | Audience bắt buộc của token gọi Media, hiện là `media-api`. Có audience chưa đủ: request vẫn cần scope/permission phù hợp. |
| `MEDIA_ECOMMERCE_URI` | Origin Ecommerce mà Media gọi để kiểm tra quyền sở hữu Shop; mặc định local `http://localhost:8080`. |
| `MEDIA_PROVIDER_TIMEOUT` | Thời gian adapter chờ provider, mặc định `PT30S`. Direct-upload inspection có cấu hình timeout riêng trong `application.yaml`. Timeout không chứng minh thao tác provider đã bị hủy. |
| `CLOUDINARY_CLOUD_NAME` | Tên Cloudinary environment. |
| `CLOUDINARY_API_KEY` | API key backend dùng gọi Cloudinary và tạo signed upload instructions. |
| `CLOUDINARY_API_SECRET` | Secret ký request/upload; không đưa vào frontend hoặc Git. |
| `CLOUDINARY_FOLDER` | Folder/prefix lưu objects của ứng dụng. |
| `CLOUDINARY_NOTIFICATION_URL` | HTTPS callback Cloudinary gọi trực tiếp vào Media, không qua BFF. Local cần public receiver/tunnel nếu kiểm thử webhook thật. |
| `CLOUDINARY_NOTIFICATION_KEY` | Khóa riêng mà backend dùng xác minh chữ ký webhook; phải khớp khóa phía gửi dùng ký notification. Điền một chuỗi tùy ý ở backend không tự cấu hình Cloudinary. |

`MEDIA_DB_URL` in `.env.example` points to the separate local `media` database, matching the infrastructure and Media service guides.

Xem [Media README](../../services/media/README.md) và [security/operations](../03-architecture/media-direct-upload-security-operations.md) cho giới hạn, xác thực và vận hành.

## Các công tắc upload

| Biến | Ý nghĩa |
| --- | --- |
| `MEDIA_DIRECT_UPLOAD_ENABLED` | Công tắc tổng direct upload phía backend; mặc định `false`. |
| `MEDIA_DIRECT_UPLOAD_ISSUANCE_ENABLED` | Cho phép cấp upload authorization mới. Khi direct upload đang bật, đặt `false` để dừng cấp mới và tiếp tục recovery. Database còn có issuance latch riêng. |
| `MEDIA_DIRECT_UPLOAD_WEBHOOK_ENABLED` | Bật nhận webhook. Khi tắt, direct-upload recovery dựa vào polling/reconciliation. Bật cần URL và khóa xác minh hợp lệ. |
| `MEDIA_CLEANUP_ENABLED` | Bật worker cleanup của luồng Media hiện có. Không phải công tắc xóa mọi READY asset chưa được Category tham chiếu, cũng không thay thế direct-upload reconciliation. |

Direct upload has no frontend environment flag. The Backoffice shows the upload action after explicit file selection; Media backend controls and release gates decide availability. Errors are localized and recoverable, and Category metadata can still be saved without changing the image.

## Storefront

| Biến | Nơi cấu hình và giá trị mặc định |
| --- | --- |
| `STOREFRONT_BFF_URL` | Chỉ phía server Next.js, trong môi trường hoặc web/storefront/.env.local. Mặc định `http://127.0.0.1:8182`. |
| `STOREFRONT_BFF_PORT` | Cổng của Storefront BFF, mặc định `8182`. |
| `STOREFRONT_ECOMMERCE_URI` | Địa chỉ Ecommerce mà Storefront BFF gọi, mặc định `http://127.0.0.1:8080`. |
| `STOREFRONT_PUBLIC_ORIGIN` | Next.js và BFF dùng cùng origin. Chỉ `http://localhost:3100` được dùng HTTP khi phát triển. |
| `STOREFRONT_CLIENT_SECRET` | Chỉ cấp cho BFF, trùng secret đăng ký client storefront-bff. |
| `STOREFRONT_REDIS_HOST`, `STOREFRONT_REDIS_PORT`, `STOREFRONT_REDIS_PASSWORD` | Redis của BFF, mặc định localhost, 6379 và mật khẩu trống. |

Dùng chung `IDENTITY_ISSUER` cho Next.js, BFF và Ecommerce. Xem [Storefront BFF](../../services/storefront-bff/README.md) để cấu hình khi Windows giữ cổng 8080.
