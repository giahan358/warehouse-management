import { resolveVnpayResult } from '../../utils/vnpayResult';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CreditCardOutlined, EyeOutlined } from '@ant-design/icons';
import {
  Button,
  Card,
  Descriptions,
  Input,
  message,
  Modal,
  Space,
  Table,
  Tabs,
  Typography,
  Tooltip,
} from 'antd';
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi';
import { getPayment } from '../../api/paymentApi';
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import CustomerStatusTag from '../../components/common/CustomerStatusTag';
import useApiData from '../../utils/useApiData';
import { formatCurrency, formatDate, formatNumber } from '../../utils/customerFormatters';
import { enumLabel } from '../../utils/enumLabels';
import { downloadDocumentPdf } from '../../api/documentReportApi';
import RentalAgreementCard from '../../components/common/RentalAgreementCard';

const pageSize = 10;

export default function InvoicesPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const handledPaymentResult = useRef(false);
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState('');
  const [keyword, setKeyword] = useState('');
  const [searchText, setSearchText] = useState('');
  const [detailOpen, setDetailOpen] = useState(false);
  const [selectedInvoice, setSelectedInvoice] = useState(null);
  const [busy, setBusy] = useState(false);
  const [paymentDetail, setPaymentDetail] = useState(null);
  const [paymentLoading, setPaymentLoading] = useState(false);

  const loadInvoices = useCallback(
    () => customerApi.invoices.getList({ page, size: pageSize, status: status || undefined, keyword: keyword || undefined }),
    [keyword, page, status],
  );
  const invoices = useApiData(loadInvoices);

  useEffect(() => {
    const result = searchParams.get('paymentResult');
    const paymentId = searchParams.get('paymentId');
    if (!['success', 'pending', 'failed', 'cancelled'].includes(result)) return;
    const key = result + ':' + (paymentId ?? '');
    if (handledPaymentResult.current?.key !== key) {
      handledPaymentResult.current = { key, promise: resolveVnpayResult(result, paymentId, getPayment) };
    }
    let active = true;
    handledPaymentResult.current.promise.then((latestResult) => {
      if (!active) return;
      const resultMessages = {
        success: () => message.success('Thanh toán VNPay thành công.'),
        pending: () => message.info('Giao dịch đang được đối soát. Vui lòng tải lại hóa đơn để xem trạng thái mới nhất.'),
        failed: () => message.error('Giao dịch VNPay không thành công. Vui lòng kiểm tra trạng thái hóa đơn trước khi thử lại.'),
        cancelled: () => message.warning('Bạn đã hủy giao dịch VNPay.'),
      };
      resultMessages[latestResult]();
      invoices.reload();
      setSearchParams((current) => {
        const next = new URLSearchParams(current);
        next.delete('paymentResult');
        next.delete('paymentId');
        return next;
      }, { replace: true });
    });
    return () => { active = false; };
  }, [searchParams, setSearchParams, invoices.reload]);

  const openDetails = async (invoice) => {
    setBusy(true);
    setDetailOpen(true);
    setSelectedInvoice(null);
    try {
      setSelectedInvoice(await customerApi.invoices.getById(invoice.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
      setDetailOpen(false);
    } finally {
      setBusy(false);
    }
  };

  const payInvoice = async (invoice) => {
    setBusy(true);
    try {
      const payment = await customerApi.invoices.createVnpayPayment(invoice.id);
      if (payment?.mock) {
        message.success('Đã mô phỏng thanh toán hóa đơn thành công.');
        invoices.reload();
        return;
      }
      if (!payment?.paymentUrl) {
        throw new Error('Backend không trả về liên kết thanh toán VNPay.');
      }
      window.location.assign(payment.paymentUrl);
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const openPaymentDetail = async (payment) => {
    if (!payment?.id) return;
    setPaymentLoading(true);
    try {
      setPaymentDetail(await getPayment(payment.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setPaymentLoading(false);
    }
  };

  const columns = [
    { title: 'Kỳ cước', dataIndex: 'periodStart', key: 'periodStart', render: (value, record) => value && record.periodEnd ? `${formatDate(value)} – ${formatDate(record.periodEnd)}` : record.description || '—' },
    { title: 'Mã hóa đơn', dataIndex: 'invoiceCode', key: 'invoiceCode', render: (value) => <span className="customer-code-link">{value}</span> },
    { title: 'Mô tả dịch vụ', dataIndex: 'description', key: 'description' },
    { title: 'Hạn thanh toán', dataIndex: 'dueDate', key: 'dueDate', render: formatDate },
    { title: 'Tổng thanh toán', dataIndex: 'totalAmount', key: 'totalAmount', render: (value) => <Typography.Text strong>{formatCurrency(value)}</Typography.Text> },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <CustomerStatusTag status={value} /> },
    {
      title: 'Thao tác',
      key: 'actions',
      render: (_, invoice) => (
        <Space>
          <Tooltip title="Xem chi tiết"><Button type="text" aria-label="Xem chi tiết hóa đơn" icon={<EyeOutlined />} onClick={() => openDetails(invoice)} /></Tooltip>
          {['UNPAID', 'OVERDUE'].includes(invoice.status) && <Button type="primary" size="small" icon={<CreditCardOutlined />} loading={busy} onClick={() => payInvoice(invoice)}>Thanh toán</Button>}
        </Space>
      ),
    },
  ];

  const itemColumns = [
    { title: 'Khoản mục phí', dataIndex: 'description', key: 'description' },
    { title: 'Khối lượng / SL', dataIndex: 'quantity', key: 'quantity', render: (value, record) => `${formatNumber(value, 3)} ${record.unit || ''}` },
    { title: 'Đơn giá', dataIndex: 'unitPrice', key: 'unitPrice', render: formatCurrency },
    { title: 'Thành tiền', dataIndex: 'lineAmount', key: 'lineAmount', render: formatCurrency },
  ];

  const paymentColumns = [
    { title: 'Phương thức', dataIndex: 'paymentMethod', key: 'paymentMethod', render: (value) => enumLabel(value) },
    { title: 'Mã giao dịch', dataIndex: 'vnpTransactionNo', key: 'vnpTransactionNo', render: (value, record) => value || record.id || '—' },
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: formatCurrency },
    { title: 'Thời gian', dataIndex: 'paidAt', key: 'paidAt', render: (value) => formatDate(value, true) },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <CustomerStatusTag status={value} /> },
    { title: 'Chi tiết', key: 'detail', render: (_, payment) => payment.id ? <Button type="link" loading={paymentLoading} onClick={() => openPaymentDetail(payment)}>Xem giao dịch</Button> : '—' },
  ];

  const tabItems = [
    { key: '', label: 'Tất cả' },
    { key: 'UNPAID', label: 'Chưa thanh toán' },
    { key: 'OVERDUE', label: 'Quá hạn' },
    { key: 'PAID', label: 'Đã thanh toán' },
  ];

  return (
    <>
      <CustomerPageHeader
        title="Hóa đơn dịch vụ kho"
        subtitle="Theo dõi tiền thuê kho và lịch sử thanh toán. Đã bao gồm xử lý nhập/xuất tiêu chuẩn."
        breadcrumb={['Trang chủ', 'Tài chính & Phí kho', 'Hóa đơn dịch vụ kho']}
      />
      <RentalAgreementCard revision={invoices.data} />
      <Card className="customer-data-card" variant="borderless">
        <div className="list-toolbar">
          <Input.Search
            allowClear
            value={searchText}
            onChange={(event) => setSearchText(event.target.value)}
            onSearch={(value) => { setKeyword(value.trim()); setPage(0); }}
            placeholder="Tìm mã hóa đơn..."
            style={{ maxWidth: 350 }}
          />
        </div>
        <Tabs activeKey={status} items={tabItems} onChange={(key) => { setStatus(key); setPage(0); }} />
        <ApiPanel loading={invoices.loading} error={invoices.error} onRetry={invoices.reload}>
          {invoices.data && (
            <Table
              rowKey={(record) => record.id ?? record.invoiceCode}
              columns={columns}
              dataSource={invoices.data.items}
              size="middle"
              scroll={{ x: 900 }}
              pagination={{
                current: page + 1,
                pageSize,
                total: invoices.data.meta?.totalElements ?? invoices.data.items.length,
                showSizeChanger: false,
                showTotal: (total) => `Hiển thị ${invoices.data.items.length} / ${total} hóa đơn`,
                onChange: (current) => setPage(current - 1),
              }}
            />
          )}
        </ApiPanel>
      </Card>

      <Modal title="Chi tiết hóa đơn" open={detailOpen} onCancel={() => setDetailOpen(false)} footer={selectedInvoice ? <Button onClick={() => downloadDocumentPdf(`/invoices/${selectedInvoice.id}/pdf`, `hoa-don-${selectedInvoice.invoiceCode}.pdf`).catch((error) => message.error(getApiErrorMessage(error)))}>Tải hóa đơn PDF</Button> : null} width={860}>
        {busy && !selectedInvoice ? <div className="modal-loading">Đang tải chi tiết hóa đơn...</div> : selectedInvoice && (
          <>
            <Descriptions bordered size="small" column={{ xs: 1, sm: 2, md: 3 }}>
              <Descriptions.Item label="Mã hóa đơn"><span className="customer-code-link">{selectedInvoice.invoiceCode}</span></Descriptions.Item>
              <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={selectedInvoice.status} /></Descriptions.Item>
              <Descriptions.Item label="Hạn thanh toán">{formatDate(selectedInvoice.dueDate)}</Descriptions.Item>
              <Descriptions.Item label="Kỳ hóa đơn">{formatDate(selectedInvoice.periodStart)} – {formatDate(selectedInvoice.periodEnd)}</Descriptions.Item>
              <Descriptions.Item label="Tiền trước thuế">{formatCurrency(selectedInvoice.amount)}</Descriptions.Item>
              <Descriptions.Item label="VAT">{formatCurrency(selectedInvoice.vatAmount)}</Descriptions.Item>
              <Descriptions.Item label="Tổng thanh toán">{formatCurrency(selectedInvoice.totalAmount)}</Descriptions.Item>
            </Descriptions>
            <div className="detail-toolbar"><Typography.Title level={5}>Chi tiết phí dịch vụ</Typography.Title></div>
            <Table rowKey={(item, index) => item.id ?? index} columns={itemColumns} dataSource={selectedInvoice.items || []} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
            <div className="detail-toolbar"><Typography.Title level={5}>Giao dịch thanh toán</Typography.Title></div>
            <Table rowKey={(payment, index) => payment.id ?? index} columns={paymentColumns} dataSource={selectedInvoice.payments || []} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
            {['UNPAID', 'OVERDUE'].includes(selectedInvoice.status) && <div className="modal-footer-action"><Button type="primary" icon={<CreditCardOutlined />} loading={busy} onClick={() => payInvoice(selectedInvoice)}>Thanh toán qua VNPay</Button></div>}
          </>
        )}
      </Modal>
      <Modal title="Chi tiết giao dịch thanh toán" open={!!paymentDetail} onCancel={() => setPaymentDetail(null)} footer={null} confirmLoading={paymentLoading}>
        {paymentDetail && <Descriptions bordered size="small" column={1}>
          <Descriptions.Item label="Mã giao dịch">{paymentDetail.vnpTransactionNo || paymentDetail.transactionRef || paymentDetail.vnpTxnRef || paymentDetail.id}</Descriptions.Item>
          <Descriptions.Item label="Mã hóa đơn"><span className="customer-code-link">{paymentDetail.invoiceCode || paymentDetail.invoiceId || '—'}</span></Descriptions.Item>
          <Descriptions.Item label="Phương thức">{enumLabel(paymentDetail.paymentMethod)}</Descriptions.Item>
          <Descriptions.Item label="Số tiền">{formatCurrency(paymentDetail.amount)}</Descriptions.Item>
          <Descriptions.Item label="Trạng thái"><CustomerStatusTag status={paymentDetail.status} /></Descriptions.Item>
          <Descriptions.Item label="Ngân hàng">{paymentDetail.vnpBankCode || '—'}</Descriptions.Item>
          <Descriptions.Item label="Mã phản hồi VNPay">{paymentDetail.vnpResponseCode || '—'}</Descriptions.Item>
          <Descriptions.Item label="Thời gian thanh toán">{formatDate(paymentDetail.paidAt, true)}</Descriptions.Item>
        </Descriptions>}
      </Modal>
    </>
  );
}
