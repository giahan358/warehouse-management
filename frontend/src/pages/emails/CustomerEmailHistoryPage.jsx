import { useCallback, useState } from 'react';
import { Button, Card, Descriptions, Drawer, Select, Space, Table, Tag, Typography, message } from 'antd';
import { MailOutlined, ReloadOutlined } from '@ant-design/icons';
import emailApi from '../../api/emailApi';
import { displayEmailContent } from '../../utils/emailContent';
import { getApiErrorMessage } from '../../api/customerPortalApi';
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import useApiData from '../../utils/useApiData';
import { formatDate } from '../../utils/customerFormatters';

const pageSize = 10;
const statusLabels = {
  SENT: { label: 'Đã gửi', color: 'success' },
  FAILED: { label: 'Thất bại', color: 'error' },
  PENDING: { label: 'Đang xử lý', color: 'processing' },
};

export default function CustomerEmailHistoryPage() {
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState('');
  const [detail, setDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const loadHistory = useCallback(async () => emailApi.getHistory({
    page, size: pageSize, ...(status ? { status } : {}),
  }), [page, status]);
  const history = useApiData(loadHistory);

  const openDetail = async (row) => {
    setDetail(row);
    setDetailLoading(true);
    try {
      setDetail(await emailApi.getById(row.id));
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setDetailLoading(false);
    }
  };

  const columns = [
    { title: 'Thời gian', dataIndex: 'createdAt', render: (value, row) => formatDate(row.sentAt ?? value, true) },
    { title: 'Tiêu đề', dataIndex: 'subject', render: (value) => value || '—' },
    { title: 'Trạng thái', dataIndex: 'status', render: (value) => <Tag color={statusLabels[value]?.color}>{statusLabels[value]?.label ?? value}</Tag> },
    { title: 'Thao tác', align: 'right', render: (_, row) => <Button type="link" onClick={() => openDetail(row)}>Xem chi tiết</Button> },
  ];

  return <>
    <CustomerPageHeader title="Thông báo email" subtitle="Tra cứu email thông báo được gửi liên quan đến hoạt động của doanh nghiệp." breadcrumb={['Trang chủ', 'Tài khoản', 'Thông báo email']} />
    <Card className="customer-data-card" variant="borderless">
      <Space wrap style={{ marginBottom: 16 }}>
        <Select value={status} onChange={(value) => { setStatus(value); setPage(0); }} style={{ width: 190 }} options={[
          { value: '', label: 'Tất cả trạng thái' },
          ...Object.entries(statusLabels).map(([value, item]) => ({ value, label: item.label })),
        ]} />
        <Button icon={<ReloadOutlined />} onClick={history.reload}>Làm mới</Button>
      </Space>
      <ApiPanel loading={history.loading} error={history.error} onRetry={history.reload}>
        {history.data && <Table rowKey="id" columns={columns} dataSource={history.data.items} scroll={{ x: 720 }} pagination={{
          current: page + 1, pageSize,
          total: history.data.meta?.totalElements ?? history.data.totalElements ?? history.data.items.length,
          showSizeChanger: false,
          showTotal: (total) => `Tổng cộng ${total} email`,
          onChange: (current) => setPage(current - 1),
        }} />}
      </ApiPanel>
    </Card>
    <Drawer open={!!detail} onClose={() => setDetail(null)} width={560} title={<><MailOutlined /> Chi tiết email</>} loading={detailLoading}>
      {detail && <Descriptions bordered size="small" column={1}>
        <Descriptions.Item label="Người nhận">{detail.recipientEmail || '—'}</Descriptions.Item>
        <Descriptions.Item label="Tiêu đề">{detail.subject || '—'}</Descriptions.Item>
        <Descriptions.Item label="Trạng thái"><Tag color={statusLabels[detail.status]?.color}>{statusLabels[detail.status]?.label ?? detail.status}</Tag></Descriptions.Item>
        <Descriptions.Item label="Thời gian">{formatDate(detail.sentAt ?? detail.createdAt, true)}</Descriptions.Item>
        {detail.errorMessage && <Descriptions.Item label="Lỗi gửi">{detail.errorMessage}</Descriptions.Item>}
        <Descriptions.Item label="Nội dung"><Typography.Paragraph style={{ whiteSpace: 'pre-wrap', marginBottom: 0 }}>{displayEmailContent(detail.content)}</Typography.Paragraph></Descriptions.Item>
      </Descriptions>}
    </Drawer>
  </>;
}
