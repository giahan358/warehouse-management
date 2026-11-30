# Kế hoạch kiểm thử Backend bằng Spring Test

## 1. Mục tiêu và phạm vi

Áp dụng Spring Test để kiểm tra các luồng nghiệp vụ quan trọng của hệ thống kho: request/response, validation, phân quyền, thay đổi tồn kho, tính tiền và transaction.

Đây là checklist rút gọn, giữ đủ 12 nhóm chức năng. Một dòng checklist có thể cần nhiều dữ liệu đầu vào; không quy định mỗi dòng bắt buộc là một phương thức test. Test đã có và đúng nghiệp vụ thì sử dụng lại, không viết trùng.

Tài liệu này là kế hoạch cần thực hiện, không phải báo cáo các test đã chạy thành công. Không đặt ngưỡng coverage 85% khi đề bài chưa yêu cầu. Phạm vi và minh chứng cần đối chiếu tiêu chí giảng viên.

## 2. Phân công theo tài liệu BE

Nguồn: [Phân công và hợp đồng API BE V3](danh_sach_api_BE_phan_cong_v3.md).

| Thành viên | Phần được giao trong tài liệu gốc | Nhóm test bên dưới |
| --- | --- | --- |
| BE1 — Huy Kỳ | 2.1 Auth/tài khoản/khách hàng; 2.2 Sản phẩm/tồn kho; 2.3 Nhập kho; 2.8 Danh mục chung | Nhóm 1, 2, 4, 5, 6; danh mục chung ở nhóm 11 |
| BE2 — Tuấn Minh | 2.4 Xuất kho; 2.5 Hóa đơn/VNPay/COD; 2.6 Dashboard; 2.7 Email thông báo | Nhóm 7, 8, 9, 10; email và dashboard ở nhóm 11 |
| Cả hai | Kiểm tra phân quyền và hợp đồng API của module mình phụ trách | Nhóm 3 và 12; test transaction của nghiệp vụ tương ứng |

Email xác minh đăng ký thuộc BE1. Email thông báo đơn xuất và hóa đơn thuộc BE2. BE1 phụ trách JWT/cấu hình bảo mật chung; BE2 kiểm tra quyền trên các API thuộc module BE2.

## 3. Công cụ và cách dùng

Project hiện dùng Java 21, Spring Boot 4.1.1 và đã có các dependency test trong backend/pom.xml. Kiểm tra dependency sẵn có trước khi thêm thư viện.

| Loại test | Công cụ nên dùng | Dùng cho |
| --- | --- | --- |
| Unit test | JUnit Jupiter, Mockito, AssertJ; @ExtendWith(MockitoExtension.class), @Mock | Logic service, tính tiền, thay đổi trạng thái và dữ liệu, nhánh lỗi nghiệp vụ; không khởi động Spring |
| Test API qua Spring MVC | @WebMvcTest + MockMvc + @MockitoBean; spring-security-test | Request/response, validation, 401/403, quyền gọi API; mock các dependency cần thiết |
| Test tích hợp | @SpringBootTest + @AutoConfigureMockMvc + MySQL test riêng | Một số luồng đi qua API/service/repository, truy vấn SQL và rollback transaction |
| Dữ liệu test | @Sql hoặc fixture/setup/cleanup | Chuẩn bị dữ liệu nhỏ, biết trước kết quả, chạy độc lập và lặp lại được |

Với Spring Boot 4, ví dụ import phù hợp:

```java
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
```

Lưu ý khi viết:

- Dùng @MockitoBean để thay bean trong Spring context; @Mock dùng cho unit test Mockito. Không sao chép ví dụ @MockBean cũ vào project.
- @WebMvcTest cần nạp cấu hình bảo mật và các dependency liên quan của project. Không tắt security filter ở các test phân quyền.
- Project dùng SessionPrincipal riêng. Fixture xác thực phải tạo đúng principal/quyền; chỉ dùng @WithMockUser có thể chưa đủ với endpoint đọc principal hoặc interceptor kiểm tra hồ sơ. Test JWT thực cần kiểm tra thêm converter/decoder, chữ ký và hạn token.
- Gọi trực tiếp service bằng Mockito không chứng minh được rollback, khóa DB hay @PreAuthorize. Các kiểm tra đó cần đi qua Spring phù hợp.
- Với test rollback, xác minh dữ liệu sau request/service thất bại trong một transaction mới để không che lỗi bằng transaction của chính bài test.
- Mock JavaMailSender và dữ liệu Google/VNPay trong bộ test tự động. Không bắt buộc kết nối SMTP, Google hoặc thanh toán thật.
- Dùng warehouse_db_test, nạp schema/migration tương ứng; không chạy test ghi dữ liệu vào DB dev đang sử dụng. Không commit mật khẩu thật.
- JaCoCo được dùng để tạo báo cáo coverage backend khi chạy `mvnw clean verify`; chưa đặt ngưỡng coverage bắt buộc. Testcontainers không bắt buộc cho kế hoạch rút gọn này.

## 4. Checklist 12 nhóm cần test

### Nhóm 1. Đăng ký, xác minh email và đăng nhập — BE1

Công cụ: JUnit + Mockito cho AuthService/EmailVerificationService; MockMvc cho validation và response của AuthController.

- [ ] Đăng ký hợp lệ tạo Customer, hash mật khẩu, chưa xác minh và chưa có hồ sơ; email trùng bị chặn.
- [ ] Xác minh đúng thành công; token sai/hết hạn/đã dùng bị từ chối; GET mở link không tự tiêu thụ token.
- [ ] Đăng nhập đúng thành công; sai mật khẩu, tài khoản chưa xác minh hoặc LOCKED bị chặn đúng mã lỗi.
- [ ] Gửi lại xác minh tuân thủ khoảng chờ; SMTP lỗi được xử lý, không để lại trạng thái đăng ký dở dang ngoài quy tắc transaction.

### Nhóm 2. Google OAuth, JWT và mật khẩu — BE1

Công cụ: Mockito cho logic Google và mật khẩu; Spring Test/MockMvc kết hợp kiểm tra JWT thực cho xác thực API.

- [ ] Google đăng nhập đúng tài khoản và giữ role đã có; email Google chưa xác minh hoặc tài khoản LOCKED bị chặn.
- [ ] JWT hợp lệ gọi API được; sai chữ ký/hết hạn bị chặn; tài khoản vừa bị khóa không tiếp tục dùng token còn hạn được.
- [ ] Đổi mật khẩu cần đúng mật khẩu cũ; thành công thì mật khẩu mới dùng được, mật khẩu cũ không dùng được.
- [ ] /auth/dev-login chỉ tồn tại ở profile dev. Logout theo hợp đồng hiện tại không thu hồi ngay JWT đã cấp.

### Nhóm 3. Phân quyền và quyền sở hữu — BE1 + BE2

Công cụ: MockMvc có security thật; Mockito bổ sung cho logic kiểm tra chủ sở hữu ở service.

BE1 kiểm tra auth, users, customers, products, inventory, inbound và meta. BE2 kiểm tra outbound, invoices, payments, COD, dashboard và email.

- [ ] Chưa đăng nhập gọi API được bảo vệ trả 401; sai role trả 403; role được phép gọi thành công.
- [ ] Staff không quản lý tài khoản, lập hóa đơn hoặc xác nhận COD; Customer không thực hiện kiểm đếm/soạn/bàn giao kho.
- [ ] Customer A không xem/sửa dữ liệu Customer B qua ID hoặc bằng cách truyền customerId vào bộ lọc.
- [ ] Customer chưa có hồ sơ vẫn đăng nhập và xem /auth/me được, nhưng API nghiệp vụ kho trả CUSTOMER_PROFILE_REQUIRED.

Lỗi sở hữu có thể là 403 hoặc 404 tùy hợp đồng endpoint; không ép mọi module trả cùng một mã. BE1 kiểm tra cơ chế chặn thiếu hồ sơ chung; BE2 kiểm tra nó được áp dụng trên API BE2.

### Nhóm 4. Tài khoản và hồ sơ khách hàng — BE1

Công cụ: Mockito cho UserServiceImpl/CustomerServiceImpl; MockMvc cho validation và quyền Admin/Customer.

- [ ] Admin tạo Staff hợp lệ; mật khẩu được hash; email trùng hoặc yêu cầu tạo Admin qua API Staff bị từ chối.
- [ ] Khóa tài khoản cần lý do; Admin không tự khóa mình; mở khóa cập nhật đúng trạng thái và lý do.
- [ ] Hồ sơ chỉ gắn với tài khoản Customer chưa có hồ sơ; không tạo trùng hoặc gắn Staff/Admin.
- [ ] Customer không sửa hạn mức/gói dịch vụ qua API cá nhân; Admin không giảm dung tích dưới phần đã lưu và đặt chỗ. Tính đúng remainingM3/usedPercent, gồm trường hợp capacityM3 bằng 0.

### Nhóm 5. Sản phẩm và tồn kho — BE1

Công cụ: Mockito cho logic service; MockMvc cho DTO validation; MySQL test riêng cho các phép lọc/thống kê tồn bằng native SQL.

- [ ] Tạo/sửa sản phẩm hợp lệ, tính đúng thể tích; SKU trùng trong cùng khách hoặc kích thước không hợp lệ bị chặn.
- [ ] Tăng kích thước làm tổng thể tích lưu trữ và đặt chỗ vượt hạn mức bị từ chối; sản phẩm HIDDEN không dùng cho phiếu/đơn mới.
- [ ] available = quantity - allocatedQuantity; kiểm tra mốc 0/100/101 và hạn sử dụng 20 ngày; ưu tiên OUT_OF_STOCK → NEAR_EXPIRY → LOW → SAFE.
- [ ] Thống kê tồn khớp dữ liệu test; chuyển vị trí kệ hợp lệ không làm đổi quantity/allocatedQuantity, vị trí sai bị từ chối.

### Nhóm 6. Nhập kho — BE1

Công cụ: Mockito cho InboundReceiptServiceImpl; MockMvc cho quyền/validation; SpringBootTest + MySQL cho confirm và rollback.

Luồng chính: SCHEDULED → RECEIVING → CONFIRMED.

- [ ] Tạo phiếu hợp lệ; sản phẩm sai chủ/ẩn, số lượng không hợp lệ, vượt sức chứa hoặc khách nợ OVERDUE bị chặn. Thể tích đặt vừa đủ hạn mức được chấp nhận.
- [ ] Sửa item/lịch theo trạng thái cho phép; không xóa item cuối; thêm/tăng số lượng phải kiểm tra lại sức chứa.
- [ ] Chỉ kiểm đếm khi RECEIVING; lưu toàn phiếu phải đủ item, không trùng; quét barcode đúng cộng đúng số lượng, barcode sai bị từ chối.
- [ ] Confirm cộng đúng tồn và tạo dòng inventory nếu chưa có; chưa đếm đủ hoặc confirm lần hai bị chặn. Hủy ở trạng thái cho phép giải phóng sức chứa đặt chỗ, không hủy phiếu CONFIRMED.

Dữ liệu kiểm tra: khai 200, hàng đạt actualQuantity = 196, hàng hỏng damagedQuantity = 4 → tồn tăng 196, thiếu 0, hỏng 4. Không trừ hàng hỏng thêm lần nữa. Kiểm tra biên bản trả đúng totalShortage/totalDamaged theo hợp đồng hiện tại.

### Nhóm 7. Xuất kho — BE2

Công cụ: Mockito cho OutboundOrderServiceImpl; MockMvc cho quyền/validation; SpringBootTest + MySQL cho transaction và tồn kho.

Luồng chính: PENDING → PREPARING → PACKED → IN_DELIVERY → DELIVERED hoặc RETURNED; hủy chỉ khi PENDING.

- [ ] Tạo đơn giữ đúng hàng; thiếu tồn, sản phẩm sai chủ/ẩn hoặc khách nợ OVERDUE bị chặn. COD yêu cầu codAmount > 0; VNPAY có codAmount = 0 hoặc bỏ trống; không chấp nhận hãng GHTK.
- [ ] Bắt đầu soạn trừ đúng quantity và allocatedQuantity; chỉnh quantityActual hoàn/trừ đúng chênh lệch; số âm/vượt yêu cầu hoặc thiếu tồn khi tăng lại bị từ chối.
- [ ] Đóng gói/bàn giao/giao thành công chỉ từ trạng thái hợp lệ; vận đơn chỉ cập nhật khi PACKED/IN_DELIVERY; biên bản bàn giao trả đúng hàng và số lượng thực soạn.
- [ ] Hủy PENDING giải phóng phần giữ; hoàn hàng cộng đúng quantityActual; thao tác lặp không cộng/trừ thêm. Bàn giao đơn COD đặt PENDING_RECONCILE, đơn không COD giữ NONE.

Ví dụ: tồn 100, giữ 0 → đặt 10: tồn 100/giữ 10 → soạn: tồn 90/giữ 0 → giảm thực soạn còn 8: tồn 92 → hoàn 8: tồn 100.

### Nhóm 8. Hóa đơn và quá hạn — BE2

Công cụ: Mockito cho InvoiceServiceImpl/InvoiceOverdueScheduler; MockMvc cho validation; MySQL test riêng cho chọn hóa đơn và thống kê.

- [ ] Lập hóa đơn tính đúng dòng phí, VAT, làm tròn và tổng tiền; dữ liệu phí/VAT/kỳ sai bị từ chối; đơn xuất gắn hóa đơn phải cùng Customer.
- [ ] Chỉ hủy hóa đơn UNPAID/OVERDUE chưa có payment SUCCESS; Customer chỉ xem hóa đơn của mình; hóa đơn hiện tại được chọn đúng theo hạn thanh toán.
- [ ] Job chỉ đổi UNPAID đã quá dueDate sang OVERDUE, không đổi hóa đơn đến hạn hôm nay/đã trả/đã hủy; nợ quá hạn chặn tạo phiếu nhập/đơn xuất nhưng vẫn cho thanh toán.

BE2 chuẩn bị dữ liệu hóa đơn OVERDUE; BE1 kiểm tra chặn nhập kho, BE2 kiểm tra chặn xuất kho.

### Nhóm 9. VNPay — BE2

Công cụ: Mockito cho PaymentServiceImpl; MockMvc cho callback; SpringBootTest + MySQL cho xử lý payment/invoice nguyên tử. Dùng tham số ký bằng khóa test, không gọi thanh toán thật.

- [ ] Tạo link cho đúng chủ hóa đơn chưa thanh toán, dùng số tiền do BE lấy từ hóa đơn; thiếu cấu hình được xử lý có kiểm soát.
- [ ] IPN đúng chữ ký/số tiền và mã 00 cập nhật payment SUCCESS, invoice PAID; chữ ký/số tiền sai không cập nhật; mã thất bại như 24 không đánh dấu hóa đơn PAID.
- [ ] IPN lặp hoặc đến sau khi hóa đơn đã thanh toán COD không ghi nhận trùng; trang return không tự xác nhận thanh toán; mock IPN bị chặn ngoài môi trường/quyền cho phép.

Phản hồi IPN hiện dùng mã giao thức như 97, 04, 01, 02; không mặc định tất cả lỗi IPN đều là HTTP 400.

### Nhóm 10. COD — BE2

Công cụ: Mockito cho logic PaymentServiceImpl; MockMvc cho quyền Admin; SpringBootTest + MySQL cho cấn trừ nhiều hóa đơn và rollback.

- [ ] Chỉ Admin thao tác; ghi nhận COLLECTED phải đúng trạng thái giao hàng/COD; xác nhận yêu cầu đơn DELIVERED và COD COLLECTED.
- [ ] Hóa đơn cấn trừ cùng Customer, chưa thanh toán, không trùng ID; tổng vượt COD bị COD_OFFSET_EXCEEDED. Không chọn hóa đơn thì tiền còn lại bằng COD.
- [ ] Xác nhận tạo đúng payment COD SUCCESS, hóa đơn PAID và tiền còn lại; xác nhận lại không tạo thêm. VNPay PENDING liên quan chuyển FAILED; một hóa đơn lỗi thì rollback toàn bộ.

Ví dụ: COD 1.000.000, cấn 300.000 + 200.000 → offsetTotal = 500.000, remainingAmount = 500.000. Chuyển tiền còn lại ngoài hệ thống không nằm trong test API.

### Nhóm 11. Email, dashboard và danh mục chung — chia theo module

BE2 — email và dashboard. Công cụ: Mockito mock JavaMailSender; MockMvc cho quyền; SpringBootTest cho listener AFTER_COMMIT và rollback; MySQL test riêng cho số liệu tổng hợp.

- [ ] Email chọn billingEmail, nếu thiếu thì dùng email tài khoản; gửi thành công lưu SENT, lỗi lưu FAILED đúng người nhận/nội dung.
- [ ] Email bàn giao gửi sau commit, rollback không gửi; SMTP lỗi không hủy kết quả bàn giao đã commit; lịch sử chỉ cho đúng vai trò/chủ sở hữu.
- [ ] Dashboard khớp dữ liệu test, đúng phạm vi Customer; hàng đợi Staff đúng tác vụ; lọc thời gian/nhóm ngày-tuần và trường hợp dữ liệu rỗng hoạt động đúng. Sức chứa zone chưa cấu hình không gây chia cho 0.

BE1 — danh mục dùng chung. Công cụ: MockMvc.

- [ ] /meta/options yêu cầu đăng nhập, trả đúng các enum đang hỗ trợ; carriers không chứa GHTK.

### Nhóm 12. Phân trang, bộ lọc và lỗi API — BE1 + BE2

Mỗi bạn kiểm tra các API thuộc module đã được giao. Công cụ: MockMvc cho hợp đồng HTTP; MySQL test riêng để kiểm tra kết quả truy vấn thật.

- [ ] Bộ lọc và phân trang trả đúng content/page/size/totalElements/totalPages; kiểm tra dữ liệu rỗng và trang vượt số trang. Chỉ test các bộ lọc endpoint thực sự hỗ trợ.
- [ ] Request thiếu trường/sai kiểu/giá trị không hợp lệ trả đúng HTTP status và error.code; response không lộ password hash/token xác minh/stack trace.
- [ ] Request thất bại không ghi dữ liệu dở dang. Chọn ít nhất một tình huống rollback cho mỗi phía: BE1 confirm nhập nhiều dòng lỗi giữa chừng; BE2 tạo đơn nhiều SKU bị thiếu tồn hoặc cấn trừ COD có hóa đơn không hợp lệ.

## 5. Cách triển khai vừa sức và minh chứng đề tài

1. Rà các test đang có trong backend/src/test/java; dùng lại hoặc bổ sung theo checklist, không xóa test hiện có để giảm phạm vi.
2. Làm trước nhập kho (BE1), xuất kho (BE2), phân quyền của hai phía và một vài test transaction với DB riêng.
3. Bổ sung các nhóm còn lại theo phần được giao; dùng dữ liệu có tham số cho các trường hợp tương tự để giảm viết lặp.
4. Không cần thêm Kafka, RabbitMQ, WebFlux, Kubernetes hoặc Testcontainers để áp dụng Spring Test cho phạm vi này.
5. Khi báo cáo, trình bày các test đã chạy, kết quả và lỗi đã phát hiện; không ghi các mục chưa triển khai là đã hoàn thành.

Minh chứng nên có: một test API thành công; một test validation/nghiệp vụ sai; một test 401/403; một test kiểm tra đúng thay đổi tồn kho; một test rollback qua Spring và DB. Mockito bổ trợ kiểm tra logic; các test API/integration mới thể hiện việc chạy qua Spring.

## 6. Chạy test và tiêu chí hoàn thành

Từ thư mục backend, PowerShell trên Windows:

```powershell
# Chạy toàn bộ test
.\mvnw.cmd test

# Chạy riêng một class (thay bằng tên class đã tạo)
.\mvnw.cmd "-Dtest=TenClassTest" test

# Kiểm tra trước khi push, cùng mục tiêu Maven của CI
.\mvnw.cmd -B -ntp verify
```

Các test cần DB phải trỏ DB_URL/DB_USERNAME/DB_PASSWORD vào schema test có schema/migration phù hợp; cấu hình qua môi trường local hoặc cấu hình test riêng. Unit test Mockito không cần MySQL. Các test MySQL concurrency hiện có cần mysql.integration.url để được chạy; nếu thiếu thì sẽ bị skip, không tính là đã kiểm tra concurrency thành công.

Một test hoàn thành khi:

- Có dữ liệu đầu vào và kết quả mong đợi rõ ràng, kiểm tra được trạng thái/dữ liệu quan trọng.
- Chạy độc lập, lặp lại được, không phụ thuộc dữ liệu dev hoặc thứ tự test.
- Với API: kiểm tra status, error.code hoặc các trường response quan trọng.
- Với nghiệp vụ: kiểm tra con số/trạng thái và không cập nhật sai khi thất bại.
- Test chạy thành công; báo cáo phân biệt rõ passed, failed và skipped.

Tham khảo cách viết chi tiết trong [HUONG_DAN_VIET_TEST.md](HUONG_DAN_VIET_TEST.md). Nếu ví dụ tổng quát khác cấu trúc project, dùng package, DTO, mã lỗi và API đang triển khai; nếu hợp đồng và code lệch nhau thì ghi nhận để xác nhận nghiệp vụ, không sửa kỳ vọng chỉ nhằm làm test xanh.
