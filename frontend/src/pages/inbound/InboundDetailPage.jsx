import { useCallback, useEffect, useMemo, useState } from 'react'
import { Button, Col, Input, InputNumber, Modal, Row, Select, Steps, Table, Tag, Upload, message } from 'antd'
import {
  CheckCircleOutlined, ExclamationCircleOutlined, FilterOutlined, InfoCircleOutlined,
  LockOutlined, PlusOutlined, PlusSquareOutlined, SaveOutlined,
  SkinOutlined, TableOutlined, UploadOutlined, CarOutlined, EnvironmentOutlined,
} from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import inboundApi from '../../api/inboundApi'
import inboundAttachmentApi from '../../api/inboundAttachmentApi'
import warehouseLocationApi from '../../api/warehouseLocationApi'

import PageHeader from '../../components/common/PageHeader'
import Loading from '../../components/common/Loading'
import SegmentedBar from '../../components/common/SegmentedBar'
import ConfirmModal from '../../components/common/ConfirmModal'
import { APPEARANCE_OPTIONS } from '../../constants/statuses'
import { enumLabel } from '../../utils/enumLabels'
import { formatNumber } from '../../utils/formatCurrency'
import { formatDateTime } from '../../utils/formatDate'

const isCounted = (l) => l.actual !== null && l.actual !== undefined
const diffOf = (l) => (isCounted(l) ? l.actual - l.expected : 0)
const isAbnormal = (l) => diffOf(l) !== 0 || l.damaged > 0
const needsReport = (l) => isAbnormal(l) && !l.note?.trim()
const pad = (n) => String(n).padStart(2, '0')

function DiffTag({ line }) {
  if (!isCounted(line)) return <Tag style={{ margin: 0 }}>Chưa đếm</Tag>
  const d = diffOf(line)
  if (d === 0) return <Tag color="cyan" icon={<CheckCircleOutlined />} style={{ margin: 0 }}>Khớp 100%</Tag>
  if (d < 0) return <Tag color="error" style={{ margin: 0 }}>{d} {line.unit.toLowerCase()} (Thiếu/Lỗi)</Tag>
  return <Tag color="warning" style={{ margin: 0 }}>+{d} {line.unit.toLowerCase()} (Dư)</Tag>
}

export default function InboundDetailPage() {
  const { id } = useParams()
  const navigate = useNavigate()

  const [receipt, setReceipt] = useState(null)
  const [lines, setLines] = useState([])
  const [warehouseLocations, setWarehouseLocations] = useState([])
  const [loading, setLoading] = useState(true)
  const [activeSku, setActiveSku] = useState(null)
  const [onlyAbnormal, setOnlyAbnormal] = useState(false)
  const [editing, setEditing] = useState(null)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [reportOpen, setReportOpen] = useState(false)
  const [reportLoading, setReportLoading] = useState(false)
  const [discrepancyReport, setDiscrepancyReport] = useState(null)
  const [, setSubmitting] = useState(false) 

  const load = useCallback(async () => {
    try {
      const r = await inboundApi.getReceiptById(id)
      setReceipt(r)
      setLines(r.lines ?? [])
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được chi tiết phiếu nhập')
    } finally {
      setLoading(false)
    }
  }, [id])

  useEffect(() => { load() }, [load])

  useEffect(() => {
    let active = true
    warehouseLocationApi.getLocations({ activeOnly: true })
      .then((rows) => { if (active) setWarehouseLocations(rows) })
      .catch((error) => message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? 'Không tải được danh mục vị trí BIN/Rack'))
    return () => { active = false }
  }, [])

  const patchLine = useCallback((sku, patch) => {
    setLines((ls) => ls.map((l) => (l.sku === sku ? { ...l, ...patch } : l)))
  }, [])

  const addQty = (sku, n) => {
    setLines((ls) => ls.map((l) => (l.sku === sku ? { ...l, actual: (l.actual ?? 0) + n } : l)))
  }

  // ===== Tổng hợp =====
  const stats = useMemo(() => {
    const expected = lines.reduce((s, l) => s + l.expected, 0)
    const counted = lines.reduce((s, l) => s + (l.actual ?? 0), 0)
    const damaged = lines.reduce((s, l) => s + (l.damaged ?? 0), 0)
    const shortage = Math.min(counted - expected, 0)
    const countedLines = lines.filter(isCounted).length
    const pct = expected ? Math.min((counted / expected) * 100, 100) : 0
    return { expected, counted, damaged, shortage, countedLines, pct, abnormal: lines.filter(isAbnormal).length }
  }, [lines])

  const allCounted = lines.length > 0 && stats.countedLines === lines.length
  const canCount = receipt?.status === 'RECEIVING'

  const quickAdd = (n) => {
    if (!activeSku) return message.warning('Hãy tìm và chọn SKU trong phiếu trước')
    addQty(activeSku, n)
  }
  const activeLine = lines.find((l) => l.sku === activeSku)
  const boxQty = activeLine?.packSize ?? 10

  // ===== Lưu tạm & xác nhận =====
  const buildPayload = () => ({
    items: lines.map((l) => ({
      itemId: l.itemId,
      actualQuantity: l.actual,
      damagedQuantity: l.damaged,
      locationCode: l.bin && l.bin !== '—' ? l.bin : undefined,
      note: [l.appearance && l.appearance !== 'OK' ? `Tình trạng: ${l.appearance}` : '', l.note].filter(Boolean).join(' — ') || undefined,
    })),
  })

  const hasValidLocations = () => {
    const invalidLine = lines.find((line) => line.bin && line.bin !== '—' && !/^Z[A-Z]-[A-Z0-9]+(?:-[A-Z0-9]+)*$/i.test(line.bin.trim()))
    if (!invalidLine) return true
    message.error(`Vị trí của ${invalidLine.sku} sai định dạng. Dùng dạng ZA-R04-S02-B12.`)
    return false
  }

  const saveDraft = async () => {
    if (!hasValidLocations()) return
    try {
      await inboundApi.saveDraft(id, buildPayload())
      message.success('Đã lưu tạm phiếu kiểm đếm')
    } catch (error) {
      message.error(error?.response?.data?.message ?? 'Không lưu được kết quả kiểm đếm')
    }
  }

  const requestConfirm = useCallback(() => {
    const invalidLine = lines.find((line) => line.bin && line.bin !== '—' && !/^Z[A-Z]-[A-Z0-9]+(?:-[A-Z0-9]+)*$/i.test(line.bin.trim()))
    if (invalidLine) return message.error(`Vị trí của ${invalidLine.sku} sai định dạng. Dùng dạng ZA-R04-S02-B12.`)
    const missingLocation = lines.find((line) => !line.bin || line.bin === '—')
    if (missingLocation) return message.error(`Chọn vị trí BIN/Rack cho ${missingLocation.sku} trước khi xác nhận nhập kho.`)
    if (!allCounted) {
      return message.error('409 RECEIPT_NOT_FULLY_COUNTED: còn dòng SKU chưa được kiểm đếm')
    }
    const missing = lines.find(needsReport)
    if (missing) {
      setEditing(missing)
      return message.error(`Dòng ${missing.sku} bị lệch/hư hỏng: cần ghi chú biên bản trước khi xác nhận`)
    }
    setConfirmOpen(true)
  }, [allCounted, lines])

  const doConfirm = async () => {
    setSubmitting(true)
    try {
      // Số lượng trong bảng được giữ ở state cục bộ; lưu toàn bộ kết quả trước khi chốt tồn kho.
      await inboundApi.saveCounting(id, buildPayload())
      await inboundApi.confirmReceipt(id)
      message.success(`Đã xác nhận nhập kho ${receipt?.id ?? id}: +${formatNumber(stats.counted)} vào tồn kho khả dụng`)
      navigate('/staff/inbound')
    } catch (e) {
      const code = e?.response?.data?.error?.code ?? e?.response?.data?.code
      const apiMessage = e?.response?.data?.error?.message
        ?? e?.response?.data?.message
        ?? e?.message
        ?? 'Không thể xác nhận phiếu nhập.'
      if (code === 'INVALID_RECEIPT_STATUS') {
        message.error(`Trạng thái phiếu đã thay đổi; hiện không còn ở trạng thái ${enumLabel('RECEIVING')}. Đang tải lại dữ liệu.`)
      } else {
        message.error(code ? `${code}: ${apiMessage}` : apiMessage)
      }
      await load()
    } finally {
      setSubmitting(false)
      setConfirmOpen(false)
    }
  }

  const openDiscrepancyReport = async () => {
    setReportOpen(true)
    setReportLoading(true)
    try {
      setDiscrepancyReport(await inboundApi.getDiscrepancyReport(id))
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được biên bản chênh lệch')
    } finally {
      setReportLoading(false)
    }
  }

  useEffect(() => {
    const onKey = (e) => {
      if (e.key === 'Enter' && e.target === document.body && receipt?.status === 'RECEIVING' && !editing && !confirmOpen) requestConfirm()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [requestConfirm, editing, confirmOpen, receipt?.status])

  if (loading || !receipt) return <Loading />

  const visibleLines = onlyAbnormal ? lines.filter(isAbnormal) : lines

  const columns = [
    {
      title: 'MẶT HÀNG / SKU', width: 320,
      render: (_, l) => (
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <div className="thumb" style={{ background: l.thumb }}><SkinOutlined /></div>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis', maxWidth: 240 }} title={l.name}>{l.name}</div>
            <div className="mono text-muted">{l.sku}</div>
          </div>
        </div>
      ),
    },
    { title: 'QUY CÁCH & ĐVT', width: 170, render: (_, l) => <div><b>{l.unit}</b><div className="text-muted">{l.packLabel}</div></div> },
    { title: 'DỰ KIẾN', dataIndex: 'expected', align: 'right', width: 90, render: (v) => <b className="mono">{formatNumber(v)}</b> },
    {
      title: 'THỰC TẾ ĐẾM', width: 150,
      render: (_, l) => (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
          <InputNumber
            min={0} precision={0} value={l.actual} style={{ width: 96 }}
            status={diffOf(l) !== 0 ? 'error' : undefined}
            onFocus={() => setActiveSku(l.sku)}
            onChange={(v) => patchLine(l.sku, { actual: v })}
            disabled={!canCount}
            aria-label={`Số lượng thực đếm ${l.sku}`}
          />
          <span className="text-muted">{l.unit}</span>
        </span>
      ),
    },
    { title: 'CHÊNH LỆCH', width: 170, align: 'center', render: (_, l) => <DiffTag line={l} /> },
    {
      title: 'VỊ TRÍ BIN/RACK', width: 210,
      render: (_, l) => <Select
        allowClear
        showSearch
        optionFilterProp="label"
        value={l.bin === '—' ? undefined : l.bin}
        placeholder="Chọn BIN/Rack"
        notFoundContent="Chưa có vị trí BIN/Rack hoạt động"
        disabled={!canCount}
        aria-label={`Vị trí BIN/Rack ${l.sku}`}
        options={warehouseLocations.map((location) => ({
          value: location.locationCode,
          label: `${location.locationCode} · Zone ${location.zoneCode}`,
        }))}
        onChange={(locationCode) => patchLine(l.sku, { bin: locationCode ?? '—' })}
      />,
    },
    {
      title: 'THAO TÁC', width: 110, align: 'center',
      render: (_, l) => (
        <Button size="small" type={isAbnormal(l) ? 'primary' : 'default'} danger={isAbnormal(l)}
          icon={isAbnormal(l) ? <ExclamationCircleOutlined /> : <InfoCircleOutlined />} onClick={() => setEditing(l)}>
          Chi tiết
        </Button>
      ),
    },
  ]

  return (
    <div className="page">
      <PageHeader
        eyebrow="TIẾP NHẬN HÀNG / PHIẾU KIỂM ĐẾM"
        title={`Phiếu Kiểm Đếm Thực Tế & Nhập Kho: ${receipt.id}`}
        extra={
          <div style={{ display: 'flex', gap: 8 }}>
            {receipt.status === 'CONFIRMED' ? (
              <Button icon={<InfoCircleOutlined />} onClick={openDiscrepancyReport}>Biên bản chênh lệch</Button>
            ) : (
              <>
                <Button icon={<SaveOutlined />} onClick={saveDraft}>Lưu tạm</Button>
                <Button type="primary" icon={<LockOutlined />} onClick={requestConfirm}>
                  Xác nhận nhập kho & Cập nhật tồn kho (Idempotent)
                </Button>
              </>
            )}
          </div>
        }
      />

      {/* Thông tin phiếu */}
      <div className="card-flat">
        <Row gutter={[24, 12]}>
          <Col xs={24} md={7}>
            <div className="text-muted">Khách hàng chủ hàng</div>
            <b style={{ fontSize: 15 }}>{receipt.customer}</b>
            <div className="mono text-muted">Mã KH: {receipt.customerCode}</div>
          </Col>
          <Col xs={24} md={6}>
            <div className="text-muted">Phương tiện & Đơn vị vận tải</div>
            <b><CarOutlined /> {receipt.vehicle}</b>
          </Col>
          <Col xs={24} md={7}>
            <div className="text-muted">Khu vực kiểm tra & Hạ hàng</div>
            <b style={{ color: '#006767' }}><EnvironmentOutlined /> {receipt.zone}</b>
            <div className="text-muted">{receipt.dock} • Nhiệt độ: {receipt.temperature}</div>
          </Col>
          <Col xs={24} md={4}>
            <div className="text-muted">Thời gian tạo phiếu</div>
            <b className="mono">{formatDateTime(receipt.createdAt)}</b>
          </Col>
        </Row>
        <Steps
          size="small" style={{ marginTop: 16 }} current={2}
          items={[
            { title: 'Chờ tiếp nhận (Đã duyệt PO)' },
            { title: 'Đang tiếp nhận tại Dock' },
            { title: 'Đang kiểm đếm thực tế' },
            { title: 'Chốt @Transactional Commit' },
          ]}
        />
      </div>

      {/* Chọn SKU để kiểm đếm thủ công + tiến độ */}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col xs={24} lg={14}>
          <div className="card-flat" style={{ height: '100%' }}>
            <Select
              showSearch allowClear size="large" value={activeSku ?? undefined}
              onChange={(sku) => setActiveSku(sku ?? null)}
              optionFilterProp="label" style={{ width: '100%' }}
              placeholder="Tìm và chọn SKU trong phiếu để kiểm đếm"
              options={lines.map((line) => ({ value: line.sku, label: `${line.sku} · ${line.name}` }))}
            />
            <div style={{ display: 'flex', gap: 8, marginTop: 16, alignItems: 'center' }}>
              <Button icon={<PlusOutlined />} disabled={!canCount} onClick={() => quickAdd(1)}>+1 Kiểm đếm nhanh</Button>
              <Button icon={<PlusSquareOutlined />} disabled={!canCount} onClick={() => quickAdd(boxQty)}>+{boxQty} (Nguyên thùng)</Button>
            </div>
          </div>
        </Col>
        <Col xs={24} lg={10}>
          <div className="card-flat" style={{ height: '100%' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
              <span className="eyebrow">Tiến độ kiểm đếm thực địa</span>
              <b style={{ color: '#0057c2' }}>{(Math.floor(stats.pct * 10) / 10).toFixed(1)}%</b>
            </div>
            <SegmentedBar parts={[
              { value: stats.pct, color: '#0057c2' },
              { value: Math.min((Math.abs(stats.shortage) / (stats.expected || 1)) * 100, 100 - stats.pct), color: '#ba1a1a' },
            ]} />
            <div className="text-muted mono" style={{ display: 'flex', justifyContent: 'space-between', marginTop: 4, marginBottom: 12 }}>
              <span>0 cái</span><span>MỤC TIÊU: {formatNumber(stats.expected)} CÁI</span>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 8, textAlign: 'center' }}>
              {[
                ['Dự kiến', formatNumber(stats.expected), '#eff4ff', undefined],
                ['Thực đếm', formatNumber(stats.counted), '#dce9ff', '#0057c2'],
                ['Thiếu', stats.shortage === 0 ? '0' : formatNumber(stats.shortage), '#ffdad6', '#ba1a1a'],
                ['Hư hỏng', pad(stats.damaged), '#eff4ff', '#ba1a1a'],
              ].map(([label, value, bg, color]) => (
                <div key={label} style={{ background: bg, borderRadius: 8, padding: '8px 4px' }}>
                  <div className="text-muted">{label}</div>
                  <div style={{ fontSize: 20, fontWeight: 600, color }}>{value}</div>
                </div>
              ))}
            </div>
          </div>
        </Col>
      </Row>

      {/* Bảng đối chiếu */}
      <div className="card-flat">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
          <b style={{ fontSize: 15 }}>Danh mục mặt hàng đối chiếu ({lines.length} SKUs)</b>
          <Button icon={<FilterOutlined />} type={onlyAbnormal ? 'primary' : 'default'} onClick={() => setOnlyAbnormal((v) => !v)}>
            Lọc bất thường ({stats.abnormal})
          </Button>
        </div>
        <Table
          rowKey="sku" columns={columns} dataSource={visibleLines} pagination={false} scroll={{ x: 1000 }}
          rowClassName={(l) => (isAbnormal(l) ? 'row-danger' : l.sku === activeSku ? 'row-active' : '')}
          onRow={(l) => ({ onClick: () => setActiveSku(l.sku) })}
        />
      </div>

      {/* key={editing?.sku} → đổi SKU là remount, không cần useEffect để sync form */}
      <LineDetailModal
        key={editing?.sku ?? 'none'}
        line={editing}
        receiptId={id}
        readOnly={!canCount}
        onClose={() => setEditing(null)}
        onSave={(sku, patch) => { patchLine(sku, patch); setEditing(null) }}
      />

      <ConfirmModal
        open={confirmOpen}
        title="Xác nhận nhập kho?"
        content={
          <div>
            <p>Hệ thống sẽ cập nhật tồn kho cho <b>{receipt.customer}</b> trong một transaction duy nhất.</p>
            <ul style={{ margin: 0, paddingLeft: 18 }}>
              <li>Cộng vào tồn kho khả dụng: <b>{formatNumber(stats.counted - stats.damaged)} cái</b></li>
              <li>Hàng hư hỏng chuyển khu cách ly QA: <b>{stats.damaged} cái</b></li>
              <li>Thiếu so với ASN: <b>{Math.abs(stats.shortage)} cái</b></li>
            </ul>
            <p style={{ marginTop: 8, color: '#ba1a1a' }}>Không thể hoàn tác số lượng sau khi chốt giao dịch.</p>
          </div>
        }
        onOk={doConfirm}
        onCancel={() => setConfirmOpen(false)}
      />
      <Modal
        open={reportOpen}
        onCancel={() => setReportOpen(false)}
        title={`Biên bản chênh lệch: ${discrepancyReport?.receiptCode ?? receipt.id}`}
        footer={<Button onClick={() => setReportOpen(false)}>Đóng</Button>}
        width={820}
      >
        <div style={{ display: 'flex', gap: 24, marginBottom: 12 }}>
          <span>Thiếu tổng: <b>{formatNumber(discrepancyReport?.shortageTotal ?? 0)}</b></span>
          <span>Hư hỏng tổng: <b>{formatNumber(discrepancyReport?.damagedTotal ?? 0)}</b></span>
        </div>
        <Table
          rowKey="itemId"
          loading={reportLoading}
          pagination={false}
          dataSource={discrepancyReport?.items ?? []}
          columns={[
            { title: 'SKU / SẢN PHẨM', render: (_, item) => <><b>{item.sku}</b><div className="text-muted">{item.productName}</div></> },
            { title: 'DỰ KIẾN', dataIndex: 'expectedQuantity', align: 'right', render: (value) => formatNumber(value) },
            { title: 'THỰC TẾ', dataIndex: 'actualQuantity', align: 'right', render: (value) => value == null ? '—' : formatNumber(value) },
            { title: 'HƯ HỎNG', dataIndex: 'damagedQuantity', align: 'right', render: (value) => formatNumber(value) },
            { title: 'CHÊNH LỆCH', dataIndex: 'variance', align: 'right', render: (value) => value == null ? '—' : formatNumber(value) },
            { title: 'GHI CHÚ', dataIndex: 'note' },
          ]}
          locale={{ emptyText: 'Phiếu này không có dòng chênh lệch hoặc hư hỏng' }}
        />
      </Modal>
    </div>
  )
}

// Modal chi tiết dòng: tình trạng ngoại quan, hàng hỏng, ghi chú & biên bản
function LineDetailModal({ line, receiptId, readOnly = false, onClose, onSave }) {
  // ✅ init trực tiếp từ prop — component được key bởi sku nên tự remount khi đổi dòng
  const [form, setForm] = useState(() =>
    line ? { appearance: line.appearance, damaged: line.damaged, note: line.note } : null,
  )
  const [files, setFiles] = useState([])
  useEffect(() => {
    if (!line?.itemId || !receiptId) return
    inboundAttachmentApi.getAll(receiptId, line.itemId)
      .then((rows) => setFiles(rows.map((row) => ({ uid: String(row.id), id: row.id, name: row.originalFileName, status: 'done' }))))
      .catch(() => setFiles([]))
  }, [line?.itemId, receiptId])

  if (!line || !form) return null
  const diff = diffOf(line)
  const mustReport = diff !== 0 || form.damaged > 0

  return (
    <Modal
      open
      title={`Chi tiết dòng ${line.sku}`}
      onCancel={onClose}
      okText={readOnly ? 'Đóng' : 'Lưu'}
      cancelText={readOnly ? undefined : 'Hủy'}
      footer={readOnly ? <Button onClick={onClose}>Đóng</Button> : undefined}
      onOk={() => {
        if (readOnly) return onClose()
        if (mustReport && !form.note.trim()) return message.error('Dòng lệch/hư hỏng cần ghi chú biên bản')
        onSave(line.sku, form)
      }}
    >
      <div style={{ marginBottom: 12 }}>
        <b>{line.name}</b>
        <div className="text-muted">Dự kiến {formatNumber(line.expected)} • Thực đếm {line.actual ?? '—'} {line.unit.toLowerCase()}</div>
      </div>
      <div className="text-muted" style={{ marginBottom: 4 }}>Tình trạng ngoại quan</div>
      <Select style={{ width: '100%', marginBottom: 12 }} value={form.appearance} options={APPEARANCE_OPTIONS}
        disabled={readOnly}
        onChange={(appearance) => setForm((f) => ({ ...f, appearance }))} />
      <div className="text-muted" style={{ marginBottom: 4 }}>Số lượng hư hỏng / móp méo</div>
      <InputNumber min={0} max={line.actual ?? undefined} precision={0} style={{ width: '100%', marginBottom: 12 }} value={form.damaged}
        disabled={readOnly}
        onChange={(damaged) => setForm((f) => ({ ...f, damaged: damaged ?? 0 }))} />
      <div className="text-muted" style={{ marginBottom: 4 }}>Ghi chú & biên bản {mustReport && <span style={{ color: '#ba1a1a' }}>(bắt buộc)</span>}</div>
      <Input.TextArea rows={3} value={form.note} onChange={(e) => setForm((f) => ({ ...f, note: e.target.value }))}
        disabled={readOnly}
        placeholder="VD: Móp 02 thùng, thiếu 15 cái so với ASN. Đã lập biên bản." style={{ marginBottom: 12 }} />
      {mustReport && !readOnly && (
        <Upload listType="picture" multiple fileList={files} customRequest={async ({ file, onSuccess, onError }) => {
          try {
            const row = await inboundAttachmentApi.upload(receiptId, line.itemId, file)
            onSuccess(row)
            setFiles((current) => current.map((entry) => entry.uid === file.uid ? { ...entry, id: row.id, name: row.originalFileName, status: 'done' } : entry))
          } catch (error) { onError(error); message.error(error?.response?.data?.message ?? 'Không tải được file') }
        }} onChange={({ fileList }) => setFiles(fileList)} onRemove={async (file) => {
          if (file.id) await inboundAttachmentApi.remove(receiptId, line.itemId, file.id)
          return true
        }} onDownload={(file) => file.id && inboundAttachmentApi.download(receiptId, line.itemId, file.id, file.name)}>
          <Button icon={<UploadOutlined />}>Đính kèm ảnh hiện trường</Button>
        </Upload>
      )}
    </Modal>
  )
}
