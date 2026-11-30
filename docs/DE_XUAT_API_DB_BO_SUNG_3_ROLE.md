# Đề xuất API và Database cần bổ sung cho Admin, Staff, Customer

> **Trạng thái:** Tài liệu phân tích/đề xuất ban đầu; các mục P0/P1 đã được triển khai tiếp trong nhánh hiện tại ở backend, frontend và migration. Migration chưa tự chạy trên MySQL; cần áp dụng `backend/migrations/20261130_01__workflow_extensions_and_refresh_tokens.sql` trước khi chạy các API mới. Nội dung phân tích ban đầu đối chiếu code tại thời điểm 30/11/2026.
>
> **Cập nhật triển khai:** Đã bổ sung zone + sức chứa, thuộc tính SKU, ledger, kiểm kê, biểu phí/snapshot hóa đơn, hợp đồng/liên hệ, thông báo, nháp ASN cho Admin/Customer, Dock/loại xe, file đính kèm biên bản và refresh token. Mục phân quyền tùy chỉnh giữ nguyên role cố định theo khuyến nghị; giám sát VNPay dùng danh sách giao dịch hiện có và đã bỏ nhãn “Realtime” giả. Zone/biểu phí mẫu trong migration ở trạng thái `INACTIVE` để Admin chủ động kích hoạt.
>
> **Phạm vi:** Các luồng chính của ba giao diện Admin, Staff và Customer; những nút/khung hiện có nhưng chưa có API hoặc đang hiển thị dữ liệu placeholder; đề xuất bảng và cột DB cần thêm. Không đề xuất API xóa tài khoản vì nghiệp vụ hiện tại giữ khóa/mở khóa.

## 1. Quy ước

- Base URL: `http://localhost:8080/api/v1`.
- API cần đăng nhập dùng `Authorization: Bearer <JWT>`; response theo envelope hiện có (`success`, `data`, `message`), lỗi theo `error`.
- Danh sách dùng `page`, `size`, `sort`; thời điểm ISO 8601 theo múi giờ nghiệp vụ; ngày không có giờ dùng `YYYY-MM-DD`; tiền dùng `BigDecimal` VND.
- API đánh dấu **Mở rộng** là đường dẫn đã tồn tại, chỉ cần mở rộng request/response hoặc nghiệp vụ. Không tạo endpoint trùng.
- Schema thay đổi bằng migration, đồng bộ `docs/warehouse_db.sql`; không sửa database đang chạy trực tiếp.
- Mọi dữ liệu Customer phải được giới hạn bằng `customer_id` lấy từ JWT ở backend, không tin `customerId` do FE tự gửi.
- Bản ghi tài chính và tồn kho phải giữ snapshot/lịch sử. Không ghi đè dữ liệu giao dịch cũ khi biểu phí/hợp đồng thay đổi.

## 2. Tóm tắt hiện trạng và mức ưu tiên

| Ưu tiên | Hạng mục | Hiện trạng | Hướng xử lý |
| --- | --- | --- | --- |
| P0 | Zone và vị trí kho | Có API xem mức sử dụng theo zone và API đổi `locationCode`; chưa có danh mục zone/capacity CRUD; zone trong form SKU không được gửi/lưu | Thêm `warehouse_zones`; mở rộng Product/Inventory; Staff chọn Dock/zone có mã rõ ràng |
| P0 | Thuộc tính bảo quản SKU và hạn dùng | Backend chỉ lưu thuộc tính SKU cơ bản; các trường trọng lượng, zone phù hợp, theo dõi hạn dùng, cảnh báo, quy cách và ngưỡng tồn trên form Admin bị bỏ khỏi payload | Chọn thuộc tính thực sự cần; mở rộng DB/DTO/API trước, sau đó giữ đúng các trường được lưu |
| P0 | Sổ biến động tồn kho | Không có API ledger; nút lịch sử tồn kho bị vô hiệu hóa | Tạo `inventory_movements`, ghi tự động từ mọi nghiệp vụ tăng/giảm tồn và cung cấp API đọc |
| P0 | Phiếu kiểm kê | Không có API; nút tạo phiếu bị vô hiệu hóa | Tạo API và bảng kiểm kê; khi xác nhận mới điều chỉnh tồn và ghi ledger |
| P1 | Biểu phí | Hóa đơn có API, nhưng Admin nhập đơn giá thủ công; chưa có quản lý biểu phí/hiệu lực | Thêm `service_tariffs`; gắn tariff vào hóa đơn và lưu snapshot đơn giá |
| P1 | Hợp đồng | Hồ sơ khách hàng có hạn mức và gói, chưa có bản ghi hợp đồng/lịch sử gia hạn; drawer chi tiết đang hiển thị placeholder | Thêm `customer_contracts` và APIs; dựng lại tab chi tiết từ dữ liệu thật |
| P1 | ASN: Dock và bản nháp | API bắt đầu tiếp nhận đã nhận `dockCode`, nhưng FE chưa chọn/gửi Dock hữu dụng; bản nháp Admin nằm trong localStorage | Mở rộng POST ASN để nhận Dock; thêm API và bảng nháp nếu cần đồng bộ giữa máy |
| P1 | Phân trang/lọc Admin/Staff | Nhiều trang tải `page=0,size=100`, lọc/phân trang ở FE dù API hỗ trợ server-side | Nối bộ lọc và phân trang với API hiện có; không cần bảng/API mới |
| P2 | Thông báo trong ứng dụng | Customer badge đếm tổng email; chuông Staff không có tác vụ; API email history không cho Staff | Nếu cần unread notifications, tạo `user_notifications`, không dùng email history làm inbox |
| P2 | Giám sát IPN và xuất chứng từ | Khung Admin ghi “Realtime” nhưng dữ liệu là danh sách payments; một số nút In chỉ hiện toast | Hoặc đổi UI dùng API sẵn có, hoặc thêm log callback/xuất file khi nghiệp vụ yêu cầu |
| Đã xử lý ở FE | Tốc độ đơn Hỏa tốc/Thường | Backend không có trường tốc độ giao hàng; bộ lọc đã được bỏ khỏi Staff và không còn được FE tự gán | Không cần API ở thời điểm hiện tại. Chỉ bổ sung nếu nghiệp vụ sau này yêu cầu phân loại tốc độ |

### Các luồng chính đã có endpoint

Đăng nhập/xác minh email; hồ sơ Customer; sản phẩm cơ bản; tồn kho và summary; lịch/phiếu nhập và kiểm đếm; đơn xuất và chuyển trạng thái; hóa đơn; thanh toán VNPay/IPN; COD; email giao dịch đều có endpoint chính. Vì vậy danh sách dưới tập trung vào phần thiếu hoặc lệch, không tạo lại các API đã có.

## 3. Admin và Staff: zone, vị trí và sức chứa kho

### 3.1 API đề xuất

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/warehouse-zones` | `activeOnly?`, `keyword?`, `page`, `size` | `{id, zoneCode, name, status, capacityM3, usedM3, usedPercent, storageCondition, allowedCategories[]}` | Admin, Staff |
| POST `/warehouse-zones` | `{zoneCode, name, capacityM3, storageCondition?, allowedCategories?}` | Zone vừa tạo | Admin |
| GET `/warehouse-zones/{id}` | Path `id` | Chi tiết zone và dung lượng đang sử dụng | Admin, Staff |
| PUT `/warehouse-zones/{id}` | `{name, capacityM3, storageCondition?, allowedCategories?}` | Zone đã cập nhật | Admin |
| PATCH `/warehouse-zones/{id}/status` | `{status: "ACTIVE" \| "INACTIVE"}` | Trạng thái mới | Admin |
| **Mở rộng** PATCH `/inventory/{id}/location` | Hiện có `{locationCode}`; đề xuất `{zoneId, locationCode}` hoặc xác thực zone từ mã vị trí | Vị trí kho mới; zone phải tồn tại và ACTIVE | Admin, Staff |

`GET /dashboard/admin/zone-usage` hiện tại chỉ phục vụ số liệu sử dụng, không thay thế CRUD danh mục zone.

### 3.2 Database đề xuất

**Bảng mới `warehouse_zones`**

| Cột | Kiểu gợi ý | Mục đích / ràng buộc |
| --- | --- | --- |
| `id` | `BIGINT PK AUTO_INCREMENT` | Khóa chính |
| `zone_code` | `VARCHAR(30) NOT NULL UNIQUE` | Mã ổn định, ví dụ `A`, `COLD-01` |
| `name` | `VARCHAR(120) NOT NULL` | Tên hiển thị |
| `capacity_m3` | `DECIMAL(12,3) NOT NULL` | Sức chứa; phải `>= 0` |
| `storage_condition` | `VARCHAR(100) NULL` | Ví dụ nhiệt độ/điều kiện bảo quản |
| `status` | `VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'` | `ACTIVE`, `INACTIVE` |
| `created_by`, `updated_by` | `BIGINT NULL` | User thao tác; FK `users.id` |
| `created_at`, `updated_at` | `DATETIME NOT NULL` | Thời điểm tạo/cập nhật |

Nếu một zone hỗ trợ nhiều category, tạo bảng **`warehouse_zone_categories`** với `zone_id`, `category`, unique `(zone_id, category)` thay vì lưu chuỗi phân cách trong một cột.

**Mở rộng `inventory`**

- Thêm `zone_id BIGINT NULL`, FK `warehouse_zones.id`, index `(zone_id, location_code)`.
- Giữ `location_code` làm mã bin/rack cụ thể. Khi migration, map zone từ `location_code` hiện có nếu quy ước mã vị trí đáng tin cậy; các dòng không map được để `NULL` và xử lý qua dữ liệu vận hành, không tự gán đoán.
- `usedM3` nên tính từ số lượng × thể tích SKU và phân bổ zone; không lưu một bộ đếm có thể lệch nếu không có cơ chế đồng bộ.

**Mở rộng `products`**

- Thêm `preferred_zone_id BIGINT NULL`, FK `warehouse_zones.id`: zone phù hợp với sản phẩm, không phải vị trí thực tế hiện tại.

Quy tắc: không xóa zone có tồn hàng; chỉ cho ngừng hoạt động. Không cho sức chứa thấp hơn dung tích đang sử dụng. Khi di chuyển, backend xác thực zone đích và không đổi lượng tồn.

## 4. Admin: thuộc tính sản phẩm/SKU và theo dõi hạn dùng

Hiện `POST /products`, `PUT /products/{id}`, `GET /products` và `GET /products/{id}` hỗ trợ barcode tùy chọn cùng SKU, tên, category, mô tả, unit và kích thước. Form Admin hiện bắt buộc barcode EAN-13, dù backend chấp nhận `null`; Staff có luồng quét barcode khi nhận hàng, và tìm kiếm sản phẩm/tồn kho cũng dò barcode. Nếu nghiệp vụ quyết định không dùng barcode, xem mục 6.3: bỏ bắt buộc/hiển thị barcode ở FE, thay luồng kiểm đếm bằng SKU và sau khi chuyển đổi có thể ngừng endpoint scan. Không cần xóa cột DB ngay.

Form Admin còn có trọng lượng, zone phù hợp, quy cách pallet/thùng, dễ vỡ, theo dõi hạn dùng và ngưỡng tồn; adapter hiện không gửi các trường này.

### 4.1 API đề xuất

Không thêm đường dẫn mới. **Mở rộng** các endpoint hiện có:

| Method, endpoint | Trường cần bổ sung | Quyền |
| --- | --- | --- |
| **Mở rộng** POST `/products` | `weightKg?`, `unitsPerPallet?`, `palletTiers?`, `masterCartonDescription?`, `preferredZoneId?`, `trackExpiry`, `expiryWarningDays?`, `fragile`, `minStockQuantity?`, `maxStockQuantity?` | Admin, Customer (chỉ SKU thuộc mình) |
| **Mở rộng** PUT `/products/{id}` | Cùng các trường có thể sửa; quyền theo hiện trạng | Admin, chủ SKU Customer |
| **Mở rộng** GET `/products`, GET `/products/{id}` | Trả đủ các trường đã lưu | Theo quyền hiện có |
| **Mở rộng** POST `/inbound-receipts` | Trường lô/hạn dùng nếu SKU bật `trackExpiry`; xem mục 6 | Admin, Customer |
| **Mở rộng** PUT `/inbound-receipts/{id}/counting` và PATCH actual quantity | Nhận thông tin lô/hạn dùng và vị trí thực tế | Admin, Staff |

Tên API thống nhất: form `warnDays` đổi thành `expiryWarningDays`; form `zone` đổi thành `preferredZoneId` (FK). `volumeM3` tiếp tục do backend tính từ kích thước, không nhận thể tích do FE tự tính làm dữ liệu chuẩn.

### 4.2 Database đề xuất — cột trong `products`

| Cột | Kiểu gợi ý | Ghi chú |
| --- | --- | --- |
| `weight_kg` | `DECIMAL(10,3) NULL` | Khối lượng tịnh trên một đơn vị SKU |
| `units_per_pallet` | `INT NULL` | Số đơn vị/pallet; thay cho trường nhập tự do “48 kiện/pallet” nếu nghiệp vụ chuẩn hóa được |
| `pallet_tiers` | `SMALLINT NULL` | Số tầng pallet, nếu có dùng |
| `master_carton_description` | `VARCHAR(255) NULL` | Mô tả hình thức đóng gói ngoài |
| `preferred_zone_id` | `BIGINT NULL` | FK sang zone phù hợp |
| `track_expiry` | `BOOLEAN NOT NULL DEFAULT FALSE` | SKU có bắt buộc kiểm soát hạn dùng không |
| `expiry_warning_days` | `SMALLINT NULL` | Số ngày báo trước; > 0 khi `track_expiry=true` |
| `is_fragile` | `BOOLEAN NOT NULL DEFAULT FALSE` | Hàng dễ vỡ/giá trị cao |
| `min_stock_quantity` | `DECIMAL(12,3) NULL` | Ngưỡng cảnh báo thiếu |
| `max_stock_quantity` | `DECIMAL(12,3) NULL` | Ngưỡng tham khảo/cảnh báo sức chứa SKU |

Không nên giữ `palletFactor` thành text nếu cần tính toán/tối ưu xếp pallet; lưu số có đơn vị rõ. Nếu chưa dùng để tính toán, có thể thay bằng `pallet_specification VARCHAR(255)` và không tuyên bố có chức năng tính pallet.

### 4.3 Hạn dùng phải gắn với lô hàng

Không lưu hạn dùng duy nhất trên `products`: cùng SKU có thể tồn tại nhiều lô có ngày hết hạn khác nhau. `inventory.expiry_date` hiện tại chỉ có một ngày cho một dòng tồn, nên không đủ để truy vết nhiều lô cho cùng SKU.

Đề xuất MVP có theo dõi FEFO:

**Bảng mới `inventory_lots`**

`id BIGINT PK`, `customer_id BIGINT NOT NULL`, `product_id BIGINT NOT NULL`, `inbound_receipt_item_id BIGINT NULL`, `lot_code VARCHAR(80) NULL`, `manufactured_at DATE NULL`, `expiry_date DATE NULL`, `quantity_received DECIMAL(12,3) NOT NULL`, `quantity_on_hand DECIMAL(12,3) NOT NULL`, `allocated_quantity DECIMAL(12,3) NOT NULL DEFAULT 0`, `location_code VARCHAR(50) NULL`, `status VARCHAR(20) NOT NULL`, `created_at DATETIME NOT NULL`, `updated_at DATETIME NOT NULL`.

- FK tới `customers`, `products`, `inbound_receipt_items`; index `(product_id, expiry_date)`, `(customer_id, product_id)`.
- `quantity_on_hand >= allocated_quantity >= 0`.
- Khi SKU bật theo dõi hạn dùng, xác nhận nhập phải nhận `lotCode?`, `manufacturedAt?`, `expiryDate` theo yêu cầu nghiệp vụ; xác nhận xuất chọn lô FEFO và ghi lượng đã lấy.
- Để lưu nhiều lô trên một dòng ASN, tạo **`inbound_receipt_item_lots`** với `receipt_item_id`, `lot_code`, `manufactured_at`, `expiry_date`, `expected_quantity`, `actual_quantity`, `damaged_quantity`, `location_code`, `note`. Khi xác nhận nhập, tạo/cộng tồn lô tương ứng.
- Để truy vết xuất theo lô, tạo **`outbound_order_item_lot_allocations`** với `outbound_order_item_id`, `inventory_lot_id`, `allocated_quantity`, `picked_quantity`, `created_at`.
- `inventory` tiếp tục là tồn tổng hợp phục vụ dashboard và các API hiện có; phải cập nhật cùng transaction với lot ledger. Có thể loại bỏ dần `inventory.expiry_date` sau khi dữ liệu lô đã được chuyển và mọi API dùng lô.

Nếu đồ án chưa cần FIFO/FEFO theo lô, tạm bỏ các trường hạn dùng trên form và chưa thêm bảng lot; không lưu một `expiryDate` giả trên SKU để thay thế lô.

## 5. Admin/Staff: ledger và lịch sử biến động tồn kho

### 5.1 API đề xuất

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/inventory/{productId}/movements` | `from?`, `to?`, `type?`, `referenceType?`, `page`, `size` | Trang biến động `{id, occurredAt, type, quantityDelta, quantityBefore, quantityAfter, referenceType, referenceId, locationFrom?, locationTo?, actorName?, note?}` | Admin, Staff; Customer chỉ SKU của mình nếu cần xem |

Không mở API sửa/xóa ledger. Backend tự ghi biến động từ xác nhận nhập, xuất, hoàn hàng, kiểm kê và điều chỉnh được cấp quyền. Di chuyển vị trí ghi một sự kiện không đổi số lượng.

### 5.2 Database mới `inventory_movements`

| Cột | Kiểu gợi ý | Mục đích |
| --- | --- | --- |
| `id` | `BIGINT PK AUTO_INCREMENT` | Khóa chính |
| `customer_id`, `product_id`, `inventory_id` | `BIGINT NOT NULL` | Chủ hàng, SKU, dòng tồn |
| `inventory_lot_id` | `BIGINT NULL` | Lô nếu bật expiry tracking |
| `movement_type` | `VARCHAR(30) NOT NULL` | `INBOUND`, `OUTBOUND`, `RETURN`, `AUDIT_ADJUSTMENT`, `RELOCATE`, `MANUAL_ADJUSTMENT` |
| `quantity_delta` | `DECIMAL(12,3) NOT NULL` | Tăng dương/giảm âm; relocate có thể bằng 0 |
| `quantity_before`, `quantity_after` | `DECIMAL(12,3) NOT NULL` | Snapshot kiểm toán |
| `location_from`, `location_to` | `VARCHAR(50) NULL` | Vị trí trước/sau nếu di chuyển |
| `reference_type` | `VARCHAR(30) NULL` | `INBOUND_RECEIPT`, `OUTBOUND_ORDER`, `INVENTORY_AUDIT`, … |
| `reference_id` | `BIGINT NULL` | ID chứng từ nguồn |
| `actor_user_id` | `BIGINT NULL` | Người thao tác; FK `users.id` |
| `note` | `VARCHAR(1000) NULL` | Ghi chú nghiệp vụ |
| `occurred_at` | `DATETIME NOT NULL` | Thời điểm nghiệp vụ |

Index đề xuất: `(product_id, occurred_at)`, `(customer_id, occurred_at)`, `(reference_type, reference_id)`. Bản ghi bất biến; nếu cần sửa sai thì tạo movement đảo chiều có tham chiếu movement cũ, không update/xóa lịch sử.

## 6. Admin/Staff: kiểm kê, Dock ASN, đính kèm biên bản và nháp

### 6.1 Phiếu kiểm kê — APIs mới

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/inventory-audits` | `status?`, `zoneId?`, `keyword?`, `page`, `size` | Danh sách phiếu | Admin, Staff |
| POST `/inventory-audits` | `{name, scope: "FULL" \| "ZONE" \| "PRODUCTS", zoneId?, productIds?}` | Phiếu `DRAFT` và dòng chụp tồn hệ thống | Admin |
| GET `/inventory-audits/{id}` | Path `id` | Phiếu và các dòng `{productId, sku, systemQuantity, countedQuantity, variance, note}` | Admin, Staff |
| PATCH `/inventory-audits/{id}/start` | `{assigneeId?}` | Phiếu `COUNTING` | Admin, Staff |
| PUT `/inventory-audits/{id}/items/{itemId}/count` | `{countedQuantity, note?}` | Dòng đã đếm | Admin, Staff |
| POST `/inventory-audits/{id}/confirm` | `{note?}` | Phiếu `CONFIRMED`, tổng điều chỉnh | Admin |
| PATCH `/inventory-audits/{id}/cancel` | `{reason}` | Phiếu `CANCELLED` | Admin |

Khi tạo phiếu, snapshot tồn phải được chụp làm mốc. Khi xác nhận, khóa tồn liên quan, tính `variance = countedQuantity - systemQuantity`, cập nhật inventory và ghi `inventory_movements` trong cùng transaction. Không điều chỉnh tồn ngay khi mới nhập số đếm.

**Bảng mới `inventory_audits`**

`id`, `audit_code UNIQUE`, `name`, `scope`, `zone_id NULL`, `status`, `created_by`, `assigned_to NULL`, `started_at NULL`, `confirmed_by NULL`, `confirmed_at NULL`, `cancel_reason NULL`, `note NULL`, `created_at`, `updated_at`.

**Bảng mới `inventory_audit_items`**

`id`, `audit_id`, `inventory_id`, `product_id`, `system_quantity DECIMAL(12,3)`, `counted_quantity DECIMAL(12,3) NULL`, `variance DECIMAL(12,3) NULL`, `note TEXT NULL`, `counted_by NULL`, `counted_at NULL`; unique `(audit_id, inventory_id)`; FK audit/inventory/product/users.

### 6.2 Dock ASN — mở rộng API hiện có

Backend hiện có `dock_code` trong `inbound_receipts`; `PATCH /inbound-receipts/{id}/start` cũng đã nhận `dockCode`. FE tạo ASN đang nhét Dock đề xuất vào `note`, còn Staff check-in chưa chọn Dock để gửi.

| Method, endpoint | Thay đổi đề xuất | Quyền |
| --- | --- | --- |
| **Mở rộng** POST `/inbound-receipts` | Nhận `dockCode?` cùng `customerId`, `expectedAt`, `vehiclePlate`, `timeSlot`, `items`; validate Dock còn hoạt động | Admin, Customer |
| **Mở rộng** PATCH `/inbound-receipts/{id}/start` | Staff chọn `dockCode` thật và gửi trong body; backend lưu `dock_code` có sẵn, đặt `received_at`, xác thực status | Admin, Staff |
| GET `/warehouse-zones` / danh mục Dock | Có thể mở rộng zone service với dock; hoặc thêm API `/warehouse-docks` nếu Dock có sức chứa/trạng thái độc lập | Admin, Staff |

Nếu `vehicleType` còn được dùng trên form, thêm `vehicle_type VARCHAR(40) NULL` vào `inbound_receipts`; nếu không có nghiệp vụ thì bỏ trường form. `inbound_receipt_items.note` hiện đã tồn tại, nên ghi chú theo SKU cần gửi vào đúng dòng item thay vì gộp toàn bộ vào `inbound_receipts.note`.

### 6.3 Kiểm đếm phiếu nhập bằng SKU, không dùng barcode

Nếu không triển khai quét mã, Staff vẫn kiểm đếm được từng sản phẩm bằng SKU. Backend đã có API cập nhật số lượng thực tế theo dòng phiếu; **không cần tạo API hay cột DB mới**. FE lấy danh sách dòng từ chi tiết phiếu (đã có `itemId`, `sku`, tên và số lượng dự kiến), cho phép tìm/chọn SKU rồi nhập số lượng thực đếm, hàng hư, vị trí và ghi chú.

| API hiện có | Cách dùng cho luồng nhập tay | Quyền/điều kiện |
| --- | --- | --- |
| GET `/inbound-receipts/{id}` | Nạp các dòng phiếu và SKU để tìm/chọn; luôn dùng `itemId` của dòng phiếu làm định danh cập nhật | Admin, Staff hoặc chủ Customer theo chính sách đọc hiện có |
| PATCH `/inbound-receipts/{id}/items/{itemId}/actual-quantity` | Lưu một dòng: `{actualQuantity, damagedQuantity?, locationCode?, note?}` | Admin, Staff; chỉ khi phiếu đang `RECEIVING` |
| PUT `/inbound-receipts/{id}/counting` | Lưu nhiều dòng cùng lúc: `{items: [{itemId, actualQuantity, damagedQuantity?, locationCode?, note?}]}` | Admin, Staff; chỉ khi phiếu đang `RECEIVING` |

**Thay đổi giao diện đề xuất:** bỏ ô “quét barcode” và nút xác nhận barcode; thay bằng ô tìm SKU/tên trong các dòng của phiếu, chọn một dòng để nhập số lượng, giữ thao tác `+1` / `+ nguyên thùng` trên dòng đang chọn. Bảng kiểm đếm vẫn hiển thị SKU, tên, dự kiến, thực đếm, hư hỏng, vị trí và chênh lệch. Không cộng số lượng theo một mã người dùng gõ trực tiếp; phải resolve thành dòng có trong phiếu rồi gửi đúng `itemId`, tránh cập nhật nhầm sản phẩm hoặc SKU không thuộc ASN.

**Barcode trong sản phẩm:** bỏ validation bắt buộc và trường Barcode trên form tạo/sửa nếu doanh nghiệp không cấp barcode; bỏ cột/placeholder tìm kiếm barcode ở Customer, Admin và Staff nếu muốn ngừng dùng hoàn toàn. API Product đã nhận barcode nullable nên không cần đổi DTO để tạo SKU không barcode. Giữ `products.barcode NULL` và dữ liệu cũ trong giai đoạn chuyển tiếp; chỉ xóa cột sau khi xác nhận không còn tích hợp/import/report nào cần nó.

Endpoint `POST /inbound-receipts/{id}/scan` hiện tìm dòng bằng barcode rồi tăng `actualQuantity`. Khi FE đã chuyển sang chọn SKU/dòng phiếu và không còn máy quét, ngừng gọi endpoint này; có thể giữ endpoint tương thích trong một thời gian rồi gỡ ở phiên bản API sau. Không để UI vừa có scan barcode vừa có nhập SKU nếu chủ trương nghiệp vụ là bỏ barcode hoàn toàn.

**Database:** không cần thêm bảng/cột cho kiểm đếm bằng SKU. Tái sử dụng `inbound_receipt_items.actual_quantity`, `damaged_quantity`, `location_code`, `note`; `products.sku` là mã tra cứu hiển thị. Dùng `itemId` liên kết chính xác dòng SKU trong phiếu.

### 6.4 Ảnh biên bản kiểm đếm — API mới nếu tiếp tục giữ Upload

| Method, endpoint | Request | Response chính | Quyền |
| --- | --- | --- | --- |
| POST `/inbound-receipts/{id}/items/{itemId}/attachments` | `multipart/form-data`, ảnh và `caption?` | Metadata file `{id, fileName, contentType, size, url, uploadedAt}` | Admin, Staff |
| GET `/inbound-receipts/{id}/items/{itemId}/attachments` | Query phân trang nếu cần | Metadata các ảnh | Admin, Staff; Customer chỉ xem file được phép |
| DELETE `/inbound-receipts/{id}/items/{itemId}/attachments/{attachmentId}` | Path IDs | Kết quả xóa/ẩn file | Admin, Staff theo chính sách |

Bảng mới `inbound_item_attachments`: `id`, `receipt_item_id`, `original_file_name`, `storage_key`, `content_type`, `file_size_bytes`, `caption`, `uploaded_by`, `created_at`, `deleted_at NULL`. Không lưu nội dung ảnh dạng BLOB nếu dùng file/object storage; DB chỉ lưu metadata và key. Nếu chưa chọn nơi lưu file, bỏ Upload khỏi UI cho tới khi có backend lưu file.

### 6.5 Bản nháp ASN Admin — API và DB mới

Bản nháp hiện nằm ở `localStorage`, nên không đồng bộ máy/người dùng và không có lịch sử máy chủ.

| Method, endpoint | Request / Response | Quyền |
| --- | --- | --- |
| GET `/inbound-receipt-drafts` | Trang danh sách nháp của người tạo | Admin |
| POST `/inbound-receipt-drafts` | Payload cho phép chưa đủ trường của ASN chính thức; response `DRAFT` | Admin |
| GET `/inbound-receipt-drafts/{id}` | Nội dung nháp và dòng SKU | Admin, người tạo |
| PUT `/inbound-receipt-drafts/{id}` | Thay nội dung nháp | Admin, người tạo |
| POST `/inbound-receipt-drafts/{id}/submit` | Validate rồi tạo ASN `SCHEDULED` | Admin, người tạo |
| DELETE `/inbound-receipt-drafts/{id}` | Xóa nháp chưa submit | Admin, người tạo |

Bảng `inbound_receipt_drafts`: `id`, `created_by`, `customer_id`, `status`, `payload_json JSON` hoặc các cột ASN thường dùng, `created_at`, `updated_at`, `submitted_receipt_id NULL`. Nếu chọn JSON, vẫn validate server-side khi submit. Bảng `inbound_receipt_draft_items` chỉ cần nếu chọn schema quan hệ thay vì `payload_json`.

## 7. Admin: biểu phí và hóa đơn

### 7.1 API mới biểu phí

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/service-tariffs` | `serviceType?`, `servicePackage?`, `status?`, `effectiveOn?`, `page`, `size` | Danh sách giá đang hiệu lực/lịch sử | Admin |
| POST `/service-tariffs` | `{code, name, serviceType, unit, unitPrice, servicePackage?, effectiveFrom, effectiveTo?}` | Biểu phí mới | Admin |
| GET `/service-tariffs/{id}` | Path `id` | Chi tiết biểu phí | Admin |
| PUT `/service-tariffs/{id}` | Nội dung sửa; từ chối sửa nếu đã được sử dụng, hoặc tạo phiên bản giá mới | Biểu phí đã cập nhật | Admin |
| PATCH `/service-tariffs/{id}/status` | `{status: "ACTIVE" \| "INACTIVE"}` | Trạng thái | Admin |
| **Mở rộng** POST `/invoices` | Dòng dùng `{tariffId, quantity}`; giá override nếu được cấp quyền phải có `overrideReason` | Invoice và line snapshot giá/tên/đơn vị | Admin |

### 7.2 Database đề xuất

**Bảng mới `service_tariffs`**

`id BIGINT PK`, `code VARCHAR(50) UNIQUE`, `name VARCHAR(150)`, `service_type VARCHAR(40)`, `service_package VARCHAR(20) NULL`, `unit VARCHAR(30)`, `unit_price DECIMAL(15,2)`, `effective_from DATE`, `effective_to DATE NULL`, `status VARCHAR(20)`, `created_by BIGINT`, `created_at`, `updated_at`. Index `(service_type, status, effective_from, effective_to)`.

**Mở rộng `invoice_items`**

- `tariff_id BIGINT NULL` FK `service_tariffs.id` (ON DELETE SET NULL; tariff đã dùng không được xóa vật lý).
- `tariff_code_snapshot VARCHAR(50) NULL`.
- `tariff_name_snapshot VARCHAR(150) NULL`.
- `price_override_reason VARCHAR(500) NULL`, `price_override_by BIGINT NULL` nếu nghiệp vụ cho phép nhập giá khác biểu phí.
- `unit`, `unit_price`, `quantity`, `line_amount` hiện đã có và là snapshot; giữ nguyên để hóa đơn cũ không đổi khi tariff mới được tạo.

Quy tắc: chọn tariff phải nằm trong hiệu lực ở ngày tính phí; tính tiền/thuế tại backend; FE không gửi tổng tiền có thẩm quyền. Không cập nhật đơn giá line cũ khi giá biểu phí thay đổi.

## 8. Admin: hợp đồng khách hàng và drawer chi tiết

### 8.1 APIs mới

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/customers/{customerId}/contracts` | `status?`, `page`, `size` | Lịch sử các kỳ hợp đồng | Admin |
| POST `/customers/{customerId}/contracts` | `{servicePackage, capacityM3, startDate, endDate, tariffId?}` | Hợp đồng tạo mới | Admin |
| GET `/customers/{customerId}/contracts/{contractId}` | Path IDs | Chi tiết hợp đồng | Admin |
| POST `/customers/{customerId}/contracts/{contractId}/renew` | `{months?}` hoặc `{startDate, endDate, servicePackage?, capacityM3?, tariffId?}` | Hợp đồng/kỳ hạn mới và lịch sử gia hạn | Admin |
| GET `/customers/{customerId}/authorized-contacts` | `page`, `size` | Người được ủy quyền nhận/xuất hàng | Admin |
| POST `/customers/{customerId}/authorized-contacts` | `{fullName, phone, title?, permissionType}` | Người được ủy quyền | Admin |
| PUT `/customers/{customerId}/authorized-contacts/{contactId}` | Hồ sơ sửa | Hồ sơ đã sửa | Admin |
| PATCH `/customers/{customerId}/authorized-contacts/{contactId}/status` | `{status}` | Trạng thái | Admin |

Lịch sử hóa đơn và vị trí SKU có thể dùng API đã có `GET /invoices?customerId=...` và `GET /inventory?customerId=...`; không cần endpoint trùng. FE cần gọi các API đó thay vì gán `invoices: []` / `shelves: []`.

### 8.2 Database đề xuất

**Bảng mới `customer_contracts`**

`id`, `customer_id`, `contract_code UNIQUE`, `previous_contract_id NULL`, `service_package`, `capacity_m3 DECIMAL(12,2)`, `tariff_id NULL`, `start_date DATE`, `end_date DATE`, `status VARCHAR(20)`, `signed_at DATETIME NULL`, `created_by`, `created_at`, `note NULL`. Index `(customer_id, status, end_date)`; FK customer, tariff, user và self-FK `previous_contract_id`.

Mỗi lần gia hạn tạo bản ghi mới liên kết `previous_contract_id`; giữ hợp đồng cũ để truy cứu, không chỉ cộng tháng vào một trường duy nhất trong `customers`.

**Bảng mới `customer_authorized_contacts`**

`id`, `customer_id`, `full_name`, `phone`, `title`, `permission_type`, `status`, `created_by`, `created_at`, `updated_at`. Chỉ thêm nếu doanh nghiệp thực sự cần quản lý người được ủy quyền; nếu chưa có quy trình, bỏ tab này khỏi drawer thay vì hiển thị danh sách giả.

`customers.service_package` và `customers.capacity_m3` hiện có thể giữ làm cấu hình hiện hành/cache; nguồn lịch sử hợp đồng chính thức là `customer_contracts`.

## 9. Admin: phân quyền tùy chỉnh (tùy chọn)

Backend hiện đọc được `GET /users/permission-matrix`, chưa có API ghi. UI hiện vô hiệu hóa checkbox/nút lưu. Nếu hệ thống chỉ có ba role cố định, nên giữ modal chỉ đọc và **không cần tạo thêm DB/API**.

Nếu cần cấp scope riêng cho từng tài khoản:

| Method, endpoint | Request / Response | Quyền |
| --- | --- | --- |
| GET `/users/{id}/permissions` | `{userId, permissions: [...], updatedAt}` | Admin |
| PUT `/users/{id}/permissions` | `{permissions: ["inventory.read", "inbound.count", ...]}` | Admin |

Bảng mới `user_permissions`: `id`, `user_id`, `permission_code VARCHAR(100)`, `granted_by`, `created_at`, unique `(user_id, permission_code)`. Nếu cần cả deny/expiry thì thêm `effect`, `expires_at`; không thêm các cột này nếu chỉ grant list đơn giản.

**Bắt buộc:** backend phải kiểm tra permission tại endpoint nghiệp vụ; chỉ lưu/đọc checkbox ở FE không tạo bảo mật. Nếu chỉ làm role-level matrix thay vì từng user, dùng bảng `role_permissions(role, permission_code, enabled, updated_by, updated_at)` và đổi UI tương ứng.

## 10. Customer/Admin/Staff: thông báo trong ứng dụng

Email history là nhật ký email, không phải inbox notification. Badge Customer hiện đếm tổng email; chuông Staff hiện không có hành động; API email history hiện cấp quyền Admin/Customer, không cấp Staff.

### APIs mới nếu muốn chuông là unread notification thật

| Method, endpoint | Request / Query | Response chính | Quyền |
| --- | --- | --- | --- |
| GET `/notifications/me` | `unreadOnly?`, `page`, `size` | Danh sách thông báo của đúng user | Admin, Staff, Customer |
| GET `/notifications/me/unread-count` | Không có | `{unreadCount}` | Admin, Staff, Customer |
| PATCH `/notifications/{id}/read` | Không có | Thông báo đã đọc | Chủ thông báo |
| PATCH `/notifications/me/read-all` | Không có | `{updatedCount}` | Admin, Staff, Customer |

Bảng mới `user_notifications`: `id`, `recipient_user_id`, `notification_type`, `title`, `body`, `reference_type NULL`, `reference_id NULL`, `read_at NULL`, `created_at`, `expires_at NULL`. Index `(recipient_user_id, read_at, created_at)`; FK user. Không ghi mật khẩu/token/mail secret vào thông báo. Tạo notification từ sự kiện nhập/xuất/hóa đơn phù hợp từng role.

Nếu chưa làm notification center, lựa chọn tối giản là bỏ badge đếm email như unread và để nút chuông Staff không hiển thị.

## 11. Admin: giám sát VNPay IPN

Hiện `GET /payments` trả giao dịch; chưa có API lịch sử từng lần VNPay gọi IPN. Khung “Giám sát Webhook VNPay IPN Realtime” đang lấy giao dịch payments và tải theo lần mở trang, không phải log realtime.

Có hai hướng:

1. **MVP ít thay đổi:** đổi nhãn/khung thành “Giao dịch VNPay gần đây”, gọi `GET /payments?method=VNPAY` và bỏ tuyên bố Realtime. Không cần bảng/API mới.
2. **Cần kiểm toán callback:** thêm `GET /payments/vnpay/ipn-events` cho Admin, filter `txnRef?`, `result?`, `from?`, `to?`, `page`, `size`; FE polling theo chu kỳ hoặc SSE/WebSocket nếu thật sự cần realtime.

Nếu chọn hướng 2, bảng mới `payment_callback_events`: `id`, `payment_id NULL`, `provider`, `callback_type`, `txn_ref`, `response_code NULL`, `signature_valid`, `amount_valid NULL`, `processing_result`, `received_at`, `safe_payload JSON NULL`. Không lưu `hashSecret`, authorization header, hoặc thông tin thẻ. IPN vẫn là nguồn xác nhận production; browser Return không thay thế callback server-to-server.

## 12. Admin/Staff: báo cáo thiếu hàng và ảnh biên bản

### Thiếu hàng khi soạn đơn

Luồng hiện tại gọi API cập nhật `quantityActual` và ghi chuỗi lý do vào `outbound_order_items.pick_note`; tồn kho được đối chiếu theo số thực soạn. Vì vậy MVP vẫn chạy, nhưng lý do chưa là trường có cấu trúc và không có báo cáo riêng.

Nếu cần workflow xử lý thiếu độc lập:

| Method, endpoint | Request / Response | Quyền |
| --- | --- | --- |
| POST `/outbound-orders/{id}/shortage-reports` | `{itemId, actualQuantity, reasonCode, note?, attachments?}` | Staff, Admin |
| GET `/outbound-orders/{id}/shortage-reports` | Danh sách báo cáo | Admin, Staff |
| PATCH `/shortage-reports/{id}/status` | `{status, resolutionNote?}` | Admin |

Có thể **không tạo bảng/API mới** nếu chỉ cần ghi chú: chuẩn hóa `reasonCode` và gửi vào API `PATCH /outbound-orders/{id}/items/{itemId}/actual-quantity` hiện có; đổi tên UI thành “Ghi nhận số lượng thiếu”. Nếu cần nhiều lần báo cáo/lịch sử, tạo bảng `outbound_shortage_reports`: `id`, `order_id`, `order_item_id`, `reported_quantity`, `reason_code`, `note`, `status`, `reported_by`, `resolved_by NULL`, `resolved_at NULL`, `created_at`.

Tốc độ giao Hỏa tốc/Thường đã bị bỏ khỏi giao diện Staff vì không có field backend. Không bổ sung cột delivery speed trừ khi nghiệp vụ xác nhận cần phân loại này.

## 13. Nháp phiếu nhập Customer

Customer có thể sửa/hủy phiếu `SCHEDULED`; API cập nhật phiếu và item đã tồn tại. Nếu nghiệp vụ cần Customer lưu phiếu **chưa đủ dữ liệu để submit** và dùng ở nhiều thiết bị, đây là tính năng khác với phiếu `SCHEDULED` hiện tại.

Có thể tái sử dụng bảng draft tại mục 6.5 nhưng phải tách chủ sở hữu:

- GET `/inbound-receipt-drafts/me`, POST `/inbound-receipt-drafts`, GET/PUT/DELETE `/inbound-receipt-drafts/{id}`, POST `/inbound-receipt-drafts/{id}/submit`.
- Role Customer chỉ truy cập nháp gắn với Customer của JWT; Admin được hỗ trợ tạo nháp theo khách hàng nếu nghiệp vụ cần.
- Nếu chỉ cần giữ nháp trên cùng trình duyệt thì không cần API/DB; ghi rõ là local draft trong UI.

## 14. Các việc không cần API mới: nối lại API hiện có

| Khu vực | Hiện trạng cần sửa ở FE | API đang có |
| --- | --- | --- |
| Phân trang danh sách Admin/Staff | Một số trang tải trang đầu `size=100`, sau đó lọc và phân trang local; có thể bỏ sót dữ liệu ngoài 100 dòng | `/customers`, `/users`, `/products`, `/inventory`, `/inbound-receipts`, `/outbound-orders`, `/invoices`, `/cod/orders` đã hỗ trợ `page`, `size` và các query filter tương ứng |
| Tạo khách hàng ở trang danh sách | Modal được render nhưng không có nút mở trong `CustomerListPage`; có thể dùng luồng tạo user/customer hiện có | `POST /users` hoặc `POST /auth/register` + `POST /customers` |
| Chi tiết Customer: hóa đơn/vị trí | Frontend tự đặt mảng rỗng dù Admin đã có APIs invoice/inventory lọc theo customer | `GET /invoices?customerId=...`, `GET /inventory?customerId=...` |
| Check-in Dock | Chọn Dock và gửi `dockCode` từ form Staff; không tạo endpoint mới | `PATCH /inbound-receipts/{id}/start` đã nhận `dockCode`; `inbound_receipts.dock_code` đã có |
| Customer profile và đổi mật khẩu | Dùng API hiện có | `GET/PUT /customers/me`, `PATCH /auth/change-password` |
| Hóa đơn/chi tiết giao dịch Customer | Tiếp tục tải từ API thật; card “Cần thanh toán kỳ này” đã được gỡ theo yêu cầu | `GET /invoices/me`, `GET /invoices/{id}`, `GET /payments/{id}`, `POST /invoices/{id}/payments/vnpay` |

## 15. Thành phần UI hiện không phải API gap

| Thành phần | Tình trạng | Đề xuất |
| --- | --- | --- |
| Chọn Hub ở header Admin/Staff | Hiện chỉ có một option tĩnh, backend hiện không có context đa kho | Nếu ứng dụng chỉ có một kho, hiển thị nhãn tĩnh. Nếu mở nhiều kho, cần `warehouses`/`warehouse_zones`, API danh sách kho và truyền `warehouseId` vào truy vấn nghiệp vụ. |
| In phiếu hóa đơn/thẻ kho | Nút hiện chỉ thông báo đang chuẩn bị, chưa sinh file | Tạm ẩn hoặc đổi nhãn; chỉ thêm API PDF/CSV khi yêu cầu xuất chứng từ được xác nhận. |
| Customer badge email | Đang đếm tổng email gửi, không phải chưa đọc | Đổi nhãn/count hoặc làm API notifications mục 10. |
| Tạo tài khoản/xóa tài khoản | Tạo tài khoản đã có luồng; không có API xóa và không nên thêm theo nghiệp vụ hiện tại | Giữ khóa/mở khóa qua `PATCH /users/{id}/status`; không thêm nút/API delete. |

## 16. Thứ tự triển khai khuyến nghị

1. **MVP dữ liệu đúng:** mở rộng sản phẩm cho `preferredZoneId`, `trackExpiry`, `expiryWarningDays`, `weightKg`, `fragile`, `min/max`; tạo zone CRUD và nối `zone_id` vào inventory. Trước khi bật expiry theo lô, chọn rõ mô hình `inventory_lots` và luồng nhập/xuất FEFO.
2. **Kiểm soát tồn:** tạo ledger `inventory_movements`; mọi xác nhận nhập/xuất/hoàn/kiểm kê ghi ledger cùng transaction.
3. **Kiểm kê:** thêm audit + items; chỉ Admin xác nhận điều chỉnh tồn.
4. **ASN:** nối Dock vào request/form Staff; quyết định có giữ upload ảnh và draft đồng bộ không. Nếu có, triển khai metadata/storage API và bảng draft/attachment.
5. **Tính tiền/hợp đồng:** tạo tariff + snapshot invoice items; tạo contract history và bỏ placeholder drawer.
6. **Sửa kết nối hiện có:** server pagination Admin/Staff, mở nút tạo Customer, tải hóa đơn/vị trí thật trong drawer.
7. **Tuỳ chọn:** notification center, IPN event log, quyền tùy chỉnh, PDF/CSV khi nghiệp vụ cần.

## 17. Yêu cầu migration và triển khai

- Tạo migration riêng theo nhóm, ví dụ `2026-12-xx-warehouse-zones-and-product-attributes.sql`, `...-inventory-ledger-and-audits.sql`, `...-service-tariffs-and-contracts.sql`.
- Cập nhật `docs/warehouse_db.sql` cùng migration; không chèn dữ liệu migration thử nghiệm vào DB thật.
- Trước khi thêm `NOT NULL`, migration cần default/backfill cho dữ liệu hiện có.
- Khai báo FK/index/unique/check constraint; xử lý xung đột dữ liệu cũ trước khi bật constraint.
- Viết kiểm thử cho quyền role, tenant ownership, chuyển trạng thái, tính snapshot, đồng bộ tồn và retry/idempotency của callback trước khi phát hành từng nhóm.
- Không để FE gửi `quantity`, `usedM3`, `lineAmount`, `totalAmount`, `usedPercent` như dữ liệu có thẩm quyền; backend tính và xác thực.
