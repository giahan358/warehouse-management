import { useCallback, useEffect, useState } from 'react'
import { Button, Modal, Popconfirm, Space, Table, Tag, message } from 'antd'
import dayjs from 'dayjs'
import servicePlanChangeApi from '../../api/servicePlanChangeApi'
import { enumLabel } from '../../utils/enumLabels'

const CAPACITY = { STANDARD: 100, PRO: 500, ENTERPRISE: 1000 }

export default function CustomerPlanChangeRequestsModal({ open, onClose, onChanged }) {
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(false)
  const [busyId, setBusyId] = useState(null)

  const load = useCallback(async () => {
    setLoading(true)
    try { setRows(await servicePlanChangeApi.getPending()) }
    catch (error) { message.error(error?.response?.data?.message ?? 'Không tải được yêu cầu nâng gói') }
    finally { setLoading(false) }
  }, [])

  useEffect(() => { if (open) load() }, [open, load])

  const decide = async (id, decision) => {
    setBusyId(id)
    try {
      const result = await servicePlanChangeApi.decide(id, decision)
      message.success(decision === 'APPROVE'
        ? `Đã duyệt, gói mới có hiệu lực từ ${dayjs(result.effectiveDate).format('DD/MM/YYYY')}`
        : 'Đã từ chối yêu cầu nâng gói')
      await load()
      onChanged?.()
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? 'Không xử lý được yêu cầu')
    } finally { setBusyId(null) }
  }

  const columns = [
    { title: 'KHÁCH HÀNG', dataIndex: 'customerName' },
    { title: 'GÓI HIỆN TẠI', dataIndex: 'currentPackage', render: (value, row) => `${enumLabel(value)} · ${row.currentCapacityM3} m³` },
    { title: 'GÓI YÊU CẦU', dataIndex: 'requestedPackage', render: (value) => `${enumLabel(value)} · ${CAPACITY[value]} m³` },
    { title: 'NGÀY GỬI', dataIndex: 'requestedAt', render: (value) => value ? dayjs(value).format('DD/MM/YYYY HH:mm') : '—' },
    { title: 'THAO TÁC', render: (_, row) => <Space>
      <Popconfirm title="Duyệt yêu cầu nâng gói?" description="Gói mới áp dụng từ đầu tháng kế tiếp." onConfirm={() => decide(row.id, 'APPROVE')}>
        <Button type="primary" size="small" loading={busyId === row.id}>Duyệt</Button>
      </Popconfirm>
      <Popconfirm title="Từ chối yêu cầu này?" onConfirm={() => decide(row.id, 'REJECT')}>
        <Button danger size="small" loading={busyId === row.id}>Từ chối</Button>
      </Popconfirm>
    </Space> },
  ]

  return <Modal open={open} title="Yêu cầu nâng gói dịch vụ" onCancel={onClose} footer={<Button onClick={onClose}>Đóng</Button>} width={900}>
    {rows.length === 0 && !loading && <Tag color="green">Không có yêu cầu đang chờ duyệt</Tag>}
    <Table rowKey="id" loading={loading} columns={columns} dataSource={rows} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 760 }} />
  </Modal>
}
