# LogiStorage · Kho SGU

Hệ thống quản lý kho dùng chung và dịch vụ lưu trữ cho nhiều doanh nghiệp. Mỗi doanh nghiệp quản lý sản phẩm của mình, đăng ký nhập kho, theo dõi tồn và yêu cầu xuất về doanh nghiệp hoặc đến người nhận được chỉ định.

## 1. Phạm vi nghiệp vụ

- Ba vai trò: Admin, nhân viên kho (WAREHOUSE_STAFF) và Customer (doanh nghiệp thuê kho).
- Trang giới thiệu công khai hiển thị ba gói dịch vụ; nút đăng nhập chính mở cổng Customer. Cổng nội bộ vẫn truy cập riêng tại /login.
- Đăng ký bằng email, xác minh email khi được bật; hỗ trợ đăng nhập Google OAuth2 cho Customer.
- Quản lý hồ sơ doanh nghiệp, hợp đồng, biểu phí, sản phẩm, vị trí và sức chứa kho.
- Nhập kho theo số lượng thực nhận; xuất kho theo yêu cầu và số thực soạn.
- Giao hàng theo chỉ định hoặc nhận trực tiếp tại kho; hỗ trợ thu hộ COD.
- Hóa đơn dịch vụ kho thanh toán qua VNPay Sandbox; email thông báo và chứng từ PDF.

Hàng thuộc doanh nghiệp gửi kho. Hệ thống không quản lý hoạt động mua hàng từ nhà cung cấp, giá bán sản phẩm, giỏ hàng hoặc thanh toán tiền hàng trực tuyến cho người nhận. Tiền hàng COD, phí vận chuyển và phí dịch vụ kho là ba khoản riêng.

## 2. Luồng đăng ký, hồ sơ và hợp đồng

1. Người dùng xem gói tại trang giới thiệu, đăng ký tài khoản Customer rồi xác minh email nếu hệ thống yêu cầu; hoặc đăng nhập bằng Google.
2. Customer chưa có hồ sơ phải hoàn tất thông tin doanh nghiệp, liên hệ, email nhận hóa đơn và chọn gói dịch vụ.
3. Backend kiểm tra dung tích khả dụng, tạo hợp đồng PENDING_PAYMENT và hóa đơn thuê kỳ đầu. Giữ chỗ trong 24 giờ; Customer đọc, xác nhận điều khoản và thanh toán VNPay. Chỉ khi nhận thanh toán thành công đã xác thực mới kích hoạt hợp đồng 12 tháng. Chưa kích hoạt không tạo được phiếu nhập kho.
4. Admin xem, quản lý hợp đồng và biểu phí; hợp đồng mới không được tạo trùng với hợp đồng đang tồn tại theo điều kiện hệ thống.
5. Hợp đồng trả trước mới giữ nguyên gói và giá đã xác nhận trong thời hạn; chọn gói khác khi gia hạn. Yêu cầu nâng gói của hợp đồng cũ vẫn được kiểm tra dung tích khi áp dụng.
6. Gia hạn mở trong tháng cuối hợp đồng, bị chặn khi còn số dư hóa đơn chưa thanh toán. Hợp đồng kế tiếp bắt đầu ngay sau hợp đồng cũ, kéo dài 12 tháng.

### Gói và biểu phí

| Gói | Dung tích | Phí thuê mẫu mỗi tháng |
| --- | ---: | ---: |
| STANDARD | 100 m³ | 5.000.000đ |
| PRO | 500 m³ | 25.000.000đ |
| ENTERPRISE | 1.000 m³ | 50.000.000đ |

Đơn giá mẫu là 50.000đ/m³/tháng, tính trên toàn bộ dung tích đã đăng ký dù chưa sử dụng hết. Đây là dữ liệu giả định của project, đã gồm xử lý nhập/xuất tiêu chuẩn, chưa gồm VAT và vận chuyển. Thời hạn hợp đồng 12 tháng không có nghĩa giá hiển thị là giá cả năm; thanh toán theo hóa đơn tháng.

Giá mới cố định theo gói (50.000đ/m³/tháng). Hóa đơn thuê không thu riêng phí nhập/xuất; VAT demo 8% được tách rõ trước thanh toán. Kho cố định ba zone A/B/C, mỗi zone 2.000 m³, tổng 6.000 m³. BIN/RACK là mã vị trí, không có sức chứa riêng. Backend khóa kiểm tra dung tích hợp đồng để không bán vượt kho, kể cả hai người đăng ký đồng thời; hợp đồng chờ thanh toán hết hạn không còn giữ dung tích.

## 3. Nhập kho và kiểm đếm

1. Customer khai báo sản phẩm thuộc doanh nghiệp, có đơn vị và kích thước hợp lệ; gửi phiếu gồm SKU, số lượng dự kiến, ngày giờ và ghi chú. Admin cũng có thể tạo phiếu cho Customer.
2. Khi tạo phiếu, backend kiểm tra dữ liệu, quyền sở hữu sản phẩm, công nợ quá hạn và hạn mức dung tích Customer. Phiếu được tạo ở trạng thái SCHEDULED.
3. Khi hàng đến, Admin/Staff bắt đầu tiếp nhận: SCHEDULED → RECEIVING.
4. Nhân viên kiểm đếm, lưu số thực nhận, tình trạng, số hỏng và vị trí lưu kho. Dòng chênh lệch/hư hỏng có biên bản và ảnh đính kèm khi cần.
5. Khi xác nhận, backend kiểm tra số thực nhận các dòng, hạn mức Customer, sức chứa zone và BIN/Rack. Không đủ điều kiện thì giữ phiếu để điều chỉnh, chưa cộng tồn.
6. Xác nhận thành công: CONFIRMED, cập nhật tồn và lịch sử biến động.

Zone có sức chứa riêng; tổng sức chứa kho được cộng từ các zone, không lấy từ tổng hạn mức Customer. Hạn mức thuê và sức chứa thực tế là hai điều kiện độc lập. Kích thước SKU không được tùy ý thay đổi khi còn tồn hoặc có phiếu đang xử lý theo quy tắc hệ thống.

## 4. Xuất kho và giao nhận

### Customer tạo yêu cầu

- Chọn SKU và số lượng không vượt tồn khả dụng. Thông tin người nhận được điền từ hồ sơ và có thể chỉnh cho đơn này.
- Nhận tại kho: nhập tên và điện thoại người đến nhận; không yêu cầu địa chỉ giao, đơn vị giao hàng hay thu hộ.
- Giao hàng: chỉ định người nhận, điện thoại, địa chỉ và đơn vị vận chuyển. Có thể giao về doanh nghiệp, chi nhánh hoặc người mua của doanh nghiệp.
- Thu tiền hàng chỉ có hai lựa chọn: Không thu hộ tiền hàng hoặc Thu hộ COD.
- Không thu hộ: doanh nghiệp tự xử lý thanh toán với người nhận hoặc đơn không phát sinh tiền hàng; thông tin đã nhận tiền có thể ghi trong ghi chú. Không suy ra trạng thái thanh toán tiền hàng trong hệ thống kho.
- COD: nhập số tiền hàng cần thu lớn hơn 0. Nếu tên, điện thoại và địa chỉ trùng hồ sơ doanh nghiệp, hiện nhắc xác nhận; vẫn cho gửi nếu Customer đồng ý.
- Phí ship thanh toán trực tiếp với đơn vị vận chuyển, không nằm trong số tiền hàng COD. Hệ thống không tính hoặc đối soát phí ship.
- Đơn mới không dùng VNPay làm phương thức thu tiền hàng.

### Admin/Staff xử lý

1. Backend kiểm tra quyền sở hữu, tồn khả dụng và nợ quá hạn; tạo đơn PENDING và dành tồn cho đơn.
2. Bắt đầu soạn: PREPARING; tồn được trừ theo quy tắc xử lý và số thực soạn được đối chiếu với dữ liệu kiểm đếm.
3. Hoàn tất thông tin thực soạn và đóng gói: PACKED.
4. Đơn giao hàng: Staff nhập mã vận đơn, không được đổi đơn vị vận chuyển đã chọn; bàn giao → IN_DELIVERY → DELIVERED hoặc RETURNED.
5. Đơn nhận tại kho: từ PACKED xác nhận bàn giao trực tiếp → DELIVERED, hiển thị Đã nhận tại kho. Không đi qua bàn giao xe hoặc yêu cầu mã vận đơn.
6. Chi tiết/PDF nhận tại kho ghi Hình thức: Nhận tại kho; ĐVVC: Không có; Mã vận đơn: Không có.

Tất cả đơn được hiển thị trong danh sách xuất kho; không thu hộ và nhận tại kho không tạo giao dịch VNPay hoặc khoản COD. Hủy đơn, hoàn hàng và hoàn tồn phải tuân theo trạng thái được backend cho phép.

### COD

Chỉ đơn có tiền thu hộ mới nằm trong đối soát COD. Sau giao thành công, ghi nhận đã thu, Admin xác nhận đối soát. Giao diện hiện tại không tự cấn trừ COD vào hóa đơn dịch vụ. Việc chuyển trả tiền COD cho doanh nghiệp diễn ra ngoài phạm vi ghi nhận thanh toán trực tuyến của project; không tự coi đã chuyển tiền khi mới xác nhận thu.

## 5. Hóa đơn dịch vụ kho và VNPay

- Kỳ đầu tự tạo khi hoàn tất hồ sơ. Từ kỳ sau, Admin kiểm tra và phát hành kỳ thuê kế tiếp lấy từ hợp đồng; không nhập tay phí nhập/xuất. Mỗi kỳ trả trước, chỉ gồm tiền thuê và VAT.
- Hợp đồng mới tính kỳ theo ngày kích hoạt; ngày cuối tháng được xử lý bằng cách luôn cộng tháng từ mốc gốc. Hạn thanh toán là đầu kỳ. Khi phát hành, backend kiểm tra lại kỳ đã xem để hai Admin không vô tình phát hành hai kỳ khác nhau từ cùng một bản xem trước.
- Mỗi kỳ chỉ có một hóa đơn chưa hủy; backend khóa theo khách hàng và kiểm tra kỳ chồng lấn trước khi tạo. Chỉ được lập trước tối đa một kỳ kế tiếp. Khi mở lại form mà kỳ tiếp theo còn quá xa, nút phát hành bị khóa và hiển thị ngày có thể lập.
- Khi chọn doanh nghiệp còn hóa đơn chưa thanh toán hoặc quá hạn, form hiển thị cảnh báo tổng công nợ. Vẫn cho lập hóa đơn kỳ mới; không cộng lại công nợ cũ thành phí mới.
- Customer xem hóa đơn của mình và chọn thanh toán VNPay Sandbox. Số tiền giao dịch lấy từ tổng hóa đơn, không lấy từ tiền hàng đơn xuất.
- Backend xác thực chữ ký, số tiền và trạng thái giao dịch trong callback VNPay trước khi cập nhật SUCCESS và hóa đơn PAID. Callback lặp không xử lý thành công thêm lần nữa.
- Trên hosting, kết quả chính thức được xác nhận bằng IPN. Với profile Development, có luồng return fallback được kiểm tra như IPN để hỗ trợ localhost.
- Không tự đánh dấu hóa đơn đã thanh toán chỉ vì người dùng quay lại trang frontend. Thất bại, hủy hoặc đang chờ xác nhận không được coi là thanh toán thành công.

### Chuyển dữ liệu và triển khai

- DB mới: import docs/warehouse_db.sql vào database rỗng.
- DB đang dùng: sao lưu rồi chạy MỘT LẦN docs/migrations/20261208_02__prepaid_rental_capacity.sql trước khi deploy backend mới. Không import lại toàn bộ seed lên hosting đang có dữ liệu.
- Migration giữ hóa đơn, giao dịch, giá và dung tích hợp đồng cũ; không hạ khách ENTERPRISE 1.500 m³ xuống 1.000 m³. Các hợp đồng cũ gắn billing_mode LEGACY; hóa đơn cũ vẫn xem/tải được.
- Nếu có zone ngoài A/B/C hoặc lượng hàng hiện hữu vượt 2.000 m³/zone, migration dừng để xử lý dữ liệu trước.
- Khoản tiền ngân hàng báo thành công sau khi chỗ đã được bán lại không tự kích hoạt vượt sức chứa; hợp đồng chuyển PAYMENT_REVIEW để kho xử lý.
- Copy URL Customer sang trình duyệt chưa đăng nhập sẽ về trang giới thiệu khi API trả 401; không gọi logout/revoke để thu hồi phiên trình duyệt khác. Lỗi 5xx/mạng vẫn hiển thị lỗi và nút thử lại.

## 6. Email thông báo

| Sự kiện | Cách gửi |
| --- | --- |
| Đăng ký email khi yêu cầu xác minh được bật | Tự động gửi liên kết xác minh; cho yêu cầu gửi lại |
| Bàn giao vận chuyển, chuyển IN_DELIVERY | Tự động sau commit |
| Giao thành công hoặc đã nhận tại kho, chuyển DELIVERED | Tự động sau commit |
| VNPay xác nhận hóa đơn thanh toán thành công | Tự động gửi email mới có trạng thái Đã thanh toán, sau commit |
| Admin/Staff bấm gửi lại thông báo xuất kho | Thủ công |
| Admin bấm gửi email hóa đơn | Thủ công, nội dung theo trạng thái lúc gửi |

Email nghiệp vụ ưu tiên billing_email trong hồ sơ doanh nghiệp; nếu thiếu thì dùng email tài khoản Customer. Không tự gửi cho người nhận hàng. Email đã gửi giữ nguyên nội dung; thanh toán thành công tạo email mới, không sửa email Chưa thanh toán cũ. Callback thanh toán lặp không gửi lại thông báo tự động. Lỗi gửi được ghi nhận/chẩn đoán, không hoàn tác trạng thái thanh toán hoặc đơn xuất. Chức năng email thử nghiệm đã bỏ.

Local dùng SMTP theo cấu hình riêng; cloud dùng Gmail API qua HTTPS. Không đưa mật khẩu, OAuth secret hoặc refresh token lên Git.

## 7. Phân quyền

| Vai trò | Nhiệm vụ chính |
| --- | --- |
| Admin | Tài khoản, Customer, hợp đồng/biểu phí, kho và vị trí, nhập/xuất, phát hành hóa đơn, đối soát COD, báo cáo |
| Warehouse Staff | Tiếp nhận và kiểm đếm phiếu nhập; soạn/đóng gói/bàn giao đơn xuất; cập nhật vận đơn/trạng thái; tra cứu tồn và email theo quyền |
| Customer | Hồ sơ, sản phẩm thuộc doanh nghiệp, yêu cầu nhập/xuất, tồn kho, hóa đơn và thanh toán, lịch sử thông báo của mình |

Backend kiểm tra vai trò và quyền sở hữu ở API. Ẩn nút trên giao diện không thay thế kiểm tra quyền; Customer không được truy cập dữ liệu doanh nghiệp khác. Danh mục ba gói dịch vụ là thông tin công khai; gói của doanh nghiệp và dữ liệu hợp đồng vẫn yêu cầu xác thực/phân quyền.

## 8. Công nghệ và cấu hình

| Thành phần | Công nghệ |
| --- | --- |
| Frontend | React, Vite, Ant Design, React Router, Axios |
| Backend | Java 21, Spring Boot 4.1.1, Spring Security JWT/OAuth2 |
| Dữ liệu | MySQL; schema và migration SQL, Hibernate không tự sửa schema |
| PDF | JasperReports Library 7.1.1 và module jasperreports-pdf |
| Thanh toán | VNPay Sandbox |
| Email / file cloud | Gmail API / Supabase Storage private |
| Kiểm thử | JUnit, Mockito, MySQL integration; Vitest và Testing Library |
| Triển khai | Docker backend, Railway BE + MySQL, Vercel frontend |

Cấu hình cloud trong backend/src/main/resources/application-cloud.properties chỉ tham chiếu biến môi trường, được Docker chọn độc lập. File application.properties của máy local chứa cấu hình riêng và không đưa vào commit. File backend/.env.gmail chứa thông tin cấp quyền Gmail, đã được Git bỏ qua. Cấp quyền bằng node backend/scripts/gmail-authorize.mjs.

Hướng dẫn hosting: [DEPLOY_RAILWAY_VERCEL.md](docs/DEPLOY_RAILWAY_VERCEL.md).

JasperReports Library Community sử dụng LGPLv3; giữ thông tin giấy phép/bản quyền theo dependency khi phân phối. Jaspersoft Studio là công cụ thiết kế riêng, không phải dependency runtime trong project.

## 9. SQL và dữ liệu demo

- [warehouse_db.sql](docs/warehouse_db.sql): tạo database đầy đủ và dữ liệu mẫu, gồm thay đổi mới đến migration 20261208_01. Chỉ import cho database mới/reset vì script có xóa và tạo lại bảng.
- [verify_warehouse_seed.sql](docs/verify_warehouse_seed.sql): kiểm tra dữ liệu mẫu, các cột issues cần bằng 0.
- [migrations](docs/migrations): nâng cấp database đang dùng, chỉ áp dụng các migration chưa chạy. Không import lại snapshot để nâng cấp dữ liệu đang cần giữ.
- [Migration lựa chọn thu tiền hàng](docs/migrations/20261208_01__outbound_collection_instructions.sql): chuyển đơn VNPAY/nhãn cũ có COD bằng 0 sang NO_COLLECTION; không sửa giao dịch VNPay hóa đơn hoặc tự suy ra tiền hàng đã thanh toán.
- [Sơ đồ draw.io](docs/LUONG_NGHIEP_VU_LOGISTORAGE.drawio): năm trang mô tả đăng ký/hợp đồng, nhập kho, xuất kho và thanh toán.

Tài khoản demo: admin@example.com, staff@example.com, an@example.com, binh@example.com; mật khẩu seed SguDemo@2026. cuong@example.com được giữ khóa để demo công nợ. Đây là dữ liệu demo công khai, cần thay trước khi dùng thực tế. Địa chỉ example.com không nhận thư thật; đặt billing_email thành hộp thư bạn sở hữu để thử email.

Các giá trị NULL có ý nghĩa như phiếu chưa đếm, vận đơn chưa có, giao dịch chưa thành công vẫn được giữ. Không điền dữ liệu giả để biểu thị bước chưa hoàn thành là đã xong.

## 10. Chạy kiểm thử

### Backend trên Windows

Cần JDK 21 và MySQL Server đã cài (mysqld.exe, mysql.exe, mysqladmin.exe). Từ thư mục gốc:

~~~powershell
.\backend\test.ps1
~~~

Script tạo MySQL tạm trên cổng loopback riêng, nạp SQL vào warehouse_db_test, chạy clean verify với profile mysql-integration rồi dừng instance tạm. Không dùng mật khẩu hoặc dữ liệu MySQL của ứng dụng. Báo cáo JaCoCo: backend/target/site/jacoco/index.html.

Nếu dùng database test đã chuẩn bị, đặt DB_URL trỏ riêng warehouse_db_test, DB_USERNAME và DB_PASSWORD rồi chạy .\backend\test.ps1 -UseConfiguredDatabase. Chế độ này không tự nạp schema. Maven không bật profile mysql-integration sẽ bỏ qua các test MySQL có điều kiện.

### Frontend

~~~powershell
cd frontend
npm ci
npm run lint
npm run test:run
npm run build
~~~

Workflow CI dùng Node 22, Java 21 và MySQL 8.4. Test và build phải thành công; lint hiện là bước không chặn CI. Kết quả kiểm tra gần nhất ngày 08/12/2026: BE 499 test pass, FE 62 test pass. Đây là kết quả lần chạy tại thời điểm đó, không thay thế việc chạy lại sau thay đổi mới.
