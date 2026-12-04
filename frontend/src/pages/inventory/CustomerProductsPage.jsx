import { useCallback, useState } from 'react';
import {
  EditOutlined,
  EyeOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons';
import {
  Button,
  Card,
  Descriptions,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  notification,
  Select,
  Space,
  Switch,
  Table,
  Tooltip,
  Typography,
} from 'antd';
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi';
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import CustomerStatusTag from '../../components/common/CustomerStatusTag';
import useApiData from '../../utils/useApiData';
import { formatNumber } from '../../utils/customerFormatters';
import { enumLabel } from '../../utils/enumLabels';
import metaApi from '../../api/metaApi';

const pageSize = 10;
const categories = [
  { value: 'ELECTRONIC', label: 'Điện tử' },
  { value: 'COSMETIC', label: 'Mỹ phẩm' },
  { value: 'PHARMA', label: 'Dược phẩm' },
  { value: 'FASHION', label: 'Thời trang' },
  { value: 'PACKAGING', label: 'Bao bì' },
  { value: 'OTHER', label: 'Khác' },
];

export default function ProductsPage() {
  const [page, setPage] = useState(0);
  const [keyword, setKeyword] = useState('');
  const [searchText, setSearchText] = useState('');
  const [category, setCategory] = useState('');
  const [status, setStatus] = useState('');
  const [formOpen, setFormOpen] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [selectedProduct, setSelectedProduct] = useState(null);
  const [busy, setBusy] = useState(false);
  const [statusBusyProductId, setStatusBusyProductId] = useState(null);
  const [form] = Form.useForm();

  const loadProducts = useCallback(
    () => customerApi.products.getList({
      page,
      size: pageSize,
      keyword: keyword || undefined,
      category: category || undefined,
      status: status || undefined,
    }),
    [category, keyword, page, status],
  );
  const products = useApiData(loadProducts);
  const loadOptions = useCallback(() => formOpen ? metaApi.getOptions() : Promise.resolve({ units: [] }), [formOpen]);
  const productOptions = useApiData(loadOptions);

  const openCreate = () => {
    setSelectedProduct(null);
    form.resetFields();
    setFormOpen(true);
  };

  const openEdit = (record) => {
    setSelectedProduct(record);
    form.setFieldsValue({
      sku: record.sku,
      name: record.name,
      category: record.category,
      description: record.description,
      unit: record.unit?.trim().toLowerCase(),
      lengthCm: record.lengthCm,
      widthCm: record.widthCm,
      heightCm: record.heightCm,
    });
    setFormOpen(true);
  };

  const submitProduct = async (values) => {
    setBusy(true);
    try {
      const payload = {
        ...(selectedProduct ? {
          sku: selectedProduct.sku, fragile: selectedProduct.fragile,
          trackExpiry: selectedProduct.trackExpiry, expiryWarningDays: selectedProduct.expiryWarningDays,
          preferredZoneId: selectedProduct.preferredZoneId,
        } : {}),
        name: values.name,
        category: values.category || undefined,
        description: values.description || undefined,
        unit: values.unit,
        lengthCm: values.lengthCm ?? undefined,
        widthCm: values.widthCm ?? undefined,
        heightCm: values.heightCm ?? undefined,
      };
      if (selectedProduct) {
        await customerApi.products.update(selectedProduct.id, payload);
        message.success('Đã cập nhật thông tin sản phẩm.');
      } else {
        await customerApi.products.create(payload);
        message.success('Đã tạo sản phẩm.');
      }
      setFormOpen(false);
      products.reload();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const openDetails = async (record) => {
    setBusy(true);
    setDetailOpen(true);
    setSelectedProduct(null);
    try {
      setSelectedProduct(await customerApi.products.getById(record.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
      setDetailOpen(false);
    } finally {
      setBusy(false);
    }
  };

  const toggleProductStatus = async (record) => {
    const nextStatus = record.status === 'HIDDEN' ? 'ACTIVE' : 'HIDDEN';
    setStatusBusyProductId(record.id);
    try {
      await customerApi.products.updateStatus(record.id, nextStatus);
      message.success(nextStatus === 'HIDDEN' ? 'Đã ẩn sản phẩm.' : 'Đã hiện sản phẩm.');
      products.reload();
    } catch (error) {
      const apiMessage = getApiErrorMessage(error);
      const errorCode = error?.code || error?.response?.data?.error?.code;
      if (errorCode === 'PRODUCT_IN_ACTIVE_OPERATION' || apiMessage.includes('Không thể ẩn sản phẩm')) {
        notification.error({
          message: 'Không thể ẩn sản phẩm',
          description: 'Sản phẩm còn tồn/đã giữ chỗ hoặc đang nằm trong phiếu nhập, xuất chưa hoàn tất nên không thể ẩn sản phẩm. Vui lòng kiểm tra lại và thử thao tác sau.',
        });
      } else if (errorCode === 'FORBIDDEN' || apiMessage.includes('permission to perform')) {
        notification.error({
          message: 'Không thể cập nhật trạng thái',
          description: 'Nguyên nhân: tài khoản hiện tại không có quyền thay đổi trạng thái sản phẩm.',
        });
      } else if (errorCode === 'INTERNAL_ERROR' || apiMessage === 'An unexpected error occurred') {
        notification.error({
          message: nextStatus === 'HIDDEN' ? 'Máy chủ không thể ẩn sản phẩm' : 'Máy chủ không thể hiện sản phẩm',
          description: nextStatus === 'HIDDEN'
            ? 'API chỉ cho ẩn khi sản phẩm không còn tồn/giữ chỗ và không có phiếu nhập, xuất đang xử lý. Lỗi hiện tại là lỗi nội bộ; phản hồi chưa có nguyên nhân kỹ thuật cụ thể. Kiểm tra log Backend tại thời điểm thao tác để biết lỗi gốc.'
            : 'Lỗi nội bộ; phản hồi chưa có nguyên nhân kỹ thuật cụ thể. Kiểm tra log Backend tại thời điểm thao tác để biết lỗi gốc.',
        });
      } else {
        notification.error({ message: 'Không thể cập nhật trạng thái sản phẩm', description: apiMessage });
      }
    } finally {
      setStatusBusyProductId(null);
    }
  };

  const columns = [
    { title: 'Mã SKU', dataIndex: 'sku', key: 'sku', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Tên sản phẩm', dataIndex: 'name', key: 'name' },
    { title: 'Danh mục', dataIndex: 'category', key: 'category', render: (value) => categories.find((item) => item.value === value)?.label || value || '—' },
    { title: 'Đơn vị', dataIndex: 'unit', key: 'unit' },
    { title: 'Kích thước (cm)', key: 'dimensions', render: (_, record) => [record.lengthCm, record.widthCm, record.heightCm].some((value) => value != null) ? `${record.lengthCm ?? '—'} × ${record.widthCm ?? '—'} × ${record.heightCm ?? '—'}` : '—' },
    { title: 'Thể tích / đơn vị', dataIndex: 'volumeM3', key: 'volumeM3', render: (value) => value == null ? '—' : `${formatNumber(value, 6)} m³` },
    { title: 'Tồn / Khả dụng', key: 'stock', render: (_, record) => <div><strong>{formatNumber(record.onHand)}</strong><Typography.Text type="secondary" className="table-subtext">Khả dụng: {formatNumber(record.available)}</Typography.Text></div> },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <CustomerStatusTag status={value} /> },
    {
      title: 'Thao tác',
      key: 'actions',
      render: (_, record) => (
        <Space>
          <Button type="text" icon={<EyeOutlined />} aria-label="Xem chi tiết" onClick={() => openDetails(record)} />
          <Button type="text" icon={<EditOutlined />} aria-label="Sửa sản phẩm" onClick={() => openEdit(record)} />
          <Tooltip title={record.status === 'HIDDEN' ? 'Bật để hiện sản phẩm' : 'Tắt để ẩn sản phẩm'}>
            <Switch
              checked={record.status !== 'HIDDEN'}
              aria-label={record.status === 'HIDDEN' ? 'Hiện sản phẩm' : 'Ẩn sản phẩm'}
              loading={statusBusyProductId === record.id}
              disabled={statusBusyProductId != null && statusBusyProductId !== record.id}
              onChange={() => toggleProductStatus(record)}
            />
          </Tooltip>
        </Space>
      ),
    },
  ];

  return (
    <>
      <CustomerPageHeader
        title="Danh mục & Thông tin sản phẩm"
        
        breadcrumb={['Trang chủ', 'Sản phẩm', 'Danh mục của tôi']}
        action={<><PlusOutlined /> Thêm sản phẩm mới</>}
        onAction={openCreate}
      />
      <Card className="customer-data-card" variant="borderless">
        <div className="list-toolbar product-toolbar">
          <Input.Search allowClear value={searchText} onChange={(event) => setSearchText(event.target.value)} onSearch={(value) => { setKeyword(value.trim()); setPage(0); }} placeholder="Tìm SKU hoặc tên sản phẩm..." />
          <Select allowClear placeholder="Tất cả danh mục" value={category || undefined} options={categories} onChange={(value) => { setCategory(value || ''); setPage(0); }} />
          <Select allowClear placeholder="Tất cả trạng thái" value={status || undefined} options={[{ value: 'ACTIVE', label: 'Đang lưu kho' }, { value: 'HIDDEN', label: 'Đã ẩn' }]} onChange={(value) => { setStatus(value || ''); setPage(0); }} />
          <Button icon={<ReloadOutlined />} onClick={() => { setSearchText(''); setKeyword(''); setCategory(''); setStatus(''); setPage(0); }}>Đặt lại</Button>
        </div>
        <ApiPanel loading={products.loading} error={products.error} onRetry={products.reload}>
          {products.data && (
            <Table
              rowKey="id"
              columns={columns}
              dataSource={products.data.items}
              size="middle"
              scroll={{ x: 1100 }}
              pagination={{
                current: page + 1,
                pageSize,
                total: products.data.meta?.totalElements ?? products.data.items.length,
                showSizeChanger: false,
                showTotal: (total) => `Hiển thị ${products.data.items.length} / ${total} sản phẩm`,
                onChange: (current) => setPage(current - 1),
              }}
            />
          )}
        </ApiPanel>
      </Card>

      <Modal title={selectedProduct ? 'Cập nhật sản phẩm' : 'Thêm sản phẩm'} open={formOpen} onCancel={() => setFormOpen(false)} onOk={() => form.submit()} confirmLoading={busy} okText={selectedProduct ? 'Lưu thay đổi' : 'Tạo sản phẩm'} width={760}>
        <Form form={form} layout="vertical" onFinish={submitProduct}>
          <Form.Item name="name" label="Tên sản phẩm" rules={[{ required: true }]}><Input maxLength={200} /></Form.Item>
          {selectedProduct?.dimensionsLocked && <Typography.Paragraph type="secondary">Kích thước đang khóa vì sản phẩm còn tồn, giữ chỗ hoặc có phiếu nhập/xuất đang xử lý.</Typography.Paragraph>}
          <div className="form-grid">
            <Form.Item name="sku" label="Mã SKU"><Input disabled placeholder="Tự động sinh khi lưu sản phẩm" /></Form.Item>
            <Form.Item name="category" label="Danh mục"><Select allowClear options={categories} /></Form.Item>
            <Form.Item name="unit" label="Đơn vị tính" rules={[{ required: true, message: 'Vui lòng chọn đơn vị tính.' }]} extra={productOptions.error || undefined}>
              <Select loading={productOptions.loading} options={(productOptions.data?.units ?? []).map((unit) => ({ value: unit, label: unit }))} placeholder="Chọn đơn vị hàng hóa" />
            </Form.Item>
            <Form.Item name="lengthCm" label="Chiều dài (cm)" rules={[{ required: true, message: 'Nhập chiều dài.' }, { type: 'number', min: 0.01, message: 'Kích thước phải từ 0,01 cm.' }]}><InputNumber disabled={selectedProduct?.dimensionsLocked} min={0.01} precision={2} className="full-width" /></Form.Item>
            <Form.Item name="widthCm" label="Chiều rộng (cm)" rules={[{ required: true, message: 'Nhập chiều rộng.' }, { type: 'number', min: 0.01, message: 'Kích thước phải từ 0,01 cm.' }]}><InputNumber disabled={selectedProduct?.dimensionsLocked} min={0.01} precision={2} className="full-width" /></Form.Item>
            <Form.Item name="heightCm" label="Chiều cao (cm)" rules={[{ required: true, message: 'Nhập chiều cao.' }, { type: 'number', min: 0.01, message: 'Kích thước phải từ 0,01 cm.' }]}><InputNumber disabled={selectedProduct?.dimensionsLocked} min={0.01} precision={2} className="full-width" /></Form.Item>
          </div>
          <Form.Item name="description" label="Mô tả"><Input.TextArea rows={3} /></Form.Item>
        </Form>
      </Modal>

      <Modal title="Chi tiết sản phẩm" open={detailOpen} onCancel={() => setDetailOpen(false)} footer={null}>
        {busy && !selectedProduct ? <div className="modal-loading">Đang tải thông tin sản phẩm...</div> : selectedProduct && (
          <Descriptions bordered size="small" column={1}>
            <Descriptions.Item label="Tên sản phẩm">{selectedProduct.name}</Descriptions.Item>
            <Descriptions.Item label="SKU"><span className="customer-code-link">{selectedProduct.sku}</span></Descriptions.Item>
            <Descriptions.Item label="Danh mục">{enumLabel(selectedProduct.category)}</Descriptions.Item>
            <Descriptions.Item label="Đơn vị">{selectedProduct.unit}</Descriptions.Item>
            <Descriptions.Item label="Thể tích / đơn vị">{selectedProduct.volumeM3 == null ? '—' : `${selectedProduct.volumeM3} m³`}</Descriptions.Item>
            <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={selectedProduct.status} /></Descriptions.Item>
            <Descriptions.Item label="Mô tả">{selectedProduct.description || '—'}</Descriptions.Item>
          </Descriptions>
        )}
      </Modal>
    </>
  );
}
