# Hướng dẫn viết và chạy test theo project hiện tại

Tài liệu này hướng dẫn cách viết test. Phạm vi cần làm và người phụ trách nằm trong [KE_HOACH_TEST_BE_SPRING.md](KE_HOACH_TEST_BE_SPRING.md); quy tắc nghiệp vụ lấy từ [hợp đồng API BE](danh_sach_api_BE_phan_cong_v3.md).

Giữ và sử dụng lại test hiện có; thêm các tình huống còn thiếu, không viết trùng. Các đoạn code dưới đây là ví dụ đề xuất theo API/class hiện tại, không phải các file test đã được tạo hoặc kết quả đã chạy thành công.

## 1. Chuẩn bị database test và kiểm tra transaction

### 1.1. Chuẩn bị database riêng

Các test SpringBootTest hiện nạp datasource; Hibernate ddl-auto=none nên schema phải có trước. Đề xuất database warehouse_db_test, dùng schema/migration phù hợp với code.

Quan trọng: docs/warehouse_db.sql có CREATE DATABASE/USE warehouse_db và DROP TABLE. Chọn schema test trong Workbench rồi chạy nguyên file vẫn có thể chuyển về warehouse_db và xóa bảng dev. Muốn khởi tạo test, dùng bản sao dành cho test và đổi cả CREATE DATABASE/USE sang warehouse_db_test trước khi chạy. Không đổi schema gốc của nhóm chỉ để chạy test local. Khi đã có schema test, dùng migration cần thiết để nâng cấp; không nạp lại script DROP nếu muốn giữ dữ liệu.

Trong PowerShell từ thư mục project, cấu hình cho đúng phiên terminal:

```powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/warehouse_db_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8'
$env:DB_USERNAME = 'root'
# Đặt DB_PASSWORD bằng mật khẩu MySQL local trong Environment variables.
# Đặt JWT_SECRET bằng khóa test riêng, tối thiểu 32 byte UTF-8.
```

Nếu chạy bằng nút Run test trong IntelliJ, đặt cùng biến môi trường trong cấu hình JUnit/Maven test đó; biến ở cấu hình Run BE không tự áp dụng sang mọi cấu hình test/terminal.

Có thể dùng application-test.properties trong src/test/resources và @ActiveProfiles("test") khi nhóm bổ sung file này. Hiện không giả định file đó đã tồn tại. Không nhầm profile test với dev và không commit secret thật.

### 1.2. Cách kiểm tra rollback

- Chuẩn bị dữ liệu có chủ đích trong schema test, ví dụ đơn xuất có SKU đầu đủ tồn và SKU sau thiếu tồn.
- Gọi API bằng MockMvc hoặc service bean được Spring inject, giữ repository/DB thật.
- Xác nhận request thất bại và đọc lại dữ liệu bằng transaction mới: không có đơn dở dang, allocated của SKU đầu không tăng.
- Dọn fixture để test chạy lại được; dùng dữ liệu riêng và @Sql/setup/cleanup phù hợp.
- Không chỉ dùng @Transactional trên test rồi kết luận service rollback đúng: transaction bao ngoài của test có thể che hành vi của transaction nghiệp vụ.
- Test email AFTER_COMMIT cần transaction thật sự commit; test luôn rollback ở cuối sẽ không thể hiện được luồng gửi sau commit.
- Với native SQL MySQL, dùng MySQL test. Nếu dùng DataJpaTest, cấu hình không tự thay datasource bằng embedded DB; không giả định H2 chạy được mọi truy vấn MySQL.

Hai test InboundCapacityMysqlConcurrencyTest hiện kiểm tra khóa/isolation bằng bảng test riêng. Chúng bị skip nếu không có system property mysql.integration.url; không tính skip là pass kiểm thử đồng thời nghiệp vụ.

## 2. Công nghệ đang có

| Phần | Cấu hình hiện tại | Công cụ test |
| --- | --- | --- |
| BE | Java 21, Spring Boot 4.1.1, Maven Wrapper | JUnit Jupiter, Mockito, AssertJ, Spring Test, MockMvc, spring-security-test |
| Database | MySQL, Hibernate ddl-auto=none | Schema riêng cho test; SpringBootTest hoặc DataJpaTest khi cần kiểm tra SQL |
| FE | React + Vite, JavaScript/JSX, Ant Design | Vitest, React Testing Library, jsdom, user-event |

backend/pom.xml đã có các starter test: spring-boot-starter-data-jpa-test, spring-boot-starter-security-oauth2-client-test, spring-boot-starter-security-test, spring-boot-starter-validation-test và spring-boot-starter-webmvc-test. Không cần thêm lại các dependency từ ví dụ Spring Boot phiên bản cũ.

frontend/package.json, vite.config.js và src/test/setup.js đã cấu hình test. Không cần chuyển sang TypeScript hoặc cài lại thư viện nếu đã cài dependency theo lockfile.

Coverage 85% không phải yêu cầu mặc định của Spring Test. Backend đã cấu hình JaCoCo để tạo báo cáo coverage; hiện chưa đặt ngưỡng pass/fail. FE tập trung test luồng nghiệp vụ bằng Vitest, chưa đo coverage FE. Testcontainers/E2E không nằm trong phạm vi mặc định.

## 3. Chọn loại test

| Điều muốn kiểm tra | Nên dùng | Có cần MySQL? |
| --- | --- | --- |
| Logic service, tính tiền, thay đổi số lượng/trạng thái và nhánh lỗi | JUnit + Mockito; tạo service thực, mock repository | Không |
| Request/response, validation và xử lý lỗi qua HTTP | MockMvc với WebMvcTest hoặc SpringBootTest | Tùy cách nạp context |
| Role, chủ sở hữu, interceptor hồ sơ khách | MockMvc có cấu hình security và principal đúng của project | Có thể mock các dependency hoặc dùng DB test |
| Transaction, rollback và native SQL MySQL | SpringBootTest + MySQL test riêng; không mock repository cần kiểm tra | Có |
| Repository JPA | DataJpaTest và datasource MySQL test phù hợp | Có nếu cần hành vi MySQL |

- @Mock tạo mock cho unit test; @InjectMocks chỉ khởi tạo class cụ thể, không khởi tạo interface. Ví dụ dùng OutboundOrderServiceImpl, không dùng interface OutboundOrderService làm đối tượng được inject.
- @MockitoBean thay bean trong Spring context. Spring Boot 4 dùng annotation này; không dùng @MockBean trong ví dụ mới.
- Không dùng SpringBootTest cho mọi unit test: nạp toàn bộ context làm test chậm và kéo theo datasource.
- Gọi trực tiếp một service mới tạo bằng constructor không kiểm tra được transaction proxy hoặc quyền @PreAuthorize.
- MockMvc không chỉ dùng cho 401/403; còn kiểm tra mapping, DTO validation, JSON và error.code.

## 4. Đặt file ở đâu

Backend dùng package gốc com.warehouse, không dùng com.example.warehouse. File test mới đặt trong backend/src/test/java theo package của module.

Các file hiện có để tham khảo:

```text
backend/src/test/java/com/warehouse/
├── WarehouseApplicationTests.java
├── auth/controller/AuthControllerEmailVerificationTest.java
├── auth/service/AuthServiceEmailVerificationTest.java
├── auth/service/EmailVerificationServiceTest.java
└── inbound/InboundCapacityMysqlConcurrencyTest.java
```

Tên file đề xuất khi bổ sung:

```text
backend/src/test/java/com/warehouse/
├── inbound/service/InboundReceiptServiceImplTest.java
├── outbound/service/OutboundOrderServiceImplTest.java
├── invoice/service/InvoiceServiceImplTest.java
├── payment/service/PaymentServiceImplTest.java
└── auth/controller/AuthApiValidationTest.java
```

Đây là vị trí đề xuất, không phải tất cả các file đều đã tồn tại. Logic COD nằm trong PaymentServiceImpl; không có CodService riêng để sao chép ví dụ cũ. Không giả định enum OutboundStatus có hàm canMoveTo hoặc project có FeeProperties; hiện quy tắc chuyển trạng thái và tính tiền được kiểm tra qua service thực.

Frontend dùng .test.js cho hàm thuần, .test.jsx cho component. Có thể đặt cạnh file được test hoặc trong src/test theo cách test hiện có. Không đổi đuôi sang .ts/.tsx khi project chưa dùng TypeScript.

## 5. Viết unit test BE bằng Mockito

Mỗi test chuẩn bị dữ liệu, gọi hàm và kiểm tra hành vi/kết quả. Ví dụ dưới đây dùng đúng confirm(Long id, String email), enum InboundStatus và repository findByIdForUpdate đang có.

File đề xuất: backend/src/test/java/com/warehouse/inbound/service/InboundReceiptServiceImplTest.java.

```java
package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.InboundStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inbound.model.InboundReceipt;
import com.warehouse.inbound.repository.InboundReceiptItemRepository;
import com.warehouse.inbound.repository.InboundReceiptRepository;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class InboundReceiptServiceImplTest {
    @Test
    void confirmedReceiptCannotIncreaseInventoryAgain() {
        var receipts = mock(InboundReceiptRepository.class);
        var inventory = mock(InventoryRepository.class);
        var receipt = new InboundReceipt();
        receipt.setStatus(InboundStatus.CONFIRMED);
        when(receipts.findByIdForUpdate(1L)).thenReturn(Optional.of(receipt));

        var service = new InboundReceiptServiceImpl(
                receipts,
                mock(InboundReceiptItemRepository.class),
                mock(CustomerRepository.class),
                mock(ProductRepository.class),
                mock(UserRepository.class),
                inventory,
                mock(InvoiceRepository.class));

        BusinessException error = assertThrows(
                BusinessException.class,
                () -> service.confirm(1L, "staff@example.com"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("INVALID_RECEIPT_STATUS", error.getCode());
        verifyNoInteractions(inventory);
    }
}
```

Test này chứng minh phiếu đã CONFIRMED bị chặn trước khi gọi inventory; chưa chứng minh hai request đồng thời chỉ cộng một lần hoặc rollback SQL. Hai việc đó cần test tích hợp.

Quy tắc viết assertion:

- BusinessException có getCode() và getStatus(); không tìm mã lỗi bằng hasMessageContaining nếu message chỉ là câu tiếng Việt.
- So sánh giá trị BigDecimal bằng AssertJ isEqualByComparingTo hoặc compareTo, tránh nhầm khác scale với equals.
- Khi test thành công, kiểm tra số lượng/trạng thái thực sự; chỉ verify(repository.save(...)) chưa đủ chứng minh tính đúng.
- Khi test thất bại, kiểm tra dữ liệu không đổi hoặc thao tác ghi liên quan không được gọi.
- Chỉ stub các dependency bài test cần; không mock tràn lan hoặc kiểm tra mọi thứ tự gọi nội bộ.

## 6. Test API bằng Spring và MockMvc

Có hai lựa chọn:

1. WebMvcTest giới hạn ở controller, dùng MockitoBean cho dependency. Phải nạp đủ cấu hình security, error handler và interceptor liên quan. Không giả định chỉ import SecurityConfig là đủ vì cấu hình hiện tại có dependency OAuth2/JWT riêng.
2. SpringBootTest + AutoConfigureMockMvc nạp cấu hình ứng dụng thật, dễ bám cách WarehouseApplicationTests đang làm; cần MySQL test được cấu hình trước.

Ví dụ sau dùng lựa chọn 2 để kiểm tra envelope lỗi/validation. File đề xuất: backend/src/test/java/com/warehouse/auth/controller/AuthApiValidationTest.java.

```java
package com.warehouse.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.auth.service.AuthService;
import com.warehouse.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
    "app.jwt.secret=test-only-secret-with-at-least-32-bytes",
    "app.google.oauth-enabled=false"
})
@AutoConfigureMockMvc
class AuthApiValidationTest {
    @Autowired MockMvc mvc;
    @MockitoBean AuthService authService;

    @Test
    void missingLoginFieldsReturnValidationError() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(authService);
    }

    @Test
    void invalidCredentialsUseTheApiErrorEnvelope() throws Exception {
        when(authService.login(any())).thenThrow(new BusinessException(
                HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Thông tin sai"));

        mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"customer@example.com\",\"password\":\"wrong\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void protectedEndpointRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/users"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }
}
```

Ví dụ mock AuthService để cô lập hợp đồng HTTP, không chứng minh kiểm tra mật khẩu thật. Logic mật khẩu cần unit test với PasswordEncoder thật hoặc mock đúng mục đích; test xuyên suốt không thay AuthService/repository bằng mock.

Import cần dùng nếu chọn slice controller:

```java
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
```

Lưu ý security của project:

- Backend dùng role ADMIN, WAREHOUSE_STAFF, CUSTOMER; không dùng STAFF thay WAREHOUSE_STAFF trong JWT/authority.
- Controller/interceptor đọc SessionPrincipal(String subject, UserRole role). subject của principal này đang là email; JWT sub do JwtService phát là userId và converter tra tài khoản để tạo principal. Không coi hai giá trị này là một.
- @WithMockUser đủ cho một số kiểm tra role nhưng không tự tạo SessionPrincipal. Endpoint dùng @AuthenticationPrincipal SessionPrincipal hoặc kiểm tra hồ sơ cần fixture đúng principal và stub/dữ liệu User/Customer tương ứng.
- Có thể dùng SecurityMockMvcRequestPostProcessors.authentication(...) với Authentication chứa SessionPrincipal và authority ROLE_<role> cho test role/chủ sở hữu. Cách này bỏ qua xác minh chữ ký JWT, nên cần test riêng decoder/converter khi kiểm tra token.
- Không dùng addFilters=false để làm test security chạy xanh.
- Customer A truy cập tài nguyên B có thể trả 403 hoặc 404 tùy endpoint; assertion theo hợp đồng thật, không ép tất cả về 403.
- Nếu kỳ vọng đúng nghiệp vụ nhưng code trả sai, ghi nhận lỗi và sửa nguyên nhân; không sửa expectation chỉ để test qua.

## 7. Các quy tắc nghiệp vụ dễ viết test sai

| Phần | Kỳ vọng đúng với project |
| --- | --- |
| Nhập kho | actualQuantity là hàng đạt; confirm cộng đúng actualQuantity, damagedQuantity lưu riêng, không trừ thêm lần nữa |
| Biên bản nhập | Khai 200, đạt 196, hỏng 4: tồn tăng 196; totalShortage=0, totalDamaged=4 |
| Xuất kho | Tạo đơn tăng allocated; bắt đầu soạn giảm quantity và allocated; giảm thực soạn hoàn chênh lệch; hoàn hàng cộng quantityActual |
| Trạng thái xuất | PENDING → PREPARING → PACKED → IN_DELIVERY → DELIVERED/RETURNED; hủy chỉ từ PENDING |
| COD | Chỉ Admin xác nhận; đúng trạng thái DELIVERED/COLLECTED; hóa đơn cùng Customer, chưa trả; cấn trừ không vượt COD |
| VNPay IPN | Mã phản hồi giao thức như 97/04/01/02; không khẳng định mọi lỗi chữ ký/số tiền trả HTTP 400 |
| Logout | Không có cơ chế thu hồi ngay JWT đã cấp; không kỳ vọng token cũ tự mất hiệu lực sau logout |
| Tồn kho | Trạng thái SQL có ưu tiên OUT_OF_STOCK → NEAR_EXPIRY → LOW → SAFE; cần test cả biên số lượng và HSD |

Danh sách chi tiết và phân công BE1/BE2 nằm trong KE_HOACH_TEST_BE_SPRING.md, không sao chép checklist dài vào hai tài liệu.

## 8. Frontend: dùng cấu hình JavaScript hiện có

Phần FE là bổ sung cho nhóm, không bắt buộc để demo đề tài Spring Test BE.

Cấu hình thực tế trong frontend/vite.config.js:

```js
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    setupFiles: './src/test/setup.js',
    globals: true,
  },
})
```

src/test/setup.js đã có jest-dom, ResizeObserver và matchMedia cho Ant Design. Dùng lại file này; không tạo setup.ts hoặc đổi vite.config.js thành .ts. Cảnh báo jsdom về getComputedStyle pseudo-element cần phân biệt với assertion thực sự thất bại.

### 8.1. Ví dụ test hàm tồn kho đang có

File đề xuất: frontend/src/utils/stockStatus.test.js.

```js
import { describe, expect, it } from 'vitest'
import { getAvailable } from './stockStatus'

describe('getAvailable', () => {
  it('trừ phần tạm giữ khỏi tồn thực tế', () => {
    expect(getAvailable({ onHand: 100, allocated: 25 })).toBe(75)
  })

  it('không có số lượng thì trả 0', () => {
    expect(getAvailable({})).toBe(0)
  })
})
```

Đây là kiểm tra tính toán FE; test SQL trạng thái tồn của BE vẫn cần riêng. Không giả định FE tự tính được hạn sử dụng nếu hàm không có chức năng đó.

### 8.2. Test route và component

- Tham khảo src/test/CustomerPortal.test.jsx đang render App và spy axiosClient.get để trả response theo envelope { data: { success: true, data, ... } }.
- ProtectedRoute không nhận prop allow/user; nó đọc isAuthenticated/isLoading từ useAuth và trả Outlet hoặc Navigate. Khi test, mock module AuthContext hoặc bọc bằng provider/fixture phù hợp.
- RoleRoute nhận allow, đọc user từ useAuth. Không gộp ProtectedRoute và RoleRoute thành API component không có thật.
- Route thực tế: /login là cổng Admin/Staff; /customer/login là cổng Customer; /customer/overview là dashboard Customer. Test /login phải kỳ vọng cổng nội bộ, không mặc định điều hướng sang dashboard Customer.
- Khi render component cần router, dùng MemoryRouter; App đã có BrowserRouter nên không bọc thêm router thứ hai.
- Dùng userEvent.setup() và await thao tác; chờ phản hồi bất đồng bộ bằng findBy... hoặc waitFor. Sau test cleanup và vi.restoreAllMocks(); nếu thay storage thì khôi phục/dọn storage tương ứng.
- Với test dữ liệu API, cấu hình chế độ API/mocks đúng mục đích và trả đủ các request mà component thật gọi; không trộn dữ liệu mẫu với expectation API.
- Ưu tiên tìm phần tử bằng role/label; mock API thay vì gọi server thật trong unit/component test.

### 8.3. Checklist luồng giao diện chính theo role

Viết test theo thứ tự ưu tiên dưới đây. Đây là checklist cho luồng người dùng và hợp đồng giao diện; chỉ thêm test cho thao tác đang có trên UI/API hiện tại. Nếu luồng hoặc trạng thái đã đổi, đối chiếu AppRoutes, page/component và hợp đồng API trước khi chốt expectation. Không biến nhãn UI thành quy tắc backend nếu API không cam kết điều đó.

#### Customer

1. **Đăng ký và vào cổng Customer:** đăng ký email, hiển thị đúng bước tiếp theo theo cấu hình môi trường; đăng nhập Customer và điều hướng vào portal. Nút Google chỉ xuất hiện ở cổng Customer. Cổng `/login` là cho Admin/Staff.
2. **Chặn nghiệp vụ khi thiếu hồ sơ:** tài khoản chưa có hồ sơ doanh nghiệp thấy hướng dẫn hoàn tất hồ sơ; sau khi lưu hồ sơ thành công mới vào được các chức năng kho. Kiểm tra lỗi API được hiển thị và không làm mất dữ liệu form.
3. **Lịch nhập:** tạo phiếu với sản phẩm/số lượng hợp lệ; xem danh sách và chi tiết; sửa hoặc hủy khi còn `SCHEDULED`; khi kho đã bắt đầu tiếp nhận thì không còn thao tác sửa/hủy. Với biên bản chênh lệch, nút xem ảnh mở ảnh ở lớp trên modal biên bản và xử lý trường hợp không có ảnh/lỗi tải.
4. **Yêu cầu xuất:** chọn hình thức giao hàng; khi chọn nhận tại kho thì địa chỉ và phương thức thanh toán không bắt buộc/được vô hiệu hóa theo UI; khi giao qua đơn vị vận chuyển thì validate thông tin bắt buộc. Kiểm tra gửi API thành công, lỗi validation và tồn kho không đủ.
5. **Sản phẩm và hóa đơn:** tạo/sửa/ẩn-hiện sản phẩm theo phản hồi API; lỗi khi sản phẩm đang được dùng trong nghiệp vụ phải hiện thông báo tiếng Việt. Kiểm tra danh sách/chi tiết hóa đơn, bắt đầu thanh toán VNPay và màn hình kết quả thành công/hủy/thất bại theo dữ liệu callback.
6. **Thông báo và tài khoản:** số chưa đọc khớp response API; mở chuông thấy nội dung và liên kết lịch sử thông báo/email đúng thiết kế; menu tài khoản có đổi mật khẩu/đăng xuất.

#### Staff

1. **Quyền và điều hướng:** Staff vào được các trang vận hành; không vào được trang chỉ dành Admin. Kiểm tra phiên chưa đăng nhập được chuyển về cổng đăng nhập phù hợp.
2. **Tiếp nhận và kiểm đếm nhập kho:** phiếu chưa có Dock yêu cầu chọn Dock khi check-in; phiếu đã gán Dock hiển thị Dock hiện tại. Kiểm tra số đếm, hàng hỏng/thiếu, ảnh đính kèm và chọn BIN/Rack cho SKU; thao tác lưu/ xác nhận cập nhật trạng thái theo response.
3. **Phiếu đã hoàn tất:** vẫn xem được phiếu kiểm đếm nhưng các nút `+1`, `+10` và nhập số thực đếm bị disabled; không gửi request ghi nhận đếm khi thao tác bị khóa.
4. **Xuất kho và tồn kho:** kiểm tra các thao tác chuẩn bị/đóng gói/bàn giao/giao thành công hoặc hoàn hàng theo trạng thái cho phép; bảng tra cứu tồn và bộ lọc hiển thị dữ liệu API, không dùng dữ liệu mock.
5. **Thông báo và lịch sử email:** badge chuông hiển thị số chưa đọc; mở chuông và vào trang lịch sử email hoạt động, có trạng thái tải/rỗng/lỗi.

#### Admin

1. **Quyền quản trị:** truy cập được trang quản lý khách hàng, SKU, hóa đơn, người dùng và danh mục cấu hình; kiểm tra thao tác bị từ chối nếu API trả 403. Admin/Staff đăng nhập nội bộ, không dùng Google.
2. **Khách hàng và tài khoản:** tạo/sửa/xem hồ sơ khách hàng; khóa/mở khóa tài khoản ở trang quản lý tài khoản; không hiển thị thao tác khóa ở trang quản lý hồ sơ khách hàng nếu đã bỏ khỏi UI.
3. **SKU và cấu hình kho:** tạo/sửa/ẩn-hiện SKU; kiểm tra lỗi API được hiển thị bằng tiếng Việt. Với zone, BIN/Rack, phương tiện và biểu phí, kiểm tra danh sách từ API, chọn/lưu thành công và trạng thái rỗng/lỗi.
4. **Duyệt và hóa đơn:** duyệt/từ chối phiếu nhập theo trạng thái hiện tại; lập hóa đơn với các dòng phí, xem chi tiết/in hóa đơn; không hiển thị thao tác giả lập hoặc trường giao dịch không có dữ liệu.
5. **Thông báo và lịch sử email:** badge chuông và nội dung menu lấy từ API, điều hướng đến lịch sử email đúng trang.

#### Cách tổ chức và tiêu chí pass

- Ưu tiên trước các ca **đúng quyền/sai quyền**, **thành công**, **validation**, **API lỗi**, **loading/rỗng** cho từng luồng; không cần test từng pixel hoặc từng getter.
- Dùng `userEvent` để thao tác như người dùng; mock API module ở cấp test và kiểm tra payload/request quan trọng cũng như kết quả hiển thị. Không gọi MySQL, VNPay, Google OAuth hoặc email thật trong component test.
- Kiểm tra disabled/loading để bảo đảm thao tác không gửi API; dùng `waitFor`/`findBy...` cho cập nhật bất đồng bộ.
- Test FE xác nhận giao diện gửi/hiển thị đúng hợp đồng API; quyền, transaction, tính tồn kho và trạng thái cuối cùng vẫn cần test BE tương ứng.
- Không đặt ngưỡng coverage FE cứng ở giai đoạn đầu. Hoàn thành các luồng ưu tiên và bảo đảm toàn bộ test hiện có chạy pass trước; có thể đo coverage sau khi checklist chính đã ổn định.
- Coverage BE được JaCoCo tạo khi chạy `verify`; ưu tiên đọc cột Line làm chỉ số chung và xem Branch riêng cho service nghiệp vụ. Đây là báo cáo, chưa phải ngưỡng làm CI fail.

## 9. Lệnh chạy theo project

### BE trong PowerShell

Từ thư mục project, chuyển vào backend; nếu terminal đã ở backend thì không cd thêm.

```powershell
cd S:\warehouse-management\backend

# Chạy toàn bộ
.\mvnw.cmd test

# Chạy class đang có
.\mvnw.cmd '-Dtest=AuthServiceEmailVerificationTest' test

# Chạy một phương thức đang có
.\mvnw.cmd '-Dtest=WarehouseApplicationTests#updatingInboundItemRejectsHiddenProduct' test

# Kiểm tra trước push, cùng mục tiêu Maven verify của CI
.\mvnw.cmd -B -ntp clean verify
```

Lệnh `clean verify` chạy test và tạo báo cáo JaCoCo tại `backend/target/site/jacoco/index.html` (HTML) và `backend/target/site/jacoco/jacoco.xml` (XML). Trên GitHub Actions, tải artifact `backend-jacoco-report` trong trang run để xem báo cáo HTML. Chỉ số Line là coverage dòng lệnh; Branch là coverage nhánh điều kiện. Chưa đặt ngưỡng coverage bắt buộc.

JUnit test có thể chạy bằng biểu tượng Run cạnh class/phương thức trong IntelliJ. Chọn JDK 21 và biến môi trường datasource cho cấu hình test; Terminal cần JAVA_HOME/PATH riêng nếu chưa nhận Java. Không cần mở server BE ở cổng 8080 để chạy MockMvc.

Trên Linux/CI, dùng `./mvnw -B -ntp clean verify`. Theo dõi báo cáo `backend/target/surefire-reports`, phân biệt tests/failures/errors/skipped. Maven verify hiện chạy các test có tên *Test và *Tests qua Surefire; tên *IT cần cấu hình riêng nếu muốn tự chạy bằng Failsafe, không tự giả định đã có.

Chạy hai bài MySQL concurrency hiện có (dùng datasource test):

```powershell
# Đặt ba property vào biến MAVEN_OPTS tạm của phiên terminal.
# Thay giá trị placeholder trước khi chạy; không commit mật khẩu.
$env:MAVEN_OPTS = '-Dmysql.integration.url=jdbc:mysql://localhost:3306/warehouse_db_test -Dmysql.integration.username=root -Dmysql.integration.password=<mat-khau-local>'
.\mvnw.cmd '-Dtest=InboundCapacityMysqlConcurrencyTest' test
```

Ví dụ MAVEN_OPTS trên dành cho mật khẩu không chứa khoảng trắng; nếu mật khẩu có ký tự đặc biệt hoặc cần giữ MAVEN_OPTS cũ, đặt từng property trong VM options của cấu hình test IntelliJ. Sau chạy, khôi phục MAVEN_OPTS của phiên terminal nếu đã có giá trị trước đó. Các property này dành riêng bài concurrency, khác DB_URL/DB_PASSWORD của Spring datasource.

### FE trong Terminal VS Code

```powershell
cd S:\warehouse-management\frontend

# Chạy toàn bộ một lần (script đúng trong package.json)
npm run test:run

# Chạy riêng file đang có
npm run test:run -- src/test/CustomerPortal.test.jsx

# Chế độ theo dõi thay đổi
npm test

# Kiểm tra build; lint chạy riêng
npm run build
npm run lint
```

Không thay script test hiện có thành cấu hình khác chỉ để khớp ví dụ. Nếu môi trường mới chưa có dependency, dùng npm ci theo package-lock.json.

## 10. Quy ước và hoàn thành công việc

- Tên test mô tả hành vi; mỗi test kiểm tra một tình huống với các assertion liên quan.
- Mỗi module bắt đầu bằng một ca thành công và các lỗi có ảnh hưởng dữ liệu/phân quyền.
- Giữ các test hiện có; chỉ sửa test khi kỳ vọng cũ đã sai so với nghiệp vụ được xác nhận.
- Không cần test mọi getter/setter hoặc chi tiết nội bộ. DTO validation vẫn cần kiểm tra qua API; controller mỏng vẫn có thể cần test HTTP/security.
- Test mới phải chạy độc lập, lặp lại được, không phụ thuộc dữ liệu dev, thứ tự chạy hay dịch vụ email/thanh toán thật.
- Chuẩn bị fixture và cấu hình có thể tốn thời gian; không mặc định mỗi service chỉ cần 15–30 phút.
- Trước commit: chạy test liên quan, rồi verify khi môi trường đủ điều kiện; ghi rõ phần nào pass/fail/skip/chưa chạy.
- Chỉ stage các file test/tài liệu/code sửa đúng phạm vi; không đưa application.properties chứa thay đổi mật khẩu/secret local vào commit.

Tài liệu này đã được đối chiếu với class, cấu hình và chữ ký phương thức hiện tại; các ví dụ mới trong Markdown chưa tự trở thành test chạy trong repo. Khi áp dụng, chạy theo lệnh trên để xác nhận với môi trường của từng thành viên.
