# Danh sách API đề xuất bổ sung cho Admin/Staff

> Tài liệu đề xuất, chưa phải API đã triển khai. Phạm vi là giao diện Admin/Staff; không thay đổi API hoặc luồng giao diện Customer. Base URL: `http://localhost:8080/api/v1`. API yêu cầu đăng nhập dùng JWT Bearer.

## Quy ước

- Response theo envelope hiện tại của dự án (`success`, `data`, `message`; lỗi nằm trong `error`).
- Danh sách dùng phân trang `page`, `size`; ngày giờ dùng ISO 8601; tiền dùng `BigDecimal` VND.
- Thay đổi schema qua migration và cập nhật schema khởi tạo; không sửa DB chạy trực tiếp.
- Các endpoint đánh dấu **Cập nhật** là endpoint hiện có cần mở rộng request/response hoặc nghiệp vụ, không tạo đường dẫn trùng.

## 1. Zone và sức chứa kho

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/warehouse-zones` | Query `activeOnly?`, `keyword?`, `page`, `size` | Danh sách `{id, zoneCode, name, capacityM3, usedM3, usedPercent, allowedCategories, status}` | Admin, Staff |
| POST `/warehouse-zones` | `{zoneCode, name, capacityM3, allowedCategories?}` | Zone mới | Admin |
| GET `/warehouse-zones/{id}` | Path `id` | Chi tiết zone và sức chứa đang dùng | Admin, Staff |
| PUT `/warehouse-zones/{id}` | `{name, capacityM3, allowedCategories?}` | Zone đã cập nhật | Admin |
| PATCH `/warehouse-zones/{id}/status` | `{status: "ACTIVE" \| "INACTIVE"}` | Trạng thái mới | Admin |

Quy tắc: `zoneCode` duy nhất; không cho giảm sức chứa thấp hơn lượng đang chiếm dụng; không cho ngừng zone còn hàng đang lưu. Cập nhật `PATCH /inventory/{id}/location` hiện có để kiểm tra zone đích tồn tại và đang hoạt động.

## 2. Biểu phí dịch vụ

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/service-tariffs` | Query `serviceType?`, `status?`, `effectiveOn?`, `page`, `size` | Danh sách biểu phí, đơn vị tính, giá và thời hạn hiệu lực | Admin |
| POST `/service-tariffs` | `{code, name, serviceType, unit, unitPrice, effectiveFrom, effectiveTo?}` | Biểu phí mới | Admin |
| GET `/service-tariffs/{id}` | Path `id` | Chi tiết biểu phí | Admin |
| PUT `/service-tariffs/{id}` | Cùng cấu trúc tạo; chỉ cho sửa khi chưa dùng hóa đơn nào | Biểu phí đã cập nhật | Admin |
| PATCH `/service-tariffs/{id}/status` | `{status: "ACTIVE" \| "INACTIVE"}` | Trạng thái mới | Admin |
| **Cập nhật** POST `/invoices` | Mỗi dòng nhận `{tariffId, quantity}`; BE tra đơn giá theo thời điểm tính phí. Nếu cho phép giá thủ công, giới hạn theo quyền và yêu cầu `overrideReason`. | Hóa đơn gồm snapshot `{tariffCode, tariffName, unit, quantity, unitPrice, lineAmount}` | Admin |

Quy tắc: không sửa ngược đơn giá đã lưu trên hóa đơn. Giá của hóa đơn được chụp tại thời điểm tạo; cập nhật biểu phí chỉ áp dụng cho hóa đơn sau này. `POST /invoices` đã tồn tại, chỉ mở rộng hợp đồng request/response.

## 3. Lưu ma trận phân quyền

`GET /users/permission-matrix` hiện có thể giữ để đọc ma trận. Bổ sung API ghi cấu hình theo role:

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| PUT `/roles/{role}/permissions` | `{permissions: ["inventory.read", "inbound.count", ...]}`; `role` là `ADMIN` hoặc `WAREHOUSE_STAFF` | `{role, permissions, updatedAt}` | Admin |

BE cần lưu role-permission trong DB và áp dụng kiểm tra permission tại các endpoint nghiệp vụ. Không chỉ lưu lựa chọn ở FE. Nếu nghiệp vụ chỉ dùng hai role cố định, có thể không triển khai API này và để ma trận chỉ xem.

## 4. Tài khoản

Không đề xuất API xóa tài khoản trong phạm vi hiện tại. Giữ API hiện có `PATCH /users/{id}/status` để Admin khóa/mở khóa; lưu người thao tác, thời điểm và lý do thay đổi trạng thái để tra cứu.

## 5. Hợp đồng khách hàng

Các API dưới đây chỉ dành cho màn hình quản lý khách hàng của Admin; không thay đổi màn hình Customer.

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/customers/{customerId}/contracts` | Query `page`, `size` | Lịch sử hợp đồng, gói dịch vụ, sức chứa, ngày bắt đầu/kết thúc, trạng thái | Admin |
| POST `/customers/{customerId}/contracts` | `{servicePackage, capacityM3, startDate, endDate, tariffId?}` | Hợp đồng mới | Admin |
| GET `/customers/{customerId}/contracts/{contractId}` | Path IDs | Chi tiết hợp đồng | Admin |
| POST `/customers/{customerId}/contracts/{contractId}/renew` | `{months? , startDate?, endDate?, servicePackage?, capacityM3?, tariffId?}` | Hợp đồng sau gia hạn và bản ghi lịch sử | Admin |

Quy tắc: kiểm tra hợp đồng thuộc đúng khách hàng; giữ lịch sử cũ; không ghi đè thời hạn/gói đã áp dụng cho hóa đơn trước đó. `months` chỉ dùng khi nghiệp vụ thống nhất cách gia hạn theo tháng.

## 6. Phiếu kiểm kê

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/inventory-audits` | Query `status?`, `zone?`, `keyword?`, `page`, `size` | Danh sách phiếu kiểm kê | Admin, Staff |
| POST `/inventory-audits` | `{name, type: "FULL" \| "ROLLING", zone?, productIds?}` | Phiếu `DRAFT` gồm các dòng SKU và số lượng hệ thống tại lúc tạo | Admin |
| GET `/inventory-audits/{id}` | Path `id` | Phiếu và danh sách dòng `{productId, sku, systemQuantity, countedQuantity, variance}` | Admin, Staff |
| PATCH `/inventory-audits/{id}/start` | Không có hoặc `{assigneeId?}` | Phiếu chuyển sang `COUNTING` | Admin, Staff |
| PUT `/inventory-audits/{id}/items/{itemId}/count` | `{countedQuantity, note?}` | Dòng kiểm kê đã ghi nhận | Staff, Admin |
| POST `/inventory-audits/{id}/confirm` | `{note?}` | Phiếu `CONFIRMED`, kết quả điều chỉnh tồn | Admin |
| PATCH `/inventory-audits/{id}/cancel` | `{reason}` | Phiếu `CANCELLED` | Admin |

Quy tắc: khi tạo phiếu, chụp số lượng hệ thống làm mốc; khi xác nhận, tính chênh lệch trong transaction và ghi sổ biến động tồn. Không điều chỉnh `inventory.quantity` khi mới lưu số đếm.

## 7. Lịch sử biến động tồn kho

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/inventory/{productId}/movements` | Query `from?`, `to?`, `type?`, `page`, `size` | Danh sách `{id, occurredAt, type, quantityDelta, quantityBefore, quantityAfter, referenceType, referenceId, actorName, note}` | Admin, Staff |

BE cần tạo ledger chỉ ghi thêm và ghi nhận mọi nguồn làm đổi tồn: xác nhận nhập, xử lý xuất/hoàn hàng, xác nhận kiểm kê và nghiệp vụ điều chỉnh được cho phép. `PATCH /inventory/{id}/location` hiện có nên ghi sự kiện chuyển vị trí; sự kiện này không làm thay đổi số lượng.

## 8. Thuộc tính mở rộng khi tạo SKU

Không tạo endpoint mới. **Cập nhật** các endpoint hiện có `POST /products`, `PUT /products/{id}` và response của `GET /products`, `GET /products/{id}` để lưu và trả các trường form đang có:

`weightKg`, `palletFactor`, `masterCarton`, `preferredZone`, `trackExpiry`, `expiryWarningDays` (form hiện đặt là `warnDays`), `fragile`, `minStock`, `maxStock`.

Migration phải bổ sung cột phù hợp; DTO kiểm tra kiểu và giới hạn. FE gửi đúng tên trường thống nhất. Nếu cần bắt hạn dùng theo từng lô, bổ sung `lotCode`, `manufacturedAt`, `expiryDate` ở dòng phiếu nhập và lưu hạn dùng theo tồn/lô; không lưu `expiryDate` chung trên SKU.

## 9. IPN VNPay giả lập

Không tạo endpoint mới. Endpoint `POST /payments/vnpay/ipn/mock` hiện có cần được giới hạn ở profile `dev` hoặc cấu hình kiểm thử riêng, không được xử lý giao dịch thật ở profile chạy chính thức. Giao diện Admin vận hành bỏ nút giả lập; nếu cần, đặt công cụ test ở màn hình dev và ghi rõ giao dịch giả lập.

## 10. Nháp phiếu nhập kho Admin

Không thay đổi các luồng Customer. Tạo nháp riêng cho Admin để không xung đột với `PUT /inbound-receipts/{id}` hiện tại.

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/inbound-receipts/drafts` | Query `page`, `size` | Danh sách nháp do Admin tạo | Admin |
| POST `/inbound-receipts/drafts` | Payload nháp gồm `customerId`, trường phiếu đã nhập và `items?`; cho phép thiếu trường bắt buộc của phiếu chính thức | Nháp mới, trạng thái `DRAFT` | Admin |
| GET `/inbound-receipts/drafts/{id}` | Path `id` | Nội dung nháp | Admin |
| PUT `/inbound-receipts/drafts/{id}` | Payload nháp cập nhật | Nháp đã lưu | Admin |
| POST `/inbound-receipts/drafts/{id}/submit` | Không có | Phiếu nhập chính thức `SCHEDULED` | Admin |
| DELETE `/inbound-receipts/drafts/{id}` | Path `id` | Xác nhận xóa nháp | Admin |

Khi submit, BE validate dữ liệu bắt buộc, khách hàng, SKU và sức chứa rồi chuyển nháp thành phiếu chính thức trong transaction. Nháp không đặt chỗ sức chứa và không thay đổi tồn kho. Có thể bổ sung Staff xem nháp nếu quy trình kho yêu cầu.

## Thứ tự triển khai đề xuất

1. Thuộc tính SKU và API zone; chúng cung cấp dữ liệu chuẩn cho vị trí và bảo quản.
2. Ledger biến động tồn kho và phiếu kiểm kê; kiểm kê xác nhận phải ghi ledger.
3. Nháp phiếu nhập Admin.
4. Biểu phí và liên kết đơn giá vào `POST /invoices`.
5. Lịch sử hợp đồng.
6. Phân quyền tùy chỉnh chỉ khi hệ thống thật sự cần quyền khác nhau ngoài role cố định.
7. Giới hạn IPN giả lập theo môi trường trước khi triển khai production.
