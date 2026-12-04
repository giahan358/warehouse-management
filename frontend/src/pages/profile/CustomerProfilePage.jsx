import { useCallback, useEffect, useState } from 'react';
import { BankOutlined, CheckCircleOutlined, SaveOutlined } from '@ant-design/icons';
import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  Form,
  Input,
  message,
  Modal,
  Progress,
  Row,
  Select,
  Statistic,
  Typography,
} from 'antd';
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi';
import ApiPanel from '../../components/common/ApiPanel';
import CustomerPageHeader from '../../components/common/CustomerPageHeader';
import useApiData from '../../utils/useApiData';
import { formatNumber } from '../../utils/customerFormatters';
import { enumLabel } from '../../utils/enumLabels';
import servicePlanApi from '../../api/servicePlanApi';
import ServicePlanDetails from '../../components/common/ServicePlanDetails';
import servicePlanChangeApi from '../../api/servicePlanChangeApi';

const PLAN_CAPACITY = { STANDARD: 100, PRO: 500, ENTERPRISE: 1500 };

export default function ProfilePage() {
  const [form] = Form.useForm();
  const [busy, setBusy] = useState(false);
  const [upgradeOpen, setUpgradeOpen] = useState(false);
  const [upgradePlan, setUpgradePlan] = useState(null);
  const [upgradeBusy, setUpgradeBusy] = useState(false);
  const [planRequests, setPlanRequests] = useState([]);
  const loadProfile = useCallback(() => customerApi.profile.get(), []);
  const profile = useApiData(loadProfile);
  const loadSubscription = useCallback(() => servicePlanApi.getMine(), []);
  const subscription = useApiData(loadSubscription);

  useEffect(() => {
    servicePlanChangeApi.getMine().then(setPlanRequests).catch(() => setPlanRequests([]));
  }, []);

  useEffect(() => {
    if (profile.data) form.setFieldsValue(profile.data);
  }, [form, profile.data]);

  const saveProfile = async (values) => {
    setBusy(true);
    try {
      await customerApi.profile.update({
        businessName: values.businessName,
        phone: values.phone,
        address: values.address,
        legalRepresentative: values.legalRepresentative || undefined,
        billingEmail: values.billingEmail || undefined,
      });
      message.success('Đã lưu hồ sơ doanh nghiệp.');
      profile.reload();
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const currentPlan = subscription.data?.plan?.code ?? profile.data?.servicePackage;
  const currentCapacity = PLAN_CAPACITY[currentPlan] ?? Number(profile.data?.capacityM3 ?? 0);
  const upgradeOptions = Object.entries(PLAN_CAPACITY).filter(([, capacity]) => capacity > currentCapacity)
    .map(([value, capacity]) => ({ value, label: `${enumLabel(value)} · ${formatNumber(capacity)} m³` }));
  const activePlanRequest = planRequests.find((request) => ['PENDING', 'APPROVED'].includes(request.status));

  const requestUpgrade = async () => {
    if (!upgradePlan) return;
    setUpgradeBusy(true);
    try {
      await servicePlanChangeApi.requestUpgrade(upgradePlan);
      message.success('Đã gửi yêu cầu nâng gói cho Admin duyệt.');
      setUpgradeOpen(false);
      setPlanRequests(await servicePlanChangeApi.getMine());
    } catch (error) {
      message.error(getApiErrorMessage(error));
    } finally {
      setUpgradeBusy(false);
    }
  };

  const businessFields = (
        <Row gutter={[16, 8]}>
          <Col xs={24} md={12}>
            <Form.Item name="businessName" label="Tên doanh nghiệp" rules={[{ required: true, message: 'Vui lòng nhập tên doanh nghiệp.' }, { max: 200 }]}>
              <Input maxLength={200} />
            </Form.Item>
          </Col>
          <Col xs={24} md={12}>
            <Form.Item name="taxCode" label="Mã số thuế">
              <Input disabled />
            </Form.Item>
            <Typography.Text className="field-help">Mã số thuế cần được cập nhật theo quy trình hỗ trợ khách hàng.</Typography.Text>
          </Col>
          <Col xs={24} md={12}>
            <Form.Item name="legalRepresentative" label="Người đại diện pháp luật">
              <Input maxLength={150} />
            </Form.Item>
          </Col>
          <Col xs={24} md={12}>
            <Form.Item name="phone" label="Số điện thoại doanh nghiệp" rules={[{ required: true }, { max: 20 }]}>
              <Input maxLength={20} />
            </Form.Item>
          </Col>
          <Col xs={24}>
            <Form.Item name="address" label="Địa chỉ doanh nghiệp" rules={[{ required: true }, { max: 500 }]}>
              <Input.TextArea rows={2} maxLength={500} />
            </Form.Item>
          </Col>
          <Col xs={24} md={12}>
            <Form.Item name="billingEmail" label="Email nhận hóa đơn">
              <Input type="email" maxLength={255} />
            </Form.Item>
          </Col>
        </Row>
  );

  return (
    <>
      <CustomerPageHeader
        title="Hồ sơ Doanh nghiệp & Tài khoản"
        subtitle="Quản lý thông tin pháp lý, địa chỉ liên hệ và email nhận hóa đơn."
        breadcrumb={['Trang chủ', 'Tài khoản', 'Hồ sơ doanh nghiệp']}
      />
      <ApiPanel loading={profile.loading} error={profile.error} onRetry={profile.reload}>
        {profile.data && (
          <>
            <Row gutter={[12, 12]} className="profile-summary">
              <Col xs={24} xl={10}>
                <Card className="profile-business-card" variant="borderless">
                  <div className="profile-company-heading">
                    <span className="profile-company-icon"><BankOutlined /></span>
                    <div><Typography.Title level={4}>{profile.data.businessName}</Typography.Title><Typography.Text type="secondary">{profile.data.customerCode}</Typography.Text></div>
                  </div>
                  <Descriptions column={1} size="small">
                    <Descriptions.Item label="Người đại diện">{profile.data.legalRepresentative || '—'}</Descriptions.Item>
                    <Descriptions.Item label="Email đăng nhập">{profile.data.email || '—'}</Descriptions.Item>
                    <Descriptions.Item label="Gói dịch vụ">{enumLabel(profile.data.servicePackage)}</Descriptions.Item>
                  </Descriptions>
                </Card>
              </Col>
              <Col xs={24} xl={14}>
                <Card className="capacity-profile-card" variant="borderless">
                  <div className="capacity-profile-heading">
                    <div><Typography.Text type="secondary">TÌNH TRẠNG TÀI NGUYÊN LƯU TRỮ</Typography.Text><Typography.Title level={5}>Hạn mức thể tích & Sử dụng thực tế</Typography.Title></div>
                    <Typography.Text strong>{formatNumber(profile.data.usedM3, 2)} / {formatNumber(profile.data.capacityM3, 2)} m³</Typography.Text>
                  </div>
                  {profile.data.usedPercent == null ? <Typography.Text type="secondary">Chưa có tỷ lệ sử dụng từ hệ thống.</Typography.Text> : <Progress percent={Number(profile.data.usedPercent)} />}
                  <Row gutter={8}>
                    <Col span={8}><Statistic title="Đang lưu trữ" value={profile.data.usedM3 ?? '—'} suffix="m³" /></Col>
                    <Col span={8}><Statistic title="Giữ chỗ trước" value={profile.data.reservedInboundM3 ?? '—'} suffix="m³" /></Col>
                    <Col span={8}><Statistic title="Dung lượng còn" value={profile.data.remainingM3 ?? '—'} suffix="m³" /></Col>
                  </Row>
                </Card>
              </Col>
            </Row>
            {subscription.error && <Alert type="warning" showIcon title="Chưa tải được thông tin biểu phí và hợp đồng" action={<Button onClick={subscription.reload}>Thử lại</Button>} style={{ marginBottom: 16 }} />}
            {subscription.data && <>
              <ServicePlanDetails plan={subscription.data.plan} showCapacity={false} />
              <Descriptions column={2} size="small" style={{ marginBottom: 20 }}>
                <Descriptions.Item label="Ngày bắt đầu hợp đồng">{subscription.data.startDate || 'Chưa thiết lập hợp đồng'}</Descriptions.Item>
                <Descriptions.Item label="Ngày hết hạn hợp đồng">{subscription.data.endDate || 'Chưa thiết lập hợp đồng'}</Descriptions.Item>
              </Descriptions>
              <Card size="small" style={{ marginBottom: 20 }}>
                {activePlanRequest ? <Alert type="info" showIcon
                  title={activePlanRequest.status === 'PENDING' ? `Yêu cầu nâng lên gói ${enumLabel(activePlanRequest.requestedPackage)} đang chờ Admin duyệt.` : `Yêu cầu nâng gói đã được duyệt; có hiệu lực từ ${activePlanRequest.effectiveDate}.`}
                /> : <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12 }}>
                  <Typography.Text type="secondary">Muốn tăng hạn mức trong kỳ? Gửi yêu cầu để Admin duyệt. Gói mới có hiệu lực từ đầu tháng kế tiếp.</Typography.Text>
                  <Button disabled={!upgradeOptions.length} onClick={() => { setUpgradePlan(upgradeOptions[0]?.value ?? null); setUpgradeOpen(true); }}>Yêu cầu nâng gói</Button>
                </div>}
              </Card>
            </>}
            <Card className="customer-data-card profile-form-card" variant="borderless">
              <div className="profile-policy"><CheckCircleOutlined /> Thông tin định danh doanh nghiệp được đồng bộ theo hồ sơ khách hàng. Mã số thuế, gói dịch vụ và hạn mức do hệ thống quản lý.</div>
              <Form form={form} layout="vertical" onFinish={saveProfile}>
                <Typography.Title level={5}>Thông tin doanh nghiệp & Liên hệ</Typography.Title>
                {businessFields}
                <div className="profile-form-footer">
                  <Typography.Text type="secondary">Các thay đổi hồ sơ được gửi lên hệ thống để lưu và kiểm tra.</Typography.Text>
                  <SpaceButtons busy={busy} onCancel={() => form.setFieldsValue(profile.data)} />
                </div>
              </Form>
            </Card>
          </>
        )}
      </ApiPanel>
      <Modal open={upgradeOpen} title="Yêu cầu nâng gói dịch vụ" okText="Gửi yêu cầu" cancelText="Để sau"
        confirmLoading={upgradeBusy} onOk={requestUpgrade} onCancel={() => setUpgradeOpen(false)}>
        <p>Chọn gói có dung tích cao hơn gói hiện tại ({enumLabel(currentPlan)} · {formatNumber(currentCapacity)} m³).</p>
        <Select value={upgradePlan} onChange={setUpgradePlan} style={{ width: '100%' }} options={upgradeOptions} />
        <Typography.Paragraph type="secondary" style={{ marginTop: 12, marginBottom: 0 }}>
          Nếu Admin duyệt, gói và hạn mức mới bắt đầu từ ngày đầu tháng kế tiếp; hợp đồng vẫn hết hạn theo ngày hiện tại.
        </Typography.Paragraph>
      </Modal>
    </>
  );
}

function SpaceButtons({ busy, onCancel }) {
  return (
    <div className="profile-buttons">
      <Button onClick={onCancel}>Hủy thay đổi</Button>
      <Button type="primary" icon={<SaveOutlined />} htmlType="submit" loading={busy}>Lưu thay đổi hồ sơ</Button>
    </div>
  );
}
