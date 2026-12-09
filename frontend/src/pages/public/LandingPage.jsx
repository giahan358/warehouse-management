import BrandLogo from '../../components/common/BrandLogo';
import { useEffect, useState } from 'react';
import { Alert, Button, Spin } from 'antd';
import { ArrowRightOutlined, CheckOutlined } from '@ant-design/icons';
import servicePlanApi from '../../api/servicePlanApi';
import { formatCurrency } from '../../utils/formatCurrency';
import { formatNumber } from '../../utils/customerFormatters';
import '../../assets/styles/landing.css';

const introductions = {
  STANDARD: 'Bắt đầu lưu kho với quy mô gọn nhẹ.',
  PRO: 'Thêm không gian cho doanh nghiệp đang phát triển.',
  ENTERPRISE: 'Dung tích lớn cho nhu cầu vận hành thường xuyên.',
};
const feeLabel = (fee) => fee ? `${formatCurrency(Number(fee.unitPrice))}/${fee.unit}` : 'Liên hệ tư vấn';

export default function LandingPage() {
  const [plans, setPlans] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);
  const load = () => {
    setLoading(true);
    setError(false);
    servicePlanApi.getAll().then(setPlans).catch(() => setError(true)).finally(() => setLoading(false));
  };
  useEffect(() => {
    let active = true;
    servicePlanApi.getAll().then((data) => { if (active) setPlans(data); })
      .catch(() => { if (active) setError(true); }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, []);

  return <div className="landing-page">
    <header className="landing-header">
      <a className="landing-brand" href="/" aria-label="LogiStorage — Trang chủ"><BrandLogo size={42} /><span>LogiStorage<small>Kho SGU</small></span></a>
      <nav aria-label="Điều hướng chính"><Button href="/customer/login">Đăng nhập</Button><Button type="primary" href="/customer/register">Đăng ký</Button></nav>
    </header>

    <main>
      <section className="landing-hero">
        <div className="landing-eyebrow">DỊCH VỤ LƯU KHO CHO DOANH NGHIỆP</div>
        <h1>Không gian cho hàng hóa.<br /><span>Chủ động cho doanh nghiệp.</span></h1>
        <p>Lưu trữ tại kho SGU, theo dõi tồn kho và yêu cầu nhập xuất trên cùng một hệ thống. Nhận lại hàng tại kho hoặc giao đến địa chỉ doanh nghiệp chỉ định.</p>
        <a className="landing-explore" href="#service-plans">Khám phá các gói dịch vụ <ArrowRightOutlined /></a>
        <div className="landing-highlights"><span><CheckOutlined /> Theo dõi tồn kho</span><span><CheckOutlined /> Quản lý nhập xuất</span><span><CheckOutlined /> Tra cứu hóa đơn trực tuyến</span></div>
      </section>

      <section id="service-plans" className="landing-plans" aria-labelledby="plans-title">
        <div className="landing-section-heading"><span className="landing-eyebrow">GÓI DỊCH VỤ</span><h2 id="plans-title">Chọn không gian phù hợp với bạn</h2><p>Ba gói dung tích, cùng một quy trình quản lý hàng hóa rõ ràng.</p></div>
        {loading ? <div className="landing-loading"><Spin /><p>Đang tải thông tin gói dịch vụ…</p></div> : error ? <Alert type="warning" showIcon title="Chưa tải được thông tin gói dịch vụ" description="Vui lòng thử lại để xem dung tích và biểu phí hiện hành." action={<Button onClick={load}>Thử lại</Button>} /> : <div className="landing-plan-grid">
          {plans.map((plan) => <article className={`landing-plan ${plan.code === 'PRO' ? 'landing-plan-featured' : ''}`} key={plan.code}>
            <div className="landing-plan-name">{plan.code}</div>
            <p className="landing-plan-intro">{introductions[plan.code] || plan.description}</p>
            <div className="landing-capacity">{formatNumber(plan.capacityM3)} <span>m³</span></div>
            <p className="landing-capacity-label">Dung tích lưu kho được cấp</p>
            <div className="landing-plan-price">{feeLabel(plan.monthlyFee)}</div>
            <dl><div><dt>Thời hạn hợp đồng mặc định</dt><dd>{plan.contractMonths} tháng</dd></div><div><dt>Chu kỳ thanh toán</dt><dd>Hàng tháng</dd></div><div><dt>Phí xử lý nhập hàng</dt><dd>Đã bao gồm</dd></div><div><dt>Phí xử lý xuất hàng</dt><dd>Đã bao gồm</dd></div></dl>
            <ul><li><CheckOutlined /> Quản lý sản phẩm và tồn kho</li><li><CheckOutlined /> Đăng ký nhập, yêu cầu xuất hàng</li><li><CheckOutlined /> Nhận tại kho hoặc giao theo yêu cầu</li><li><CheckOutlined /> Xem hóa đơn, thanh toán VNPay</li></ul>
            <Button block size="large" type={plan.code === 'PRO' ? 'primary' : 'default'} href={`/customer/register?plan=${plan.code}`}>Đăng ký gói này <ArrowRightOutlined /></Button>
          </article>)}
        </div>}
        <p className="landing-pricing-note">Phí thuê tháng tính theo dung tích gói, kể cả khi chưa sử dụng hết. Đã bao gồm xử lý nhập/xuất tiêu chuẩn; đơn giá chưa gồm VAT. Phí vận chuyển thanh toán trực tiếp với đơn vị vận chuyển. Hoàn tất hồ sơ, xem và xác nhận hợp đồng trước khi thanh toán kỳ đầu để kích hoạt dịch vụ.</p>
      </section>
    </main>
    <footer className="landing-footer"><span>LogiStorage · Kho SGU</span></footer>
  </div>;
}
