import { useState } from 'react'
import { Button, message } from 'antd'
import { downloadDocumentPdf } from '../../api/documentReportApi'

export default function DocumentPdfButton({ resource, id, filename, disabled = false }) {
  const [loading, setLoading] = useState(false)
  const download = async () => {
    setLoading(true)
    try {
      await downloadDocumentPdf(`/${resource}/${id}/pdf`, filename)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message
        ?? error.message ?? 'Không tải được phiếu PDF. Vui lòng thử lại.')
    } finally {
      setLoading(false)
    }
  }
  return <Button disabled={disabled || id == null} loading={loading} onClick={download}>Tải phiếu PDF</Button>
}
