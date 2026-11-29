import { useEffect, useState } from 'react'
import { Alert, Button, Space, Statistic } from 'antd'
import { internalError } from '../../api/internalApi'
export default function InternalSummary({ loadSummary, fields }) {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [version, setVersion] = useState(0)
  useEffect(() => {
    let active = true
    loadSummary().then(value => { if (active) { setData(value); setError('') } }).catch(e => { if (active) setError(internalError(e)) })
    return () => { active = false }
  }, [loadSummary, version])
  return <div className="card-flat" style={{marginBottom:16}}>{error ? <Alert type="error" title={error} /> : <Space wrap size={32}>{fields.map(([key,label]) => <Statistic key={key} title={label} value={data?.[key] ?? '—'} />)}</Space>}<Button type="link" onClick={() => setVersion(v => v+1)}>Làm mới thống kê</Button></div>
}
