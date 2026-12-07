import { useCallback, useEffect, useState } from 'react';
import {
  DeleteOutlined,
  EyeOutlined,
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
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import CustomerStatusTag from '../../components/common/CustomerStatusTag';
import useApiData from '../../utils/useApiData';
import { formatCurrency, formatDate, formatNumber } from '../../utils/customerFormatters';
import { outboundPaymentLabel, shippingFeeNotice } from '../../utils/outboundPayment';
import { enumLabel } from '../../utils/enumLabels';

const pageSize = 10;
const codStatusLabels = {
  NONE: 'Không áp dụng',
  PENDING_RECONCILE: 'Chờ đối soát',
  COLLECTED: 'Đã thu hộ',
  CONFIRMED: 'Đã xác nhận đối soát',
  RETURNED: 'Đã hoàn hàng',
};

function formatRequestedQuantity(value, info) {
  if (info?.userTyping) return info.input;
  if (value == null || value === '') return '';
  const formatted = String(value);
  if (!formatted.includes('.')) return formatted;
  return formatted.replace(/0+$/, '').replace(/\.$/, '');
}

export default function OutboundPage() {
  const [page, setPage] = useState(0);
  const [codPage, setCodPage] = useState(0);
  const [status, setStatus] = useState('');
  const [keyword, setKeyword] = useState('');
  const [searchText, setSearchText] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [detailOpen, setDetailOpen] = useState(false);
  const [selectedOrder, setSelectedOrder] = useState(null);
  const [busy, setBusy] = useState(false);
  const [prefillLoading, setPrefillLoading] = useState(false);
  const [businessProfile, setBusinessProfile] = useState(null);
  const [form] = Form.useForm();

  useEffect(() => {
    if (!createOpen) return;
    let active = true;
    setBusinessProfile(null);
    setPrefillLoading(true);
    customerApi.profile.get().then((profile) => {
      if (!active || !profile) return;
      setBusinessProfile(profile);
      const defaults = {
        recipientName: profile.legalRepresentative?.trim() || profile.businessName || '',
        recipientPhone: profile.phone || '',
        deliveryAddress: profile.address || '',
      };
      const untouched = Object.fromEntries(Object.entries(defaults).filter(([field]) =>
        !form.isFieldTouched(field) && !form.getFieldValue(field)));
      form.setFieldsValue(untouched);
    }).catch(() => {
      if (active) message.warning('Không lấy được thông tin hồ sơ. Bạn có thể nhập thông tin người nhận trực tiếp.');
    }).finally(() => { if (active) setPrefillLoading(false); });
    return () => { active = false; };
  }, [createOpen, form]);

  const loadOrders = useCallback(
    () => customerApi.outbound.getList({ page, size: pageSize, status: status || undefined, keyword: keyword || undefined }),
    [keyword, page, status],
  );
  const loadCounts = useCallback(() => customerApi.outbound.getStatusCounts(), []);
  const loadInventory = useCallback(() => customerApi.inventory.getList({ page: 0, size: 100 }), []);
  const loadCodOrders = useCallback(
    () => customerApi.outbound.getMyCodOrders({ page: codPage, size: pageSize }),
    [codPage],
  );
  const orders = useApiData(loadOrders);
  const counts = useApiData(loadCounts);
  const inventory = useApiData(loadInventory);
  const codOrders = useApiData(loadCodOrders);

  const refresh = () => {
    orders.reload();
    counts.reload();
  };

  const openDetails = async (record) => {
    setBusy(true);
    setDetailOpen(true);
    setSelectedOrder(null);
    try {
      setSelectedOrder(await customerApi.outbound.getById(record.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
      setDetailOpen(false);
    } finally {
      setBusy(false);
    }
  };

  const submitCreate = async (values) => {
    if (busy) return;
    if (prefillLoading) {
      message.info('Đang tải hồ sơ doanh nghiệp, vui lòng thử lại sau giây lát.');
      return;
    }
    const selfPickup = values.carrier === 'SELF_PICKUP';
    const productIds = values.items.map((item) => item.productId);
    if (new Set(productIds).size !== productIds.length) {
      message.error('Mỗi sản phẩm chỉ được thêm một lần trong cùng yêu cầu xuất.');
      return;
    }
    if (values.paymentMethod === 'COD' && Number(values.codAmount) <= 0) {
      message.error('Số tiền thu hộ COD phải lớn hơn 0.');
      return;
    }
    if (!inventory.data) {
      message.error(inventory.error || 'Chưa tải được tồn kho để tạo yêu cầu xuất.');
      return;
    }
    const stockItems = inventory.data.items;
    const insufficientItem = values.items.find((requested) => {
      const stock = stockItems.find((item) => item.productId === requested.productId);
      const available = Number(stock?.available);
      return !stock || !Number.isFinite(available) || Number(requested.quantityRequested) > available;
    });
    if (insufficientItem) {
      message.error('Số lượng yêu cầu vượt quá tồn khả dụng của sản phẩm đã chọn.');
      return;
    }

    setBusy(true);
    try {
      const normalizeText = (value) => String(value || '').normalize('NFC').trim().replace(/\s+/g, ' ').toLocaleLowerCase('vi');
      const normalizePhone = (value) => String(value || '').replace(/\D/g, '').replace(/^84(?=\d{9}$)/, '0');
      const profileMatches = businessProfile
        && [businessProfile.legalRepresentative, businessProfile.businessName]
          .some((name) => normalizeText(name) && normalizeText(name) === normalizeText(values.recipientName))
        && normalizePhone(businessProfile.phone)
        && normalizePhone(businessProfile.phone) === normalizePhone(values.recipientPhone)
        && normalizeText(businessProfile.address)
        && normalizeText(businessProfile.address) === normalizeText(values.deliveryAddress);
      if (!selfPickup && values.paymentMethod === 'COD' && profileMatches) {
        const confirmed = await new Promise((resolve) => {
          Modal.confirm({
            title: 'Xác nhận thu hộ COD',
            content: 'Người nhận đang trùng thông tin doanh nghiệp. Bạn có chắc cần thu hộ tiền hàng cho đơn này?',
            okText: 'Vẫn thu hộ COD',
            cancelText: 'Quay lại chỉnh sửa',
            onOk: () => resolve(true),
            onCancel: () => resolve(false),
          });
        });
        if (!confirmed) return;
      }
      await customerApi.outbound.create({
        recipientName: values.recipientName,
        recipientPhone: values.recipientPhone,
        deliveryAddress: selfPickup ? undefined : values.deliveryAddress,
        carrier: values.carrier || undefined,
        paymentMethod: selfPickup ? undefined : values.paymentMethod,
        codAmount: !selfPickup && values.paymentMethod === 'COD' ? values.codAmount || 0 : 0,
        note: values.note || undefined,
        items: values.items.map((item) => ({
          productId: item.productId,
          quantityRequested: item.quantityRequested,
        })),
      });
      message.success('Đã gửi yêu cầu xuất kho.');
      setCreateOpen(false);
      form.resetFields();
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const cancelOrder = async (record) => {
    try {
      await customerApi.outbound.cancel(record.id);
      message.success('Đã hủy yêu cầu xuất kho.');
      refresh();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    }
  };

  const columns = [
    { title: 'Mã đơn', dataIndex: 'orderCode', key: 'orderCode', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Ngày tạo', dataIndex: 'createdAt', key: 'createdAt', render: (value) => formatDate(value, true) },
    {
      title: 'Người nhận & Địa chỉ',
      key: 'recipient',
      render: (_, record) => <div><strong>{record.recipientName}</strong><Typography.Text type="secondary" className="table-subtext">{record.recipientPhone} · {record.carrier === 'SELF_PICKUP' ? 'Nhận tại kho SGU' : record.deliveryAddress || '—'}</Typography.Text></div>,
    },
    { title: 'Vận chuyển', dataIndex: 'carrier', key: 'carrier', render: (value, record) => <div>{enumLabel(value, 'Chưa chọn')}{record.trackingCode && <span className="customer-tracking-code table-subtext">{record.trackingCode}</span>}</div> },
    { title: 'Số mặt hàng', dataIndex: 'itemCount', key: 'itemCount', render: (value) => formatNumber(value) },
    { title: 'Thu tiền hàng', key: 'collection', render: (_, record) => outboundPaymentLabel(record) },
    { title: 'COD', dataIndex: 'codAmount', key: 'codAmount', render: (value, record) => record.paymentMethod === 'COD' ? formatCurrency(value) : '—' },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value, record) => <CustomerStatusTag status={value} label={record.carrier === 'SELF_PICKUP' && value === 'DELIVERED' ? 'Đã nhận tại kho' : undefined} /> },
    {
      title: 'Thao tác',
      key: 'actions',
      render: (_, record) => (
        <Space>
          <Button type="link" icon={<EyeOutlined />} onClick={() => openDetails(record)}>Chi tiết</Button>
          {record.status === 'PENDING' && <Popconfirm title="Hủy yêu cầu xuất kho?" description="Số lượng đã dành cho đơn sẽ được giải phóng sau khi hủy thành công." onConfirm={() => cancelOrder(record)}><Button type="link" danger>Hủy</Button></Popconfirm>}
        </Space>
      ),
    },
  ];

  const statusTabs = [
    { key: '', label: 'Tất cả' },
    { key: 'PENDING', label: `Chờ xử lý (${counts.data?.pending ?? '—'})` },
    { key: 'PREPARING', label: `Đang soạn (${counts.data?.preparing ?? '—'})` },
    { key: 'PACKED', label: `Đã đóng gói (${counts.data?.packed ?? '—'})` },
    { key: 'IN_DELIVERY', label: `Đang giao (${counts.data?.inDelivery ?? '—'})` },
    { key: 'DELIVERED', label: `Đã giao (${counts.data?.delivered ?? '—'})` },
  ];

  const orderItemColumns = [
    { title: 'Sản phẩm', dataIndex: 'productName', key: 'productName' },
    { title: 'SKU', dataIndex: 'sku', key: 'sku', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'SL yêu cầu', dataIndex: 'quantityRequested', key: 'quantityRequested', render: (value) => formatNumber(value) },
    { title: 'SL thực tế', dataIndex: 'quantityActual', key: 'quantityActual', render: (value) => formatNumber(value) },
  ];

  const codColumns = [
    { title: 'Mã đơn', dataIndex: 'orderCode', key: 'orderCode', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Mã vận đơn', dataIndex: 'trackingCode', key: 'trackingCode', render: (value) => value ? <span className="customer-tracking-code">{value}</span> : '—' },
    { title: 'Trạng thái giao hàng', dataIndex: 'shippingStatus', key: 'shippingStatus', render: (value) => <CustomerStatusTag status={value} /> },
    { title: 'Trạng thái đối soát', dataIndex: 'codStatus', key: 'codStatus', render: (value) => <CustomerStatusTag status={value} label={codStatusLabels[value]} /> },
    { title: 'Tiền thu hộ', dataIndex: 'codAmount', key: 'codAmount', render: formatCurrency },
  ];

  return (
    <>
      <CustomerPageHeader
        title="Yêu cầu xuất kho & Giao hàng"

        breadcrumb={['Trang chủ', 'Quản lý xuất kho', 'Yêu cầu xuất kho']}
        action={<><PlusOutlined /> Tạo đơn xuất kho</>}
        onAction={() => { form.resetFields(); setCreateOpen(true); }}
      />
      <Card className="customer-data-card" variant="borderless">
        <div className="list-toolbar">
          <Input.Search
            allowClear
            value={searchText}
            onChange={(event) => setSearchText(event.target.value)}
            onSearch={(value) => { setKeyword(value.trim()); setPage(0); }}
            placeholder="Tìm mã đơn, SĐT, người nhận..."
            style={{ maxWidth: 350 }}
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
        <Tabs activeKey={status} items={statusTabs.map((tab) => ({ key: tab.key, label: tab.label }))} onChange={(key) => { setStatus(key); setPage(0); }} />
        <ApiPanel loading={orders.loading} error={orders.error} onRetry={orders.reload}>
          {orders.data && (
            <Table
              rowKey={(record) => record.id ?? record.orderCode}
              columns={columns}
              dataSource={orders.data.items}
              size="middle"
              scroll={{ x: 1000 }}
              pagination={{
                current: page + 1,
                pageSize,
                total: orders.data.meta?.totalElements ?? orders.data.items.length,
                showSizeChanger: false,
                showTotal: (total) => `Hiển thị ${orders.data.items.length} / ${total} đơn`,
                onChange: (current) => setPage(current - 1),
              }}
            />
          )}
        </ApiPanel>
      </Card>

      <Card title="Theo dõi đối soát COD" className="customer-data-card" variant="borderless">
        <ApiPanel loading={codOrders.loading} error={codOrders.error} onRetry={codOrders.reload}>
          {codOrders.data && (
            <Table
              rowKey="orderId"
              columns={codColumns}
              dataSource={codOrders.data.items}
              size="middle"
              scroll={{ x: 900 }}
              pagination={{
                current: codPage + 1,
                pageSize,
                total: codOrders.data.meta?.totalElements ?? codOrders.data.items.length,
                showSizeChanger: false,
                onChange: (current) => setCodPage(current - 1),
              }}
            />
          )}
        </ApiPanel>
      </Card>

      <Modal title="Tạo yêu cầu xuất kho" open={createOpen} onCancel={() => setCreateOpen(false)} onOk={() => form.submit()} confirmLoading={busy} okText="Gửi yêu cầu" width={880}>
        <Form
          form={form}
          layout="vertical"
          initialValues={{ paymentMethod: 'NO_COLLECTION', items: [{}] }}
          onValuesChange={(changedValues, allValues) => {
            if (!Object.prototype.hasOwnProperty.call(changedValues, 'carrier')) return;
            if (allValues.carrier === 'SELF_PICKUP') {
              form.setFieldsValue({ paymentMethod: undefined, codAmount: undefined });
            } else if (!allValues.paymentMethod) {
              form.setFieldsValue({ paymentMethod: 'NO_COLLECTION' });
            }
          }}
          onFinish={submitCreate}
        >
          <Typography.Title level={5}>Thông tin người nhận</Typography.Title>
          <Typography.Paragraph type="secondary">
            {prefillLoading ? 'Đang lấy thông tin từ hồ sơ doanh nghiệp…' : 'Thông tin được điền sẵn từ hồ sơ doanh nghiệp. Bạn có thể sửa người nhận, số điện thoại và địa chỉ cho đơn này.'}
          </Typography.Paragraph>
          <Row gutter={12}>
            <Col xs={24} md={8}><Form.Item name="recipientName" label="Tên người nhận" rules={[{ required: true }]}><Input maxLength={150} /></Form.Item></Col>
            <Col xs={24} md={8}><Form.Item name="recipientPhone" label="Số điện thoại" rules={[{ required: true }]}><Input maxLength={20} /></Form.Item></Col>
            <Col xs={24} md={8}><Form.Item name="carrier" label="Đơn vị vận chuyển"><Select allowClear options={['GHN', 'VIETTEL_POST', 'SELF_PICKUP'].map((value) => ({ value, label: enumLabel(value) }))} /></Form.Item></Col>
          </Row>
          <Form.Item noStyle shouldUpdate={(previous, current) => previous.carrier !== current.carrier || previous.paymentMethod !== current.paymentMethod}>
            {({ getFieldValue }) => {
              const selfPickup = getFieldValue('carrier') === 'SELF_PICKUP';
              return <>
                {!selfPickup && <Form.Item name="deliveryAddress" label="Địa chỉ giao hàng" rules={[{ required: !selfPickup, message: 'Nhập địa chỉ giao hàng.' }]}>
                  <Input.TextArea maxLength={500} rows={2} />
                </Form.Item>}
                {!selfPickup && <Row gutter={12}>
                  <Col xs={24} md={12}><Form.Item name="paymentMethod" label="Thu tiền hàng" rules={[{ required: !selfPickup, message: 'Chọn hình thức thu tiền hàng.' }]}><Select disabled={selfPickup} options={[{ value: 'NO_COLLECTION', label: enumLabel('NO_COLLECTION') }, { value: 'COD', label: 'Thu hộ COD' }]} /></Form.Item></Col>
                  <Col xs={24} md={12}>{!selfPickup && getFieldValue('paymentMethod') === 'COD' && <Form.Item name="codAmount" label="Số tiền hàng cần thu từ người nhận" rules={[{ required: true, message: 'Nhập số tiền thu hộ.' }, { type: 'number', min: 1, message: 'Số tiền thu hộ phải lớn hơn 0.' }]}><InputNumber min={1} precision={0} className="full-width" addonAfter="đ" /></Form.Item>}</Col>
                </Row>}
                {!selfPickup && <Typography.Paragraph type="secondary">{shippingFeeNotice}</Typography.Paragraph>}
                {!selfPickup && getFieldValue('paymentMethod') === 'NO_COLLECTION' && <Typography.Paragraph type="secondary">Doanh nghiệp tự xử lý thanh toán với người nhận hoặc đơn không phát sinh tiền hàng. Có thể ghi thông tin thanh toán trong ghi chú.</Typography.Paragraph>}
              </>;
            }}
          </Form.Item>
          <Form.Item name="note" label="Ghi chú"><Input.TextArea maxLength={200} rows={2} /></Form.Item>
          <Typography.Title level={5}>Sản phẩm cần xuất</Typography.Title>
          <ApiPanel loading={inventory.loading} error={inventory.error} onRetry={inventory.reload}>
            <Form.List name="items">
              {(fields, { add, remove }) => (
                <>
                  {fields.map(({ key, name, ...restField }) => (
                    <Row gutter={8} key={key} align="middle">
                      <Col flex="auto"><Form.Item {...restField} name={[name, 'productId']} rules={[{ required: true, message: 'Chọn sản phẩm.' }]}><Select showSearch optionFilterProp="label" placeholder="Chọn hàng tồn kho" options={(inventory.data?.items || []).map((item) => ({ value: item.productId, label: `${item.sku} · ${item.productName} (khả dụng ${formatNumber(item.available)})` }))} /></Form.Item></Col>
                      <Col flex="180px"><Form.Item {...restField} name={[name, 'quantityRequested']} rules={[{ required: true, message: 'Nhập số lượng xuất.' }]}><InputNumber min={0.001} precision={3} formatter={formatRequestedQuantity} className="full-width" placeholder="Số lượng xuất" /></Form.Item></Col>
                      <Col><Button danger type="text" icon={<DeleteOutlined />} disabled={fields.length === 1} onClick={() => remove(name)} /></Col>
                    </Row>
                  ))}
                  <Button type="dashed" icon={<PlusOutlined />} onClick={() => add()} block>Thêm sản phẩm</Button>
                </>
              )}
            </Form.List>
          </ApiPanel>
        </Form>
      </Modal>

      <Modal title="Chi tiết yêu cầu xuất kho" open={detailOpen} onCancel={() => setDetailOpen(false)} footer={null} width={860}>
        {busy && !selectedOrder ? <div className="modal-loading">Đang tải chi tiết đơn...</div> : selectedOrder && (
          <>
            <Descriptions bordered size="small" column={{ xs: 1, sm: 2, md: 3 }}>
              <Descriptions.Item label="Mã đơn"><span className="customer-code-link">{selectedOrder.orderCode}</span></Descriptions.Item>
              <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={selectedOrder.status} label={selectedOrder.carrier === 'SELF_PICKUP' && selectedOrder.status === 'DELIVERED' ? 'Đã nhận tại kho' : undefined} /></Descriptions.Item>
              <Descriptions.Item label="Ngày tạo">{formatDate(selectedOrder.createdAt, true)}</Descriptions.Item>
              <Descriptions.Item label="Thu tiền hàng">{outboundPaymentLabel(selectedOrder)}</Descriptions.Item>
              {selectedOrder.paymentMethod === 'COD' && <Descriptions.Item label="Tiền hàng thu hộ">{formatCurrency(selectedOrder.codAmount)}</Descriptions.Item>}
              <Descriptions.Item label="Người nhận">{selectedOrder.recipientName}</Descriptions.Item>
              <Descriptions.Item label="Điện thoại">{selectedOrder.recipientPhone}</Descriptions.Item>
              <Descriptions.Item label="Vận đơn">{selectedOrder.trackingCode ? <span className="customer-tracking-code">{selectedOrder.trackingCode}</span> : '—'}</Descriptions.Item>
              <Descriptions.Item label="Địa chỉ" span={3}>{selectedOrder.carrier === 'SELF_PICKUP' ? 'Nhận tại kho SGU' : selectedOrder.deliveryAddress || '—'}</Descriptions.Item>
            </Descriptions>
            <div className="detail-toolbar"><Typography.Title level={5}>Sản phẩm xuất kho</Typography.Title></div>
            <Table rowKey={(item) => item.itemId ?? item.productId} columns={orderItemColumns} dataSource={selectedOrder.items || []} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
          </>
        )}
      </Modal>
    </>
  );
}
