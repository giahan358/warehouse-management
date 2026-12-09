import { useEffect, useState } from 'react'
import { Alert, Button, Checkbox, Descriptions, message, Space } from 'antd'
import rentalApi from '../../api/rentalApi'
import { formatCurrency } from '../../utils/formatCurrency'
import { getApiErrorMessage } from '../../api/customerPortalApi'

export default function RentalAgreementCard({ revision }) {
  const [rental, setRental] = useState(null)
  const [accepted, setAccepted] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => {
    let active = true
    rentalApi.mine().then(value => { if (active) { setRental(value); setError('') } })
      .catch(e => { if (active) setError(getApiErrorMessage(e)) })
    return () => { active = false }
  }, [revision])
  if (error) return <Alert type="error" showIcon title="Chưa tải được hợp đồng" description={error} style={{ marginBottom: 16 }} />
  if (!rental || rental.billing_mode !== 'PREPAID') return null
  const pending = rental.status === 'PENDING_PAYMENT'
  const fee = Number(rental.rental_monthly_fee)
  const vat = fee * Number(rental.rental_vat_rate) / 100
  return <Alert type={pending ? 'info' : rental.operational ? 'success' : 'warning'} showIcon
    style={{ marginBottom: 16 }} title={pending ? 'Hợp đồng chờ thanh toán kỳ đầu' : rental.operational ? 'Hợp đồng đang hiệu lực' : 'Hợp đồng cần xử lý — vui lòng liên hệ kho'}
    description={<Space direction="vertical" style={{ width: '100%' }}>
      <Descriptions column={1} size="small">
        <Descriptions.Item label="Hợp đồng">{rental.contract_code}</Descriptions.Item>
        <Descriptions.Item label="Gói thuê">{rental.service_package} · {Number(rental.capacity_m3)} m³</Descriptions.Item>
        <Descriptions.Item label="Tiền thuê/kỳ">{formatCurrency(fee)}</Descriptions.Item>
        <Descriptions.Item label={`VAT (${Number(rental.rental_vat_rate)}%)`}>{formatCurrency(vat)}</Descriptions.Item>
        <Descriptions.Item label="Tổng thanh toán/kỳ">{formatCurrency(fee + vat)}</Descriptions.Item>
      </Descriptions>
      <div>Hợp đồng 12 tháng, trả trước từng kỳ một tháng kể từ ngày kích hoạt. Tiền thuê áp dụng cho toàn bộ dung tích gói, đã gồm xử lý nhập/xuất tiêu chuẩn; phí vận chuyển thanh toán riêng. Tháng không có ngày tương ứng dùng ngày cuối tháng.</div>
      {rental.status === 'EXPIRED' && <Button loading={busy} onClick={async () => {
        setBusy(true)
        try { await rentalApi.reserve(); window.location.reload() }
        catch (e) { message.error(getApiErrorMessage(e)) }
        finally { setBusy(false) }
      }}>Kiểm tra chỗ và lập lại hóa đơn kỳ đầu</Button>}
      {pending ? <>
        <div>Hợp đồng chỉ kích hoạt khi hệ thống xác nhận thanh toán kỳ đầu thành công. Chỗ được giữ trong 24 giờ từ khi lập hồ sơ. Ngày kỳ đầu trên hóa đơn là dự kiến và được xác định lại theo ngày kích hoạt.</div>
        {!rental.signed_at && <>
          <Checkbox checked={accepted} onChange={e => setAccepted(e.target.checked)}>Tôi đã đọc, đồng ý gói thuê, tổng tiền và điều khoản hợp đồng ở trên.</Checkbox>
          <Button disabled={!accepted} loading={busy} onClick={async () => {
            setBusy(true)
            try { await rentalApi.accept(); setRental(await rentalApi.mine()); message.success('Đã xác nhận hợp đồng. Bạn có thể thanh toán hóa đơn kỳ đầu bên dưới.') }
            catch (e) { message.error(getApiErrorMessage(e)) }
            finally { setBusy(false) }
          }}>Xác nhận hợp đồng</Button>
        </>}
        {rental.signed_at && <div>Đã xác nhận hợp đồng. Chọn Thanh toán trên hóa đơn kỳ đầu bên dưới.</div>}
      </> : <div>Thời hạn: {String(rental.start_date)} — {String(rental.end_date)}</div>}
    </Space>} />
}
