export const planOptions = [
  { value: 'STANDARD', label: 'STANDARD (dưới 200 m³)' },
  { value: 'PRO', label: 'PRO (200–1.000 m³)' },
  { value: 'ENTERPRISE', label: 'ENTERPRISE (trên 1.000 m³)' },
]

export const skuCategoryOptions = [
  { value: 'COSMETIC', label: 'Mỹ phẩm và chăm sóc da' },
  { value: 'ELECTRONIC', label: 'Điện tử và viễn thông' },
  { value: 'FOOD', label: 'Thực phẩm và đồ uống' },
  { value: 'PHARMA', label: 'Dược phẩm và thiết bị y tế' },
  { value: 'FASHION', label: 'Thời trang và may mặc' },
  { value: 'PACKAGING', label: 'Bao bì' },
  { value: 'OTHER', label: 'Khác' },
]

export const uomOptions = ['cái', 'chiếc', 'chai', 'hộp', 'thùng', 'gói', 'kiện', 'bộ', 'pallet']
  .map((l) => ({ value: l, label: l }))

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
  { value: 'ALL', label: 'Toàn bộ kho Tân Bình' },
  { value: 'A', label: 'Zone A - Hàng Khô & Tiêu Dùng' },
  { value: 'B', label: 'Zone B - Linh Kiện & ESD Safe' },
  { value: 'C', label: 'Zone C - Kho Mát & Dược Phẩm (2°C - 8°C)' },
]

export const serviceTierOptions = [
  { value: 'PRO', label: 'PRO (ưu tiên lưu kho tiêu chuẩn)' },
  { value: 'STANDARD', label: 'STANDARD (tính theo m³/tháng)' },
  { value: 'ENTERPRISE', label: 'ENTERPRISE (hạn mức lưu trữ lớn)' },
]

export const zoneAccessOptions = [
  { value: 'A', label: 'Zone A - Kho Mát (18°C - 22°C)' },
  { value: 'B', label: 'Zone B - Hàng Khô Tiêu Chuẩn' },
  { value: 'C', label: 'Zone C - Kho Lạnh Âm Sâu' },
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
