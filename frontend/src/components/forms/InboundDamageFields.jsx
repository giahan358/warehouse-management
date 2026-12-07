import { InputNumber, Select } from 'antd'
import { APPEARANCE_OPTIONS } from '../../constants/statuses'
import { isDamageAppearance } from '../../utils/inboundCountingNote'

export default function InboundDamageFields({ value, actual, sku, disabled, onChange }) {
  return <>
    <div className="text-muted">Số hàng hư hỏng trong tổng số thực đếm</div>
    <InputNumber aria-label={`Số hàng hư hỏng ${sku}`} min={0} max={actual ?? 0}
      value={value.damaged ?? 0} disabled={disabled} style={{ width: '100%', marginBottom: 12 }}
      onChange={(number) => {
        const damaged = number ?? 0
        onChange({ damaged, appearance: damaged > 0 && isDamageAppearance(value.appearance) ? value.appearance : damaged > 0 ? undefined : 'OK' })
      }} />
    {value.damaged > 0 && <>
      <div className="text-muted" style={{ marginBottom: 4 }}>Tình trạng hư hỏng <span style={{ color: '#ba1a1a' }}>(bắt buộc)</span></div>
      <Select aria-label={`Tình trạng hư hỏng ${sku}`} style={{ width: '100%', marginBottom: 12 }}
        value={isDamageAppearance(value.appearance) ? value.appearance : undefined}
        placeholder="Chọn tình trạng hư hỏng" disabled={disabled}
        options={APPEARANCE_OPTIONS.filter(option => option.value !== 'OK')}
        onChange={(appearance) => onChange({ appearance })} />
    </>}
  </>
}
