import { Tag } from 'antd'
import { enumLabel } from '../../utils/enumLabels'

// map: một trong các object trong constants/statuses.js
export default function StatusTag({ map, status, label }) {
  const s = map[status]
  if (!s) return <Tag>{label ?? enumLabel(status)}</Tag>
  return (
    <Tag style={{ color: s.color, background: s.bg, borderColor: s.border, margin: 0, fontWeight: 500 }}>
      {label ?? s.label}
    </Tag>
  )
}
