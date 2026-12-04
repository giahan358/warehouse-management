**1\. Tổng quan đề tài**

Tên đề tài: Hệ thống quản lý kho hàng và dịch vụ lưu trữ cho cửa hàng/doanh nghiệp.

Hệ thống cung cấp dịch vụ tiếp nhận, lưu trữ và xuất hàng cho nhiều khách hàng. Khách hàng có thể đăng ký lịch nhập kho, theo dõi tồn kho, yêu cầu xuất hàng và thanh toán phí dịch vụ.

Đây không phải website bán hàng: sản phẩm thuộc sở hữu của khách hàng; hệ thống không quản lý giỏ hàng mua sắm hay doanh thu bán sản phẩm. Phí trong hệ thống là phí dịch vụ kho.

**Phạm vi nghiệp vụ được giữ lại**

- Đăng nhập bằng Google OAuth2.
- Ba vai trò: Admin, Nhân viên kho, Khách hàng.
- Quản lý khách hàng, sản phẩm và tồn kho.
- Đăng ký lịch nhập kho, tiếp nhận và xác nhận số lượng hàng thực tế.
- Tạo yêu cầu xuất kho, xử lý và cập nhật trạng thái xuất hàng.
- Lập hóa đơn phí dịch vụ, thanh toán VNPay Sandbox và hỗ trợ COD ở mức đơn giản.
- Phần tiền COD còn lại sau khi cấn trừ hóa đơn được chuyển cho khách ngoài hệ thống; ứng dụng không ghi nhận khoản chuyển này.
- Dashboard và thống kê cơ bản cho từng vai trò.
- Kiểm thử API bằng Swagger UI, viết báo cáo và tổ chức source code rõ ràng.

**2\. Công nghệ sử dụng**

| **Thành phần** | **Công nghệ** | **Mục đích** |
| --- | --- | --- |
| Frontend | React + Vite, Vites | Xây dựng giao diện web và test |
| UI | Ant Design | Bảng dữ liệu, form, modal, menu, dashboard |
| Điều hướng | React Router | Chuyển trang theo chức năng và vai trò |
| Gọi API | Axios | Kết nối Frontend với Backend |
| Backend | Java 17+ + Spring Boot 3.x | Xây dựng REST API |
| Báo cáo PDF | JasperReports Library 7.1.1 + JasperReports PDF exporter | Tạo PDF hóa đơn, phiếu nhập và phiếu xuất từ dữ liệu backend |
| Quản lý schema DB | MySQL + SQL | Tạo cấu trúc database từ `docs/warehouse_db.sql`; Hibernate không tự sửa schema |
| Bảo mật | Spring Security JWT Bearer + OAuth2 Client | Đăng nhập email/Google, xác thực và phân quyền |
| Database | MySQL | Lưu dữ liệu nghiệp vụ |
| Thanh toán | VNPay Sandbox | Kiểm thử thanh toán trực tuyến |
| Tài liệu API | Springdoc OpenAPI + Swagger UI | Mô tả và thử API trên trình duyệt |
| Kiểm thử BE | JUnit + Mockito | Kiểm thử service và nghiệp vụ |
| Quản lý source | Git + GitHub | Phối hợp nhóm, quản lý phiên bản |
| Triển khai bổ sung | Docker + Docker Compose | Đóng gói và chạy ứng dụng đồng nhất |

### Báo cáo PDF và giấy phép

Backend dùng JasperReports Library `7.1.1` cùng module `jasperreports-pdf` để xuất chứng từ PDF. JasperReports Library Community được Jaspersoft công bố theo giấy phép LGPLv3; cần giữ thông tin giấy phép và bản quyền khi phân phối. Jaspersoft Studio Community là công cụ thiết kế mẫu riêng, không phải dependency runtime của ứng dụng. Từ phiên bản 6.21.3, Studio Community được cung cấp theo giấy phép kiểu BSD.

Các mẫu PDF phục vụ hóa đơn dịch vụ theo kỳ, phiếu nhập theo từng phiếu và phiếu xuất/bàn giao theo từng đơn. Khi nâng phiên bản hoặc phân phối ứng dụng, rà soát license các dependency bắc cầu thực tế; nội dung này là ghi nhận kỹ thuật, không thay thế tư vấn pháp lý.

### Chạy test backend trên Windows

Hướng dẫn deploy **Railway BE + MySQL / Vercel FE**, email Gmail API qua HTTPS và ảnh Supabase private: xem [`docs/DEPLOY_RAILWAY_VERCEL.md`](docs/DEPLOY_RAILWAY_VERCEL.md). Cấu hình cloud được chọn riêng trong Docker; local vẫn dùng SMTP và thư mục upload hiện tại. Cấp quyền gửi Gmail bằng `node backend/scripts/gmail-authorize.mjs`; thông tin riêng được lưu vào `backend/.env.gmail` đã được Git bỏ qua.

`docs/warehouse_db.sql` là bản tạo DB đầy đủ, đã gộp migration đến `20261203_03`. Với DB mới hoặc DB test có thể tạo lại, chỉ nạp file này một lần, không chạy thêm các migration đã gộp. File này xóa và tạo lại bảng cùng dữ liệu mẫu. Các file trong `docs/migrations` vẫn được giữ để nâng cấp DB đang dùng; chỉ áp dụng những migration chưa chạy.

Với DB cũ có tồn kho lưu mã BIN/Rack chưa nằm trong danh mục, chạy `docs/migrations/20261203_03__register_existing_inventory_locations.sql`. Migration chỉ đăng ký các vị trí đang được tồn kho tham chiếu trong zone hoạt động; không chuyển hàng và không kích hoạt lại vị trí đã bị vô hiệu hóa.

Snapshot được hoàn thiện dữ liệu demo ngày **04/12/2026**: gói có hạn mức cố định, zone SGU hoạt động và đủ BIN/Rack, xe có thông tin tải trọng, sản phẩm có zone/kích thước/quy cách/ngưỡng tồn, ba hợp đồng mẫu 12 tháng, biểu phí tháng và phí xử lý nhập/xuất, kỳ hóa đơn không chồng lấn và lịch sử tồn khớp số dư. Phần hoàn thiện demo chỉ nằm trong snapshot; không áp dụng nó vào DB đang có dữ liệu thật. Các migration cũ được giữ nguyên.

Tài khoản mẫu dùng đăng nhập email với mật khẩu **`SguDemo@2026`**: `admin@example.com` (Admin), `staff@example.com` (Staff), `an@example.com` và `binh@example.com` (Customer). `cuong@example.com` được giữ trạng thái khóa để demo công nợ. Google ID giả đã bỏ; đăng nhập Google thực tế cần cấu hình OAuth và tài khoản Google thật. Đây là tài khoản demo công khai, cần đổi mật khẩu hoặc thay tài khoản trước khi mở ứng dụng ra Internet.

Các địa chỉ `example.com` chỉ là dữ liệu minh họa, không nhận thư thật. Để test gửi hóa đơn/thông báo, đổi email nhận hóa đơn của Customer sang hộp thư bạn sở hữu và cấu hình SMTP. Không cần tài khoản ngân hàng để chạy luồng demo.

Các trường `NULL` có ý nghĩa nghiệp vụ vẫn được giữ: số thực nhận/ngày nhận của phiếu chưa nhận, số thực soạn/vận đơn của đơn chưa xử lý, thông tin giao dịch ngân hàng chưa phát sinh, thời điểm thanh toán chưa thành công, lỗi email khi gửi thành công, token chưa phát sinh, ngày hết hạn của biểu phí không giới hạn, hạn sử dụng của hàng không theo dõi hạn dùng và các trường ngân hàng/pallet đã bỏ khỏi giao diện. Không dùng dữ liệu giả để biểu thị rằng các bước này đã hoàn thành.

Sau khi import, chọn database vừa nạp và chạy `docs/verify_warehouse_seed.sql`. Tất cả cột `issues` phải bằng **0**. File kiểm tra chỉ đọc dữ liệu, không sửa DB. Snapshot dành cho tạo mới/reset; không import đè DB thật để nâng cấp.

Cần Java 21 và MySQL Server đã cài trên Windows (`mysqld.exe`, `mysql.exe`, `mysqladmin.exe`). Không cần khởi động hoặc đăng nhập MySQL đang dùng cho ứng dụng.

Từ thư mục gốc dự án, chạy PowerShell:

```powershell
.\backend\test.ps1
```

Script tự tạo MySQL tạm trong thư mục Temp, chỉ lắng nghe loopback trên cổng riêng, nạp schema từ `docs/warehouse_db.sql` vào `warehouse_db_test`, chạy `clean verify` với profile `mysql-integration` và tắt instance tạm sau khi chạy. Profile bật cả các test MySQL có điều kiện; không cần mật khẩu MySQL hiện tại, không dùng H2. Log MySQL tạm được giữ trong đường dẫn script hiển thị để chẩn đoán.

Nếu muốn dùng MySQL đã cấu hình, đặt `DB_URL` trỏ đến `warehouse_db_test`, `DB_USERNAME`, `DB_PASSWORD` và chạy `.\backend\test.ps1 -UseConfiguredDatabase`. Chế độ này không tự nạp schema; chỉ dùng database riêng cho test vì test có ghi dữ liệu. Script hỏi mật khẩu nếu chưa đặt `DB_PASSWORD`. CI dùng cùng profile `mysql-integration` và database test riêng. Khi chạy trực tiếp trong thư mục `backend`, dùng `mvnw.cmd -B -ntp -Pmysql-integration clean verify` với các biến môi trường đã cấu hình; lệnh này không tự tạo MySQL tạm. Lệnh Maven không có profile vẫn bỏ qua các test MySQL có điều kiện.

Để chỉ chạy nhóm test sản phẩm, không cần kết nối MySQL:

```powershell
.\backend\mvnw.cmd -f .\backend\pom.xml -B -ntp "-Dtest=ProductServiceCoverageTest,ProductServiceImplTest" test
```

### Gói dịch vụ Customer

Trang hoàn thiện hồ sơ cho Customer chọn STANDARD, PRO hoặc ENTERPRISE bằng Select và xem thông tin gói. Dung tích mặc định lần lượt là 100, 500 và 1.500 m³, được cấp từ backend trong `ServicePackage.defaultCapacityM3()`; trình duyệt không quyết định hạn mức hoặc giá. Hợp đồng có thời hạn cố định 12 tháng, tính từ ngày có hiệu lực; ngày kết thúc là ngày trước mốc 12 tháng tiếp theo. Dung tích không nhập tùy ý.

Phí thuê mặc định là **50.000đ/m³/tháng**, tính theo toàn bộ dung tích của gói: STANDARD **5.000.000đ/tháng**, PRO **25.000.000đ/tháng**, ENTERPRISE **75.000.000đ/tháng**, chưa gồm thuế và phí nhập/xuất. Với DB đang dùng, chạy riêng `docs/migrations/20261203_01__monthly_service_plan_prices.sql` để thêm ba biểu phí này, không nạp lại toàn bộ snapshot. Migration có thể chạy lại mà không tạo trùng hoặc ghi đè giá đã tồn tại.

Admin vào **Hóa đơn → Quản lý biểu phí**, chọn gói áp dụng (hoặc để trống để dùng chung), loại dịch vụ, đơn giá và thời gian hiệu lực. Với phí thuê tháng, dùng loại `STORAGE`, đơn vị `tháng` hoặc `month`; phí `INBOUND`/`OUTBOUND` dùng đơn vị xử lý thực tế. Biểu phí riêng của gói được ưu tiên hơn biểu phí chung; chỉ áp dụng giá ACTIVE và đang hiệu lực. Khi chưa có giá cho một loại phí, Customer thấy “Chưa cấu hình giá”. Với database đang dùng, chạy `20261203_01__monthly_service_plan_prices.sql` nếu chưa thêm giá và `20261203_02__customer_plan_change_requests.sql` để tạo luồng yêu cầu nâng gói; không nạp lại toàn bộ snapshot.

Khi lập hóa đơn, chọn khách và tháng dương lịch; ngày đầu/cuối tháng được điền tự động. Phí thuê kho tính đúng một tháng, phí nhập/xuất theo số lượng sử dụng Admin nhập. Backend từ chối kỳ chồng lấn với hóa đơn chưa hủy; hạn thanh toán mặc định 15 ngày sau khi kết thúc kỳ. Hóa đơn vẫn do Admin phát hành thủ công.

Customer có thể gửi yêu cầu nâng gói trong kỳ; Admin duyệt và hệ thống áp dụng vào ngày đầu tháng kế tiếp. Hạ gói chỉ thực hiện khi gia hạn, nếu tồn kho cộng lượng đã giữ chỗ nằm trong hạn mức gói mới. Gia hạn chỉ mở trong tháng cuối của hợp đồng và bị chặn khi khách còn số dư hóa đơn chưa thanh toán. Hợp đồng mới bắt đầu ngay sau hợp đồng cũ và kéo dài đúng 12 tháng.

## 3. Phân quyền và chức năng từng vai trò

Đơn xuất tự gửi email cho Customer khi chuyển sang `IN_DELIVERY` và khi chuyển sang `DELIVERED`. Email chỉ gửi sau khi giao dịch cập nhật trạng thái commit thành công. Ưu tiên email nhận thông báo của hồ sơ (`billing_email`), nếu thiếu thì dùng email tài khoản. Kết quả gửi được ghi vào lịch sử email; lỗi gửi không hoàn tác trạng thái đơn. Cần cấu hình SMTP để gửi email thực tế.

### 3.1. Admin — Quản trị viên

Quản lý toàn hệ thống

- Quản lý tài khoản, khóa/mở khóa tài khoản và phân quyền.
- Xem, thêm, sửa thông tin khách hàng.
- Quản lý danh mục sản phẩm và thông tin sản phẩm.
- Xem tồn kho của tất cả khách hàng.
- Xem và quản lý tất cả phiếu nhập kho, đơn xuất kho.
- Tạo hóa đơn phí dịch vụ, xem trạng thái thanh toán.
- Xác nhận COD khi có khoản tiền đã được thu thực tế.
- Xem dashboard và thống kê tổng hợp.

### 3.2. Nhân viên kho — Warehouse Staff

Thực hiện nghiệp vụ kho

- Xem lịch nhập kho do khách hàng đăng ký.
- Mở phiếu khi hàng thực tế đến kho.
- Chuyển trạng thái sang đang tiếp nhận.
- Nhập số lượng thực tế, ghi chú chênh lệch nếu có.
- Xác nhận nhập kho để hệ thống cập nhật tồn kho.
- Xem tồn kho theo khách hàng và sản phẩm.
- Xem yêu cầu xuất kho đang chờ xử lý.
- Chuẩn bị xuất hàng, cập nhật trạng thái giao hàng.
- Xem dashboard công việc cần xử lý.

Nhân viên kho không được tự tạo giao dịch thanh toán thành công, thay đổi tồn kho tùy ý hoặc quản lý tài khoản và phân quyền.

### 3.3. Khách hàng — Customer

Quản lý hàng hóa của chính mình

- Đăng nhập bằng Google.
- Xem và cập nhật hồ sơ cá nhân/doanh nghiệp.
- Tạo, sửa thông tin sản phẩm thuộc quyền quản lý.
- Đăng ký lịch nhập kho, chọn ngày giờ dự kiến và khai báo hàng hóa, số lượng dự kiến.
- Theo dõi trạng thái tiếp nhận và lịch sử nhập kho.
- Xem tồn kho của chính mình.
- Tạo yêu cầu xuất kho, khai báo số lượng, người nhận và địa chỉ giao hàng.
- Theo dõi trạng thái xử lý đơn xuất.
- Xem hóa đơn và thanh toán VNPay.
- Xem trạng thái các yêu cầu, hóa đơn và thông báo của mình.

Nguyên tắc bảo mật quan trọng: Ẩn nút trên giao diện không đủ để bảo vệ dữ liệu. Backend phải xác thực người dùng và kiểm tra quyền sở hữu ở từng API. Khách hàng A không được xem hay sửa tồn kho, phiếu nhập, đơn xuất hoặc hóa đơn của khách hàng B.
