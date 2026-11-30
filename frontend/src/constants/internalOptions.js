export const planOptions = [
  { value: 'STANDARD', label: 'Standard (<200 m³ - Phí theo Pallet)' },
  { value: 'PRO', label: 'Pro (200 - 1,000 m³ - Khu riêng biệt)' },
  { value: 'ENTERPRISE', label: 'Enterprise (>1,000 m³ - Dedicated Hub)' },
]

export const hubOptions = [
  { value: 'Kho Tân Bình - Hub 01 (Zone B)', label: 'Kho Tân Bình - Hub 01 (Zone B)' },
  { value: 'Kho Long Hậu - Logistics Park (Zone C)', label: 'Kho Long Hậu - Logistics Park (Zone C)' },
  { value: 'Kho VSIP 1 - Bình Dương (Zone A)', label: 'Kho VSIP 1 - Bình Dương (Zone A)' },
]

export const skuCategoryOptions = [
  { value: 'COSMETIC', label: 'Mỹ phẩm & Chăm sóc da (Cosmetics)' },
  { value: 'ELECTRONIC', label: 'Linh kiện Điện tử & Viễn thông (Electronics)' },
  { value: 'FOOD', label: 'Thực phẩm & Đồ uống mát (Cold Food/Beverage)' },
  { value: 'PHARMA', label: 'Dược phẩm & Thiết bị Y tế (Pharma / GSP)' },
  { value: 'FASHION', label: 'Thời trang & May mặc (Apparel & Fashion)' },
]

export const uomOptions = ['Chai (Bottle)', 'Hộp (Box)', 'Thùng (Carton)', 'Bộ (Set)', 'Gói (Pack)']
  .map((l) => ({ value: l.split(' (')[0], label: l }))

export const storageZoneOptions = [
  { value: 'A', title: 'Zone A - Mát 18°C - 24°C', desc: 'Hàng Khô / Mỹ Phẩm / FMCG' },
  { value: 'B', title: 'Zone B - Thường / Khô Ráo', desc: 'Điện Tử & ESD Safe' },
  { value: 'C', title: 'Zone C - Lạnh 2°C - 8°C', desc: 'Dược Phẩm GSP & Sữa Men Sống' },
]

export const relocationZoneOptions = [
  { value: 'A', label: 'Zone A - Hàng Khô & Tiêu Dùng' },
  { value: 'B', label: 'Zone B - Linh Kiện & Điện Tử (ESD)' },
  { value: 'C', label: 'Zone C - Kho Mát & Dược Phẩm (2°C - 8°C)' },
]

export const auditZoneOptions = [
  { value: 'ALL', label: 'Toàn bộ Kho Tân Bình Central' },
  { value: 'A', label: 'Zone A - Hàng Khô & Tiêu Dùng' },
  { value: 'B', label: 'Zone B - Linh Kiện & ESD Safe' },
  { value: 'C', label: 'Zone C - Kho Mát & Dược Phẩm (2°C - 8°C)' },
]

export const serviceTierOptions = [
  { value: 'PRO', label: 'Pro Storage (Ưu tiên lưu kho tiêu chuẩn)' },
  { value: 'STANDARD', label: 'Standard (Cơ bản theo m³/tháng)' },
  { value: 'ENTERPRISE', label: 'Enterprise (Phân khu riêng & Cross-docking)' },
]

export const zoneAccessOptions = [
  { value: 'A', label: 'Zone A - Kho Mát (18°C - 22°C)' },
  { value: 'B', label: 'Zone B - Hàng Khô Tiêu Chuẩn' },
  { value: 'C', label: 'Zone C - Kho Lạnh Âm Sâu' },
]

export const branchOptions = [
  { value: 'Kho Tân Bình - Hub Central HCM', label: 'Kho Tân Bình - Hub Central HCM' },
  { value: 'Kho Long Hậu - Logistics Park', label: 'Kho Long Hậu - Logistics Park' },
  { value: 'Kho VSIP 1 - Bình Dương Hub', label: 'Kho VSIP 1 - Bình Dương Hub' },
]

export const shiftOptions = [
  { value: 'DAY', label: 'Ca Ngày (06:00 - 14:00)' },
  { value: 'AFTERNOON', label: 'Ca Chiều (14:00 - 22:00)' },
  { value: 'NIGHT', label: 'Ca Đêm (22:00 - 06:00)' },
  { value: 'FLEX', label: 'Toàn thời gian linh hoạt' },
]

export const permissionScopes = {
  CUSTOMER: [
    { key: 'inbound', label: 'Xem và tạo phiếu Nhập kho (Inbound Gate)', checked: true },
    { key: 'inventory', label: 'Xem thông tin tồn kho và tình trạng Pallet (Chỉ hàng của doanh nghiệp mình)', checked: true },
    { key: 'payment', label: 'Thanh toán hóa đơn phí lưu kho qua cổng VNPay', checked: true },
    { key: 'internal', label: 'Truy cập hệ thống quản trị nội bộ hoặc điều chuyển hàng (Chỉ dành cho Staff/Admin)', checked: false, disabled: true },
  ],
  STAFF: [
    { key: 'inbound', label: 'Kiểm đếm và xác nhận phiếu Nhập kho (Inbound)', checked: true },
    { key: 'outbound', label: 'Soạn hàng, đóng gói và bàn giao Xuất kho (Outbound)', checked: true },
    { key: 'inventory', label: 'Xem tồn kho toàn Hub (Chỉ đọc - không sửa trực tiếp)', checked: true },
    { key: 'admin', label: 'Quản trị tài khoản, hợp đồng và hóa đơn (Chỉ dành cho Admin)', checked: false, disabled: true },
  ],
  ADMIN: [
    { key: 'users', label: 'Quản trị tài khoản & phân quyền hệ thống', checked: true },
    { key: 'contracts', label: 'Ký duyệt hợp đồng, hạn mức SLA và hóa đơn cước', checked: true },
    { key: 'inventory', label: 'Quản trị danh mục SKU và điều chuyển vị trí kho', checked: true },
    { key: 'lock', label: 'Khóa / mở khóa tài khoản khách hàng (PATCH /users/{id}/status)', checked: true },
  ],
}