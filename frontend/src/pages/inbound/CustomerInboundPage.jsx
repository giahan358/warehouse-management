import { useCallback, useEffect, useRef, useState } from 'react';
import {
  CalendarOutlined,
  DeleteOutlined,
  EditOutlined,
  EyeOutlined,
  FileSearchOutlined,
  FileImageOutlined,
  PlusOutlined,
} from '@ant-design/icons';
import {
  Button,
  Card,
  Col,
  Descriptions,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Table,
  Tabs,
  Typography,
} from 'antd';
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi';
import inboundDraftApi from '../../api/inboundDraftApi';
import inboundAttachmentApi from '../../api/inboundAttachmentApi';
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import CustomerStatusTag from '../../components/common/CustomerStatusTag';
import { toApiDateTime, timeSlotForExpectedAt } from '../../utils/customerDateTime';
import useApiData from '../../utils/useApiData';
import { formatDate, formatNumber } from '../../utils/customerFormatters';
import { enumLabel } from '../../utils/enumLabels';
import { formatQuantityInput } from '../../utils/quantityInput';
import { countedQuantity, countedVariance } from '../../utils/inboundQuantities';

const pageSize = 10;

function localDateTimeValue(value) {
  if (!value) return null;
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return null;
  const localDate = new Date(date.getTime() - date.getTimezoneOffset() * 60000);
  return localDate.toISOString().slice(0, 16);
}

export default function InboundPage() {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState('');
  const [keyword, setKeyword] = useState('');
  const [searchText, setSearchText] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [editOpen, setEditOpen] = useState(false);
  const [itemOpen, setItemOpen] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [selectedReceipt, setSelectedReceipt] = useState(null);
  const [selectedItem, setSelectedItem] = useState(null);
  const [busy, setBusy] = useState(false);
  const [draftId, setDraftId] = useState(null);
  const [draftRows, setDraftRows] = useState([]);
  const [evidenceOpen, setEvidenceOpen] = useState(false);
  const [evidenceLoading, setEvidenceLoading] = useState(false);
  const [evidenceImages, setEvidenceImages] = useState([]);
  const [previewImage, setPreviewImage] = useState(null);
  const [discrepancyOpen, setDiscrepancyOpen] = useState(false);
  const [discrepancyReport, setDiscrepancyReport] = useState(null);
  const evidenceUrls = useRef([]);
  const [form] = Form.useForm();
  const [editForm] = Form.useForm();
  const [itemForm] = Form.useForm();

  useEffect(() => () => evidenceUrls.current.forEach((url) => URL.revokeObjectURL(url)), []);

  const openEvidence = async (item) => {
    if (!item.itemId) {
      message.info('Dòng sản phẩm này chưa có ảnh đính kèm.');
      return;
    }
    setEvidenceLoading(true);
    setEvidenceOpen(true);
    evidenceUrls.current.forEach((url) => URL.revokeObjectURL(url));
    evidenceUrls.current = [];
    setEvidenceImages([]);
    try {
      const attachments = await inboundAttachmentApi.getAll(selectedReceipt.id, item.itemId);
      const photos = attachments.filter((file) => file.contentType?.startsWith('image/'));
      const results = await Promise.allSettled(photos.map(async (file) => ({
        ...file,
        url: URL.createObjectURL(await inboundAttachmentApi.getFile(selectedReceipt.id, item.itemId, file.id)),
      })));
      const images = results.filter((result) => result.status === 'fulfilled').map((result) => result.value);
      evidenceUrls.current = images.map((image) => image.url);
      setEvidenceImages(images);
      if (results.some((result) => result.status === 'rejected')) message.warning('Một số ảnh không tải được. Bạn có thể thử mở lại sau.');
    } catch (error) {
      message.error(getApiErrorMessage(error));
      setEvidenceOpen(false);
    } finally {
      setEvidenceLoading(false);
    }
  };

  const closeEvidence = () => {
    setEvidenceOpen(false);
    evidenceUrls.current.forEach((url) => URL.revokeObjectURL(url));
    evidenceUrls.current = [];
    setEvidenceImages([]);
  };

  const loadReceipts = useCallback(
    () => customerApi.inbound.getList({ page, size: pageSize, status: status || undefined, keyword: keyword || undefined }),
    [keyword, page, status],
  );
  const loadCounts = useCallback(() => customerApi.inbound.getStatusCounts(), []);
  const loadProducts = useCallback(() => customerApi.products.getList({ page: 0, size: 100, status: 'ACTIVE' }), []);
  const receipts = useApiData(loadReceipts);
  const counts = useApiData(loadCounts);
  const products = useApiData(loadProducts);

  const refresh = () => {
    receipts.reload();
    counts.reload();
  };

  const openDetails = async (record) => {
    setBusy(true);
    setDetailOpen(true);
    setSelectedReceipt(null);
    try {
      setSelectedReceipt(await customerApi.inbound.getById(record.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
      setDetailOpen(false);
    } finally {
      setBusy(false);
    }
  };

  const submitCreate = async (values) => {
    if (!products.data) {
      message.error(products.error || 'Chưa tải được danh mục sản phẩm để đăng ký nhập kho.');
      return;
    }
    setBusy(true);
    try {
      const payload = {
        expectedAt: toApiDateTime(values.expectedAt),
        timeSlot: timeSlotForExpectedAt(values.expectedAt),
        note: values.note || undefined,
        items: values.items.map((item) => ({
          productId: item.productId,
          expectedQuantity: item.expectedQuantity,
        })),
      };
      if (draftId) { await inboundDraftApi.update(draftId, payload); await inboundDraftApi.submit(draftId); }
      else await customerApi.inbound.create(payload);
      message.success('Đã gửi đăng ký lịch nhập kho.');
      setCreateOpen(false);
      setDraftId(null);
      form.resetFields();
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const openCreateModal = async () => {
    form.resetFields(); setDraftId(null); setCreateOpen(true);
    try { setDraftRows(await inboundDraftApi.getAll()); } catch (error) { message.error(getApiErrorMessage(error)); }
  };

  const saveInboundDraft = async () => {
    const values = form.getFieldsValue(true);
    const payload = {
      expectedAt: values.expectedAt ? toApiDateTime(values.expectedAt) : null,
      timeSlot: timeSlotForExpectedAt(values.expectedAt),
      note: values.note || null,
      items: (values.items ?? []).filter((item) => item?.productId).map((item) => ({ productId: Number(item.productId), expectedQuantity: Number(item.expectedQuantity || 0) })),
    };
    setBusy(true);
    try {
      const row = draftId ? await inboundDraftApi.update(draftId, payload) : await inboundDraftApi.create(payload);
      setDraftId(row.id); setDraftRows((current) => [row, ...current.filter((draft) => draft.id !== row.id)]);
      message.success('Đã lưu bản nháp phiếu nhập trên máy chủ.');
    } catch (error) { message.error(getApiErrorMessage(error)); }
    finally { setBusy(false); }
  };

  const loadInboundDraft = async (id) => {
    if (!id) { setDraftId(null); form.resetFields(); return; }
    try {
      const row = await inboundDraftApi.getDetail(id);
      const payload = typeof row.payload_json === 'string' ? JSON.parse(row.payload_json) : row.payload_json;
      form.setFieldsValue({ ...payload, expectedAt: localDateTimeValue(payload.expectedAt) }); setDraftId(id);
    } catch (error) { message.error(getApiErrorMessage(error)); }
  };

  const openEdit = (receipt) => {
    setSelectedReceipt(receipt);
    editForm.setFieldsValue({
      expectedAt: localDateTimeValue(receipt.expectedAt),
      timeSlot: receipt.timeSlot,
      note: receipt.note,
    });
    setEditOpen(true);
  };

  const submitEdit = async (values) => {
    setBusy(true);
    try {
      await customerApi.inbound.update(selectedReceipt.id, {
        expectedAt: toApiDateTime(values.expectedAt),
        timeSlot: timeSlotForExpectedAt(values.expectedAt),
        note: values.note || undefined,
      });
      message.success('Đã cập nhật lịch nhập kho.');
      setEditOpen(false);
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const cancelReceipt = async (record) => {
    try {
      await customerApi.inbound.cancel(record.id);
      message.success('Đã hủy lịch nhập kho.');
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    }
  };

  const addReceiptItem = async (values) => {
    setBusy(true);
    try {
      if (selectedItem) {
        await customerApi.inbound.updateItem(selectedReceipt.id, selectedItem.itemId, { expectedQuantity: values.expectedQuantity });
        message.success('Đã cập nhật số lượng khai báo.');
      } else {
        await customerApi.inbound.addItem(selectedReceipt.id, values);
        message.success('Đã thêm sản phẩm vào phiếu nhập.');
      }
      setItemOpen(false);
      setSelectedItem(null);
      itemForm.resetFields();
      await openDetails({ id: selectedReceipt.id });
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const deleteReceiptItem = async (itemId) => {
    try {
      await customerApi.inbound.removeItem(selectedReceipt.id, itemId);
      message.success('Đã xóa sản phẩm khỏi phiếu nhập.');
      await openDetails({ id: selectedReceipt.id });
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    }
  };

  const showDiscrepancy = async () => {
    setBusy(true);
    try {
      const report = await customerApi.inbound.getDiscrepancyReport(selectedReceipt.id);
      setDiscrepancyReport(report);
      setDiscrepancyOpen(true);
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const itemColumns = [
    { title: 'Sản phẩm', dataIndex: 'productName', key: 'productName' },
    { title: 'SKU', dataIndex: 'sku', key: 'sku', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Đơn vị', dataIndex: 'unit', key: 'unit' },
    { title: 'Số lượng khai báo', dataIndex: 'expectedQuantity', key: 'expectedQuantity', render: (value) => formatNumber(value) },
    { title: 'Thực đếm', key: 'countedQuantity', render: (_, item) => item.actualQuantity == null ? '—' : formatNumber(countedQuantity(item.actualQuantity, item.damagedQuantity)) },
    { title: 'Hỏng', dataIndex: 'damagedQuantity', key: 'damagedQuantity', render: (value, item) => item.actualQuantity == null ? '—' : formatNumber(value ?? 0) },
    { title: selectedReceipt?.status === 'CONFIRMED' ? 'Nhập tồn khả dụng' : 'Hàng tốt dự kiến nhập', dataIndex: 'actualQuantity', key: 'actualQuantity', render: (value) => value == null ? '—' : formatNumber(value) },
    ...(selectedReceipt?.status === 'SCHEDULED' ? [{
      title: 'Thao tác',
      key: 'action',
      render: (_, item) => (
        <Space>
          <Button type="text" icon={<EditOutlined />} aria-label="Sửa số lượng" onClick={() => { setSelectedItem(item); itemForm.setFieldsValue({ productId: item.productId, expectedQuantity: item.expectedQuantity }); setItemOpen(true); }} />
          <Popconfirm title="Xóa sản phẩm khỏi phiếu?" onConfirm={() => deleteReceiptItem(item.itemId)}><Button danger type="text" icon={<DeleteOutlined />} /></Popconfirm>
        </Space>
      ),
    }] : []),
  ];

  const columns = [
    { title: 'Mã phiếu ASN', dataIndex: 'receiptCode', key: 'receiptCode', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Ngày thực nhận', dataIndex: 'receivedAt', key: 'receivedAt', render: (value) => formatDate(value, true) },
    { title: 'Giờ dự kiến', dataIndex: 'expectedAt', key: 'expectedAt', render: (value) => <Space><CalendarOutlined />{formatDate(value, true)}</Space> },
    { title: 'Biển số xe', dataIndex: 'vehiclePlate', key: 'vehiclePlate', render: (value) => value || '—' },
    { title: 'Khai báo / Thực đếm', key: 'quantities', render: (_, record) => {
      const counted = record.actualTotal != null && !['SCHEDULED', 'DRAFT'].includes(record.status) && record.variance !== null;
      const total = counted ? countedQuantity(record.actualTotal, record.damagedTotal) : null;
      const diff = counted ? countedVariance(record.declaredTotal, record.actualTotal, record.damagedTotal) : null;
      return <div>
        <div>{formatNumber(record.declaredTotal)} / <b>{total == null ? '—' : formatNumber(total)}</b> đơn vị</div>
        {counted && <>
          <div>Hỏng: {formatNumber(record.damagedTotal ?? 0)} đơn vị</div>
          {diff !== 0 && <div style={{ color: diff > 0 ? '#ad6800' : '#ba1a1a' }}>{diff > 0 ? 'Dư' : 'Thiếu'}: {formatNumber(Math.abs(diff))} đơn vị</div>}
          <div>{record.status === 'CONFIRMED' ? 'Nhập kho khả dụng' : 'Hàng tốt dự kiến nhập'}: {formatNumber(record.actualTotal)} đơn vị</div>
        </>}
      </div>;
    } },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <CustomerStatusTag status={value} /> },
    {
      title: 'Thao tác',
      key: 'actions',
      render: (_, record) => (
        <Space size={2}>
          <Button type="link" icon={<EyeOutlined />} onClick={() => openDetails(record)}>Chi tiết</Button>
          {record.status === 'SCHEDULED' && <>
            <Button type="link" icon={<EditOutlined />} onClick={() => openEdit(record)}>Sửa</Button>
            <Popconfirm title="Hủy lịch nhập kho này?" description="Chỉ có thể hủy khi phiếu còn ở trạng thái chờ tiếp nhận." onConfirm={() => cancelReceipt(record)}>
              <Button type="link" danger>Hủy</Button>
            </Popconfirm>
          </>}
        </Space>
      ),
    },
  ];

  const statusTabs = [
    { key: '', label: `Tất cả (${counts.data?.all ?? '—'})` },
    { key: 'SCHEDULED', label: `Chờ xe đến (${counts.data?.scheduled ?? '—'})` },
    { key: 'RECEIVING', label: `Đang tiếp nhận (${counts.data?.receiving ?? '—'})` },
    { key: 'CONFIRMED', label: `Đã nhập (${counts.data?.confirmed ?? '—'})` },
    { key: 'CANCELLED', label: `Đã hủy (${counts.data?.cancelled ?? '—'})` },
  ];

  return (
    <>
      <CustomerPageHeader
        title="Đăng ký & Lịch nhập kho"
        
        breadcrumb={['Trang chủ', 'Quản lý nhập kho', 'Đăng ký lịch nhập']}
        action={<><PlusOutlined /> Tạo phiếu nhập</>}
        onAction={openCreateModal}
      />
      <Card className="customer-data-card" variant="borderless">
        <div className="list-toolbar">
          <Input.Search
            allowClear
            value={searchText}
            onChange={(event) => setSearchText(event.target.value)}
            onSearch={(value) => { setKeyword(value.trim()); setPage(0); }}
            placeholder="Tìm mã ASN, biển số xe..."
            style={{ maxWidth: 340 }}
          />
          <Select
            value={status || undefined}
            allowClear
            placeholder="Tất cả trạng thái"
            options={statusTabs.slice(1).map((tab) => ({ value: tab.key, label: tab.label.split(' (')[0] }))}
            onChange={(value) => { setStatus(value || ''); setPage(0); }}
            style={{ width: 180 }}
          />
        </div>
        <Tabs
          activeKey={status}
          items={statusTabs.map((tab) => ({ key: tab.key, label: tab.label }))}
          onChange={(key) => { setStatus(key); setPage(0); }}
        />
        <ApiPanel loading={receipts.loading} error={receipts.error} onRetry={receipts.reload}>
          {receipts.data && (
            <Table
              rowKey={(record) => record.id ?? record.receiptCode}
              columns={columns}
              dataSource={receipts.data.items}
              size="middle"
              scroll={{ x: 900 }}
              pagination={{
                current: page + 1,
                pageSize,
                total: receipts.data.meta?.totalElements ?? receipts.data.items.length,
                showSizeChanger: false,
                showTotal: (total) => `Hiển thị ${receipts.data.items.length} / ${total} phiếu`,
                onChange: (current) => setPage(current - 1),
              }}
            />
          )}
        </ApiPanel>
      </Card>

      <Modal title="Tạo phiếu đăng ký nhập kho" open={createOpen} onCancel={() => setCreateOpen(false)} footer={<Space>
        {draftRows.length > 0 && <Select allowClear placeholder="Mở bản nháp" style={{ width: 180 }} value={draftId} onChange={loadInboundDraft} options={draftRows.map((draft) => ({ value: draft.id, label: `Nháp #${draft.id}` }))} />}
        <Button onClick={() => setCreateOpen(false)}>Đóng</Button><Button loading={busy} onClick={saveInboundDraft}>Lưu nháp</Button><Button type="primary" loading={busy} onClick={() => form.submit()}>{draftId ? 'Gửi phiếu' : 'Gửi đăng ký'}</Button>
      </Space>} width={820}>
        <Form form={form} layout="vertical" onFinish={submitCreate} initialValues={{ items: [{}] }}>
          <Row gutter={12}>
            <Col span={24}><Form.Item name="expectedAt" label="Ngày giờ dự kiến" rules={[{ required: true, message: 'Chọn ngày giờ dự kiến xe đến.' }]}><Input type="datetime-local" /></Form.Item></Col>
          </Row>
          <Form.Item name="note" label="Ghi chú"><Input.TextArea maxLength={5000} rows={2} /></Form.Item>
          <Typography.Title level={5}>Sản phẩm dự kiến nhập</Typography.Title>
          <Form.List name="items">
            {(fields, { add, remove }) => (
              <>
                {fields.map(({ key, name, ...restField }) => (
                  <Row gutter={8} key={key} align="middle">
                    <Col flex="auto"><Form.Item {...restField} name={[name, 'productId']} rules={[{ required: true, message: 'Chọn sản phẩm.' }]}><Select showSearch optionFilterProp="label" placeholder="Chọn sản phẩm" loading={products.loading} options={(products.data?.items || []).map((product) => ({ value: product.id, label: `${product.sku} · ${product.name}` }))} /></Form.Item></Col>
                    <Col flex="180px"><Form.Item {...restField} name={[name, 'expectedQuantity']} rules={[{ required: true, message: 'Nhập số lượng.' }]}><InputNumber min={0.001} precision={3} formatter={formatQuantityInput} className="full-width" placeholder="Số lượng khai báo" /></Form.Item></Col>
                    <Col><Button danger type="text" icon={<DeleteOutlined />} disabled={fields.length === 1} onClick={() => remove(name)} /></Col>
                  </Row>
                ))}
                <Button type="dashed" icon={<PlusOutlined />} onClick={() => add()} block>Thêm sản phẩm</Button>
              </>
            )}
          </Form.List>
        </Form>
      </Modal>

      <Modal title="Cập nhật lịch nhập kho" open={editOpen} onCancel={() => setEditOpen(false)} onOk={() => editForm.submit()} confirmLoading={busy} okText="Lưu thay đổi">
        <Form form={editForm} layout="vertical" onFinish={submitEdit}>
          <Form.Item name="expectedAt" label="Ngày giờ dự kiến" rules={[{ required: true }]}><Input type="datetime-local" /></Form.Item>
          <Form.Item name="note" label="Ghi chú"><Input.TextArea maxLength={5000} rows={3} /></Form.Item>
        </Form>
      </Modal>

      <Modal title="Thông tin phiếu nhập kho" open={detailOpen} onCancel={() => setDetailOpen(false)} footer={null} width={860}>
        {busy && !selectedReceipt ? <div className="modal-loading">Đang tải chi tiết phiếu...</div> : selectedReceipt && (
          <>
            <Descriptions bordered size="small" column={{ xs: 1, sm: 2, md: 3 }}>
              <Descriptions.Item label="Mã phiếu"><span className="customer-code-link">{selectedReceipt.receiptCode}</span></Descriptions.Item>
              <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={selectedReceipt.status} /></Descriptions.Item>
              <Descriptions.Item label="Ca giao xe">{enumLabel(selectedReceipt.timeSlot)}</Descriptions.Item>
              <Descriptions.Item label="Ngày dự kiến">{formatDate(selectedReceipt.expectedAt, true)}</Descriptions.Item>
              <Descriptions.Item label="Biển số xe">{selectedReceipt.vehiclePlate || '—'}</Descriptions.Item>
              <Descriptions.Item label="Cửa dock">{selectedReceipt.dockCode || '—'}</Descriptions.Item>
              <Descriptions.Item label="Ghi chú" span={3}>{selectedReceipt.note || '—'}</Descriptions.Item>
            </Descriptions>
            <div className="detail-toolbar">
              <Typography.Title level={5}>Sản phẩm trong phiếu</Typography.Title>
              {selectedReceipt.status === 'SCHEDULED' && <Button icon={<PlusOutlined />} onClick={() => { itemForm.resetFields(); setItemOpen(true); }}>Thêm sản phẩm</Button>}
              {selectedReceipt.status === 'CONFIRMED' && <Button icon={<FileSearchOutlined />} onClick={showDiscrepancy}>Biên bản chênh lệch</Button>}
            </div>
            <Table rowKey={(item) => item.itemId ?? item.productId} columns={itemColumns} dataSource={selectedReceipt.items || []} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
          </>
        )}
      </Modal>
      <Modal title="Biên bản chênh lệch nhập kho" open={discrepancyOpen} zIndex={1100} onCancel={() => setDiscrepancyOpen(false)} footer={<Button onClick={() => setDiscrepancyOpen(false)}>Đóng</Button>} width={900}>
        {discrepancyReport && <>
          <Descriptions size="small" column={2} style={{ marginBottom: 16 }}>
            <Descriptions.Item label="Mã phiếu"><span className="customer-code-link">{discrepancyReport.receiptCode || selectedReceipt?.receiptCode}</span></Descriptions.Item>
            <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={selectedReceipt?.status} /></Descriptions.Item>
            <Descriptions.Item label="Tổng thiếu">{formatNumber(discrepancyReport.totalShortage)}</Descriptions.Item>
            <Descriptions.Item label="Tổng hư hỏng">{formatNumber(discrepancyReport.totalDamaged)}</Descriptions.Item>
            <Descriptions.Item label="Tổng dư">{formatNumber((discrepancyReport.items ?? []).reduce((sum, item) => sum + Math.max(0, countedVariance(item.expectedQuantity, item.actualQuantity, item.damagedQuantity) ?? 0), 0))}</Descriptions.Item>
          </Descriptions>
          <Typography.Paragraph type="secondary">Thực đếm gồm hàng tốt và hàng hỏng. Chênh lệch = thực đếm − khai báo; hàng hỏng không cộng vào tồn kho khả dụng.</Typography.Paragraph>
          <Table size="small" rowKey={(item) => item.itemId ?? item.productId} dataSource={discrepancyReport.items || []} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 760 }} columns={[
            { title: 'Sản phẩm', dataIndex: 'productName', key: 'productName' },
            { title: 'SKU', dataIndex: 'sku', key: 'sku', render: (value) => <span className="customer-code-link">{value || '—'}</span> },
            { title: 'Đơn vị', dataIndex: 'unit', key: 'unit' },
            { title: 'Khai báo', dataIndex: 'expectedQuantity', key: 'expectedQuantity', render: (value) => formatNumber(value) },
            { title: 'Thực đếm', dataIndex: 'actualQuantity', key: 'actualQuantity', render: (value, item) => value == null ? '—' : formatNumber(countedQuantity(value, item.damagedQuantity)) },
            { title: 'Hư hỏng', dataIndex: 'damagedQuantity', key: 'damagedQuantity', render: (value) => formatNumber(value) },
            { title: 'Nhập tồn khả dụng', dataIndex: 'actualQuantity', key: 'goodQuantity', render: (value) => value == null ? '—' : formatNumber(value) },
            { title: 'Chênh lệch', key: 'variance', render: (_, item) => item.actualQuantity == null ? '—' : formatNumber(countedVariance(item.expectedQuantity, item.actualQuantity, item.damagedQuantity)) },
            { title: 'Vị trí', dataIndex: 'locationCode', key: 'locationCode', render: (value) => value || '—' },
            { title: 'Ghi chú', dataIndex: 'note', key: 'note', render: (value) => value || '—' },
            { title: 'Ảnh', key: 'evidence', render: (_, item) => <Button type="link" icon={<FileImageOutlined />} onClick={() => openEvidence(item)}>Xem ảnh</Button> },
          ]} />
        </>}
      </Modal>
      <Modal title={selectedItem ? 'Cập nhật số lượng sản phẩm' : 'Thêm sản phẩm vào phiếu'} open={itemOpen} onCancel={() => { setItemOpen(false); setSelectedItem(null); }} onOk={() => itemForm.submit()} confirmLoading={busy} okText={selectedItem ? 'Cập nhật' : 'Thêm'}>
        <Form form={itemForm} layout="vertical" onFinish={addReceiptItem}>
          {!selectedItem && <Form.Item name="productId" label="Sản phẩm" rules={[{ required: true }]}><Select showSearch optionFilterProp="label" loading={products.loading} options={(products.data?.items || []).map((product) => ({ value: product.id, label: `${product.sku} · ${product.name}` }))} /></Form.Item>}
          <Form.Item name="expectedQuantity" label="Số lượng khai báo" rules={[{ required: true }]}><InputNumber min={0.001} precision={3} formatter={formatQuantityInput} className="full-width" /></Form.Item>
        </Form>
      </Modal>
      <Modal title="Ảnh biên bản chênh lệch" open={evidenceOpen} zIndex={2000} onCancel={closeEvidence} footer={<Button onClick={closeEvidence}>Đóng</Button>} width={720}>
        {evidenceLoading ? <div className="modal-loading">Đang tải ảnh...</div> : evidenceImages.length ? (
          <Space wrap size="middle">
            {evidenceImages.map((image) => <button key={image.id} type="button" title="Phóng to ảnh" onClick={() => setPreviewImage(image.url)} style={{ border: 0, padding: 0, background: 'transparent', cursor: 'zoom-in' }}><img src={image.url} alt={image.caption || image.originalFileName || 'Ảnh tình trạng hàng hóa'} style={{ display: 'block', width: 200, height: 160, objectFit: 'cover', borderRadius: 8 }} /></button>)}
          </Space>
        ) : <Typography.Text type="secondary">Chưa có ảnh đính kèm cho sản phẩm này.</Typography.Text>}
      </Modal>
      <Modal title="Ảnh hiện trường" open={!!previewImage} zIndex={3000} footer={null} onCancel={() => setPreviewImage(null)} width="min(90vw, 1000px)">
        {previewImage && <img src={previewImage} alt="Ảnh hiện trường" style={{ display: 'block', maxWidth: '100%', maxHeight: '75vh', margin: '0 auto', objectFit: 'contain' }} />}
      </Modal>
    </>
  );
}
