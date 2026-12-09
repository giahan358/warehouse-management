import { useCallback, useEffect, useMemo, useState } from 'react'
import { Button, Col, Input, InputNumber, Modal, Row, Select, Table, Tag, Upload, message } from 'antd'
import {
  CheckCircleOutlined, ExclamationCircleOutlined, FilterOutlined, InfoCircleOutlined,
  LockOutlined, SaveOutlined,
  SkinOutlined, UploadOutlined, CarOutlined, EnvironmentOutlined,
} from '@ant-design/icons'
import { useNavigate, useParams } from 'react-router-dom'
import inboundApi from '../../api/inboundApi'
import inboundAttachmentApi from '../../api/inboundAttachmentApi'

import PageHeader from '../../components/common/PageHeader'
import Loading from '../../components/common/Loading'
import SegmentedBar from '../../components/common/SegmentedBar'
import ConfirmModal from '../../components/common/ConfirmModal'
import InboundDamageFields from '../../components/forms/InboundDamageFields'
import { enumLabel } from '../../utils/enumLabels'
import { formatNumber } from '../../utils/formatCurrency'
import { formatDateTime } from '../../utils/formatDate'
import { formatCountingNote, isDamageAppearance } from '../../utils/inboundCountingNote'
import { canCountReceipt } from '../../utils/inboundWorkflow'

const isCounted = (l) => l.actual !== null && l.actual !== undefined
const diffOf = (l) => (isCounted(l) ? l.actual - l.expected : 0)
const isAbnormal = (l) => diffOf(l) !== 0 || l.damaged > 0
const pad = (n) => String(n).padStart(2, '0')

function DiffTag({ line }) {
  if (!isCounted(line)) return <Tag style={{ margin: 0 }}>Chưa đếm</Tag>
  const d = diffOf(line)
  if (d === 0 && line.damaged > 0) return <Tag color="error" icon={<ExclamationCircleOutlined />}
    style={{ margin: 0, whiteSpace: 'normal' }}>Đủ số lượng · Có hàng hỏng</Tag>
  if (d === 0) return <Tag color="cyan" icon={<CheckCircleOutlined />} style={{ margin: 0 }}>Khớp 100%</Tag>
  if (d < 0) return <Tag color="error" style={{ margin: 0 }}>{d} {line.unit.toLowerCase()} (Thiếu/Lỗi)</Tag>
  return <Tag color="warning" style={{ margin: 0 }}>+{d} {line.unit.toLowerCase()} (Dư)</Tag>
}

export default function InboundDetailPage() {
  const { id } = useParams()
  const navigate = useNavigate()

  const [receipt, setReceipt] = useState(null)
  const [lines, setLines] = useState([])
  const [loading, setLoading] = useState(true)
  const [activeSku, setActiveSku] = useState(null)
  const [onlyAbnormal, setOnlyAbnormal] = useState(false)
  const [editing, setEditing] = useState(null)
  const [entryOpen, setEntryOpen] = useState(false)
  const [reportSku, setReportSku] = useState(null)
  const [reportDrafts, setReportDrafts] = useState({})
  const [reportSaving, setReportSaving] = useState(false)
  const [reportFiles, setReportFiles] = useState([])
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [reportOpen, setReportOpen] = useState(false)
  const [reportLoading, setReportLoading] = useState(false)
  const [discrepancyReport, setDiscrepancyReport] = useState(null)
  const [submitting, setSubmitting] = useState(false)
  const [placements, setPlacements] = useState([])
  const [placementError, setPlacementError] = useState('')

  const load = useCallback(async () => {
    try {
      const r = await inboundApi.getReceiptById(id)
      let locationRows = []
      try {
        if (r.status === 'RECEIVING') locationRows = await inboundApi.getLocationOptions(id)
        setPlacementError('')
      } catch (error) {
        setPlacementError(error?.response?.data?.error?.message ?? 'Không tải được vị trí lưu kho. Vui lòng tải lại phiếu.')
      }
      setPlacements(locationRows)
      setReceipt(r)
      setLines((r.lines ?? []).map(line => {
        const placement = locationRows.find(row => row.itemId === line.itemId)
        return placement?.locked ? { ...line, bin: placement.locationCode || '—' } : line
      }))
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được chi tiết phiếu nhập')
    } finally {
      setLoading(false)
    }
  }, [id])

  useEffect(() => { Promise.resolve().then(load) }, [load])

  const patchLine = useCallback((sku, patch) => {
    setLines((ls) => ls.map((l) => (l.sku === sku ? { ...l, ...patch } : l)))
    setReportDrafts(current => { const next = { ...current }; delete next[sku]; return next })
  }, [])

  // ===== Tổng hợp =====
  const stats = useMemo(() => {
    const expected = lines.reduce((s, l) => s + l.expected, 0)
    const counted = lines.reduce((s, l) => s + (l.actual ?? 0), 0)
    const damaged = lines.reduce((s, l) => s + (l.damaged ?? 0), 0)
    const shortage = -lines.reduce((sum, line) => sum + Math.max(line.expected - (line.actual ?? 0), 0), 0)
    const countedLines = lines.filter(isCounted).length
    const pct = expected ? Math.min((counted / expected) * 100, 100) : 0
    return { expected, counted, damaged, shortage, countedLines, pct, abnormal: lines.filter(isAbnormal).length }
  }, [lines])

  const allCounted = lines.length > 0 && stats.countedLines === lines.length
  const canCount = canCountReceipt(receipt)
  const reportLine = lines.find((line) => line.sku === reportSku)

  useEffect(() => {
    let active = true
    Promise.resolve().then(async () => {
      if (!active) return
      setReportFiles([])
      if (!entryOpen || !reportLine?.itemId) return
      const rows = await inboundAttachmentApi.getAll(id, reportLine.itemId)
      if (active) setReportFiles(rows.map((row) => ({ uid: String(row.id), id: row.id, name: row.originalFileName, status: 'done' })))
    })
      .catch(() => { if (active) setReportFiles([]) })
    return () => { active = false }
  }, [id, reportLine?.itemId, entryOpen])

  // ===== Lưu tạm & xác nhận =====
  const buildPayload = (drafts = reportDrafts) => ({
    items: lines.map((l) => ({
      itemId: l.itemId,
      actualQuantity: l.actual == null ? null : l.actual - (drafts[l.sku]?.damaged ?? l.damaged ?? 0),
      damagedQuantity: drafts[l.sku]?.damaged ?? l.damaged,
      locationCode: l.bin && l.bin !== '—' ? l.bin : undefined,
      note: formatCountingNote((drafts[l.sku]?.damaged ?? l.damaged ?? 0) > 0
        ? (drafts[l.sku] ?? l).appearance : 'OK', drafts[l.sku]?.note ?? l.note),
    })),
  })

  const applyAssignedLocations = (savedResult) => {
    const savedItems = Array.isArray(savedResult) ? savedResult : savedResult?.items ?? []
    const assigned = new Map(savedItems.map((item) => [item.itemId, item.locationCode]))
    if (!assigned.size) return
    setLines((current) => current.map((line) => assigned.has(line.itemId)
      ? { ...line, bin: assigned.get(line.itemId) || '—' }
      : line))
  }

  const saveDraft = async () => {
    if (!canCount) return message.warning('Cần check-in vào Dock trước khi kiểm đếm')
    const missingAppearance = lines.find(line => {
      const value = reportDrafts[line.sku] ?? line
      return value.damaged > 0 && !isDamageAppearance(value.appearance)
    })
    if (missingAppearance) return message.error(`Chọn tình trạng hư hỏng cho ${missingAppearance.name}`)
    try {
      const savedResult = await inboundApi.saveDraft(id, buildPayload())
      applyAssignedLocations(savedResult)
      message.success('Đã lưu tạm kết quả kiểm đếm và vị trí lưu kho.')
    } catch (error) {
      message.error(error?.response?.data?.message ?? 'Không lưu được kết quả kiểm đếm')
    }
  }

  const startDiscrepancyReport = useCallback((sku) => {
    const discrepant = lines.filter(isAbnormal)
    const drafts = Object.fromEntries(discrepant.map((line) => [line.sku, {
      appearance: line.appearance ?? 'OK',
      damaged: line.damaged ?? 0,
      note: line.note ?? '',
    }]))
    setReportDrafts(drafts)
    setReportSku(sku && drafts[sku] ? sku : discrepant[0]?.sku ?? null)
    setEntryOpen(true)
  }, [lines])

  const saveDiscrepancyTemporary = async () => {
    if (!canCount) return message.warning('Cần check-in vào Dock trước khi kiểm đếm')
    if (!reportSku) return
    const selectedLine = lines.find((line) => line.sku === reportSku)
    const selectedDraft = reportDrafts[reportSku]
    if (!selectedLine || !selectedDraft?.note?.trim()) {
      message.error('Nhập ghi chú biên bản cho mặt hàng đang chọn trước khi lưu tạm')
      return
    }
    if (selectedDraft.damaged > selectedLine.actual) return message.error('Số hàng hỏng vượt tổng số thực đếm')
    if (selectedDraft.damaged > 0 && !isDamageAppearance(selectedDraft.appearance)) return message.error('Chọn tình trạng hư hỏng trước khi lưu')
    setReportSaving(true)
    try {
      const saved = await inboundApi.saveDraft(id, buildPayload(reportDrafts))
      applyAssignedLocations(saved)
      setLines((current) => current.map((line) => {
        const draft = reportDrafts[line.sku]
        return draft ? { ...line, appearance: draft.damaged > 0 ? draft.appearance : 'OK', damaged: draft.damaged, note: draft.note.trim() } : line
      }))
      message.success(`Đã lưu tạm biên bản cho ${selectedLine.name}. Chọn mặt hàng lệch tiếp theo.`)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không lưu được biên bản tạm')
    } finally {
      setReportSaving(false)
    }
  }

  const requestConfirm = useCallback(() => {
    if (!canCount) return message.warning('Cần check-in vào Dock trước khi kiểm đếm')
    if (!allCounted) {
      return message.error('Còn mặt hàng chưa được kiểm đếm')
    }
    const discrepant = lines.filter(isAbnormal)
    if (discrepant.length) {
      startDiscrepancyReport()
      return
    }
    setConfirmOpen(true)
  }, [canCount, allCounted, lines, startDiscrepancyReport])

  const doConfirm = async () => {
    if (!canCount) return message.warning('Cần check-in vào Dock trước khi kiểm đếm')
    if (placementError) return message.error(placementError)
    const missingLocation = lines.find(line => !line.bin || line.bin === '—')
    if (missingLocation) return message.error(`Chọn vị trí BIN/Rack cho ${missingLocation.name} trước khi xác nhận nhập kho.`)
    const missingAppearance = lines.find(line => {
      const value = reportDrafts[line.sku] ?? line
      return value.damaged > 0 && !isDamageAppearance(value.appearance)
    })
    if (missingAppearance) return message.error(`Chọn tình trạng hư hỏng cho ${missingAppearance.name}`)
    const invalid = lines.find(line => (reportDrafts[line.sku]?.damaged ?? line.damaged ?? 0) > (line.actual ?? 0))
    if (invalid) return message.error(`Số hàng hỏng của ${invalid.name} vượt tổng số thực đếm`)
    const missing = lines.find((line) => isAbnormal(line) && !reportDrafts[line.sku]?.note?.trim() && !line.note?.trim())
    if (missing) {
      message.error(`Cần ghi chú chênh lệch cho ${missing.name} trước khi xác nhận`)
      setConfirmOpen(false)
      startDiscrepancyReport(missing.sku)
      return
    }
    setSubmitting(true)
    try {
      // Số lượng trong bảng được giữ ở state cục bộ; lưu toàn bộ kết quả trước khi chốt tồn kho.
      const savedResult = await inboundApi.saveCounting(id, buildPayload())
      applyAssignedLocations(savedResult)
      await inboundApi.confirmReceipt(id)
      const damaged = lines.reduce((sum, line) => sum + (reportDrafts[line.sku]?.damaged ?? line.damaged ?? 0), 0)
      message.success(`Đã xác nhận nhập kho ${receipt?.id ?? id}: +${formatNumber(stats.counted - damaged)} vào tồn kho khả dụng`)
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
      setEntryOpen(false)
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
      if (e.key === 'Enter' && e.target === document.body && canCount && !editing && !confirmOpen) requestConfirm()
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [requestConfirm, editing, confirmOpen, canCount])

  if (loading || !receipt) return <Loading />

  const visibleLines = onlyAbnormal ? lines.filter(isAbnormal) : lines
  const allDiscrepanciesReported = lines.filter(isAbnormal).every((line) => {
    const value = reportDrafts[line.sku] ?? line
    return value.note?.trim() && (!(value.damaged > 0) || isDamageAppearance(value.appearance))
  })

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
      title: 'VỊ TRÍ BIN/RACK', width: 270,
      render: (_, l) => {
        const placement = placements.find(row => row.itemId === l.itemId)
        if (!canCount || placement?.locked) return <div>
          <span className="mono">{l.bin || '—'}</span>
          {canCount && <div className="text-muted">{placement.reason}</div>}
        </div>
        const requiredVolume = Number(placement?.volumeM3 ?? 0) * Math.max(0, (l.actual ?? l.expected) - (l.damaged ?? 0))
        const options = (placement?.options ?? []).map(option => {
          const planned = lines.filter(other => other.itemId !== l.itemId).reduce((sum, other) => {
            const policy = placements.find(row => row.itemId === other.itemId)
            const zoneId = policy?.locked ? policy.zoneId : policy?.options?.find(row => row.locationCode === other.bin)?.zoneId
            return zoneId === option.zoneId ? sum + Number(policy?.volumeM3 ?? 0) * Math.max(0, (other.actual ?? other.expected) - (other.damaged ?? 0)) : sum
          }, 0)
          return { value: option.locationCode, label: `${option.locationCode} · ${option.zoneName}`,
            disabled: requiredVolume + planned > Number(option.availableVolumeM3) }
        })
        return <div>
          <Select showSearch optionFilterProp="label" style={{ width: '100%' }}
            aria-label={`Vị trí lưu kho ${l.sku}`} placeholder="Chọn vị trí lưu kho"
            value={l.bin && l.bin !== '—' ? l.bin : undefined} disabled={submitting || !!placementError || !placement}
            options={options} onChange={value => setLines(current => current.map(line => line.itemId === l.itemId ? { ...line, bin: value } : line))}
            notFoundContent="Không có vị trí phù hợp đủ sức chứa" />
          <div className="text-muted">{placementError || 'Chọn BIN/Rack đang hoạt động, thuộc zone phù hợp và đủ sức chứa.'}</div>
        </div>
      },
    },
    {
      title: 'THAO TÁC', width: 110, align: 'center',
      render: (_, l) => (
        <Button size="small" type={isAbnormal(l) ? 'primary' : 'default'} danger={isAbnormal(l)}
          icon={isAbnormal(l) ? <ExclamationCircleOutlined /> : <InfoCircleOutlined />}
          onClick={() => isAbnormal(l) && canCount ? startDiscrepancyReport(l.sku) : setEditing(l)}>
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
            ) : canCount ? (
              <>
                <Button icon={<SaveOutlined />} onClick={saveDraft}>Lưu tạm</Button>
                <Button type="primary" icon={<LockOutlined />} onClick={requestConfirm}>
                  Xác nhận nhập kho & Cập nhật tồn kho
                </Button>
              </>
            ) : null}
          </div>
        }
      />

      {!canCount && ['SCHEDULED', 'RECEIVING'].includes(receipt.status) && <div role="alert" className="card-flat" style={{ marginBottom: 16, background: '#fffbe6' }}>
        Cần chọn Dock và xác nhận check-in thành công tại màn hình lịch nhập kho trước khi kiểm đếm.
      </div>}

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
          <Col xs={24}>
            <div className="text-muted">Người kiểm đếm & xác nhận phiếu</div>
            <b>{receipt.confirmedByName || (receipt.confirmedBy ? `Tài khoản #${receipt.confirmedBy}` : 'Chưa xác nhận')}</b>
            {receipt.confirmedByRole && <span> · {enumLabel(receipt.confirmedByRole)}</span>}
          </Col>
        </Row>
      </div>

      {/* Tiến độ kiểm đếm */}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col span={24}>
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
              <span>0 đơn vị</span><span>MỤC TIÊU: {formatNumber(stats.expected)} ĐƠN VỊ</span>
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
          rowKey="sku" columns={columns} dataSource={visibleLines} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 1000 }}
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

      <Modal
        open={entryOpen}
        title="Ghi nhận chênh lệch kiểm đếm"
        width={680}
        onCancel={() => setEntryOpen(false)}
        okText="Lưu và xác nhận nhập kho"
        cancelText="Đóng"
        footer={[
          <Button key="close" onClick={() => setEntryOpen(false)}>Đóng</Button>,
          <Button key="draft" icon={<SaveOutlined />} loading={reportSaving} onClick={saveDiscrepancyTemporary}>Lưu tạm mặt hàng này</Button>,
          <Button key="finish" type="primary" loading={submitting} disabled={!allDiscrepanciesReported}
            onClick={doConfirm}>Lưu cuối cùng & xác nhận nhập kho</Button>,
        ]}
      >
        <div style={{ marginBottom: 12 }}>
          <div className="text-muted" style={{ marginBottom: 6 }}>Chọn mặt hàng bị lệch để ghi biên bản từng dòng</div>
          <Select
            showSearch optionFilterProp="label" value={reportSku ?? undefined}
            onChange={setReportSku} style={{ width: '100%' }}
            options={lines.filter(isAbnormal).map((line) => ({ value: line.sku, label: `${line.name} · ${line.sku} · lệch ${formatNumber(diffOf(line))} ${line.unit}` }))}
          />
        </div>
        {(() => {
          const line = lines.find((item) => item.sku === reportSku)
          const draft = reportDrafts[reportSku]
          if (!line || !draft) return <div className="text-muted">Phiếu không còn dòng lệch cần ghi nhận.</div>
          const difference = diffOf(line)
          const missingNote = !draft.note?.trim()
          return <>
            <div style={{ background: '#fff4f2', borderRadius: 8, padding: 12, marginBottom: 12 }}>
              <b>{line.name}</b><div className="mono text-muted">{line.sku}</div>
              <div style={{ marginTop: 6 }}>Dự kiến: <b>{formatNumber(line.expected)}</b> · Thực đếm: <b>{formatNumber(line.actual)}</b> · Chênh lệch: <b style={{ color: '#ba1a1a' }}>{formatNumber(difference)} {line.unit}</b></div>
            </div>
            <InboundDamageFields value={draft} actual={line.actual} sku={line.sku} disabled={!canCount}
              onChange={(patch) => setReportDrafts(current => ({ ...current, [reportSku]: { ...current[reportSku], ...patch } }))} />
            <div className="text-muted" style={{ marginBottom: 4 }}>Ghi chú & biên bản {missingNote && <span style={{ color: '#ba1a1a' }}>(bắt buộc)</span>}</div>
            <Input.TextArea rows={4} value={draft.note}
              onChange={(event) => setReportDrafts((current) => ({ ...current, [reportSku]: { ...current[reportSku], note: event.target.value } }))}
              placeholder="Mô tả số lượng thiếu/thừa hoặc tình trạng hàng thực tế." />
            <div style={{ marginTop: 12 }}>
              <Upload listType="picture" multiple fileList={reportFiles} customRequest={async ({ file, onSuccess, onError }) => {
                try {
                  const row = await inboundAttachmentApi.upload(id, line.itemId, file)
                  onSuccess(row)
                  setReportFiles((current) => current.map((entry) => entry.uid === file.uid
                    ? { ...entry, id: row.id, name: row.originalFileName, status: 'done' } : entry))
                } catch (error) { onError(error); message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? 'Không tải được file') }
              }} onChange={({ fileList }) => setReportFiles(fileList)} onRemove={async (file) => {
                if (file.id) await inboundAttachmentApi.remove(id, line.itemId, file.id)
                return true
              }} onDownload={(file) => file.id && inboundAttachmentApi.download(id, line.itemId, file.id, file.name)}>
                <Button icon={<UploadOutlined />}>Đính kèm ảnh hiện trường</Button>
              </Upload>
            </div>
          </>
        })()}
        <div className="text-muted" style={{ marginTop: 12 }}>
          Các dòng đã lưu tạm vẫn được giữ trên phiếu. Chọn dòng kế tiếp, ghi chú và lưu tạm; khi đã ghi đủ các dòng lệch, nhấn “Lưu cuối cùng & xác nhận nhập kho”.
        </div>
      </Modal>

      <ConfirmModal
        open={confirmOpen}
        title="Xác nhận nhập kho?"
        content={
          <div>
            <p>Hệ thống sẽ cập nhật tồn kho cho <b>{receipt.customer}</b>.</p>
            <ul style={{ margin: 0, paddingLeft: 18 }}>
              <li>Cộng vào tồn kho khả dụng: <b>{formatNumber(stats.counted - stats.damaged)} đơn vị</b></li>
              <li>Hàng hư hỏng không cộng tồn khả dụng: <b>{stats.damaged} đơn vị</b></li>
              <li>Thiếu so với ASN: <b>{Math.abs(stats.shortage)} đơn vị</b></li>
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
          pagination={{ pageSize: 10, showSizeChanger: false }}
          dataSource={discrepancyReport?.items ?? []}
          columns={[
            { title: 'SKU / SẢN PHẨM', render: (_, item) => <><b>{item.sku}</b><div className="text-muted">{item.productName}</div></> },
            { title: 'DỰ KIẾN', dataIndex: 'expectedQuantity', align: 'right', render: (value) => formatNumber(value) },
            { title: 'THỰC ĐẾM', dataIndex: 'actualQuantity', align: 'right', render: (value, item) => value == null ? '—' : formatNumber(Number(value) + Number(item.damagedQuantity ?? 0)) },
            { title: 'HƯ HỎNG', dataIndex: 'damagedQuantity', align: 'right', render: (value) => formatNumber(value) },
            { title: 'HÀNG TỐT', dataIndex: 'actualQuantity', align: 'right', render: (value) => value == null ? '—' : formatNumber(value) },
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
        if (form.damaged > (line.actual ?? 0)) return message.error('Số hàng hỏng vượt tổng số thực đếm')
        if (form.damaged > 0 && !isDamageAppearance(form.appearance)) return message.error('Chọn tình trạng hư hỏng trước khi lưu')
        if (mustReport && !form.note?.trim()) return message.error('Dòng lệch/hư hỏng cần ghi chú biên bản')
        onSave(line.sku, { ...form, appearance: form.damaged > 0 ? form.appearance : 'OK' })
      }}
    >
      <div style={{ marginBottom: 12 }}>
        <b>{line.name}</b>
        <div className="text-muted">Dự kiến {formatNumber(line.expected)} • Thực đếm {line.actual ?? '—'} {line.unit.toLowerCase()}</div>
      </div>
      <InboundDamageFields value={form} actual={line.actual} sku={line.sku} disabled={readOnly}
        onChange={(patch) => setForm(current => ({ ...current, ...patch }))} />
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
          } catch (error) { onError(error); message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? 'Không tải được file') }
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
