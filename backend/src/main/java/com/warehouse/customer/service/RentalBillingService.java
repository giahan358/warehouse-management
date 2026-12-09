package com.warehouse.customer.service;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** New rentals are prepaid. Legacy contracts/invoices keep their historical dates and prices. */
@Service
public class RentalBillingService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal VAT = new BigDecimal("8.00"); // Demo configuration, not a tax determination.
    private final JdbcTemplate jdbc;
    public RentalBillingService(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private LocalDate today() { return LocalDate.now(ZONE); }

    @Transactional
    public void start(Customer customer) {
        start(customer, null, today());
    }

    public void start(Customer customer, Long previousId, LocalDate start) {
        start(customer.getId(),customer.getUserId(),customer.getServicePackage(),customer.getCapacityM3(),previousId,start);
    }

    public void start(Long customerId,Long userId,ServicePackage plan,BigDecimal capacity,Long previousId,LocalDate start) {
        LocalDate end = start.plusMonths(12).minusDays(1);
        new ContractCapacityGuard(jdbc).ensureAvailable(capacity, start, end, null);
        BigDecimal fee = monthlyFee(plan);
        String code = "HD-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO customer_contracts(customer_id,contract_code,service_package,capacity_m3,start_date,end_date,
                    status,created_by,billing_mode,rental_monthly_fee,rental_vat_rate,reservation_expires_at)
                VALUES(?,?,?,?,?,?,'PENDING_PAYMENT',?,'PREPAID',?,?,?)
                """, customerId, code, plan.name(), capacity, start, end,
                userId, fee, VAT, LocalDateTime.now(ZONE).plusHours(24));
        Long contractId = jdbc.queryForObject("SELECT id FROM customer_contracts WHERE contract_code=?", Long.class, code);
        if (previousId != null) jdbc.update("UPDATE customer_contracts SET previous_contract_id=? WHERE id=?",previousId,contractId);
        insertInvoice(contractId, customerId, 0, start, cycleEnd(start,0), fee, VAT);
    }

    public static BigDecimal monthlyFee(ServicePackage plan) {
        return plan.defaultCapacityM3().multiply(new BigDecimal("50000")).setScale(2);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> mine(String email) {
        var rows = jdbc.queryForList("""
                SELECT ct.*,c.business_name FROM customer_contracts ct JOIN customers c ON c.id=ct.customer_id
                JOIN users u ON u.id=c.user_id WHERE LOWER(u.email)=LOWER(?) ORDER BY ct.id DESC LIMIT 1
                """, email);
        if (rows.isEmpty()) return Map.of("status", "NO_CONTRACT");
        var result = new java.util.HashMap<>(rows.getFirst());
        result.put("operational", operational(((Number)result.get("customer_id")).longValue()));
        return result;
    }

    @Transactional
    public void accept(String email) {
        Long customerId = owner(email);
        var rows = jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND billing_mode='PREPAID' ORDER BY id DESC LIMIT 1 FOR UPDATE", customerId);
        if (rows.isEmpty()) throw bad("Không tìm thấy hợp đồng mới cần xác nhận");
        var contract = rows.getFirst();
        if (!"PENDING_PAYMENT".equals(contract.get("status"))) throw bad("Hợp đồng không còn ở trạng thái chờ thanh toán");
        jdbc.update("UPDATE customer_contracts SET signed_at=? WHERE id=?", LocalDateTime.now(ZONE), contract.get("id"));
    }

    public boolean operational(Long customerId) {
        Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM customer_contracts WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?",Integer.class,customerId,today(),today());
        if (active != null && active > 0) return true;
        // Old accounts remain usable, but a cancelled legacy row must not bypass a new unpaid rental.
        Integer prepaid=jdbc.queryForObject("SELECT COUNT(*) FROM customer_contracts WHERE customer_id=? AND billing_mode='PREPAID'",Integer.class,customerId);
        return prepaid == null || prepaid == 0;
    }

    public void ensureOperational(Long customerId) {
        if (!operational(customerId)) throw new BusinessException(HttpStatus.CONFLICT, "CONTRACT_PAYMENT_REQUIRED",
                "Vui lòng xác nhận hợp đồng và thanh toán tiền thuê kỳ đầu để đăng ký nhập kho.");
    }

    @Transactional
    public void ensurePayable(Long invoiceId) {
        var rows = jdbc.queryForList("""
                SELECT c.* FROM customer_contracts c JOIN invoices i ON i.rental_contract_id=c.id WHERE i.id=? FOR UPDATE
                """, invoiceId);
        if (rows.isEmpty()) return;
        var c = rows.getFirst();
        if ("PENDING_PAYMENT".equals(c.get("status"))) {
            if (c.get("signed_at") == null) throw bad("Vui lòng đọc và xác nhận hợp đồng trước khi thanh toán");
            var expiry = timestamp(c.get("reservation_expires_at"));
            if (expiry == null || !expiry.isAfter(LocalDateTime.now(ZONE)))
                throw bad("Thời gian giữ chỗ đã hết. Vui lòng yêu cầu lập lại hóa đơn kỳ đầu.");
        } else if (!"ACTIVE".equals(c.get("status"))) throw bad("Hợp đồng không đủ điều kiện thanh toán tự động; vui lòng liên hệ kho");
    }

    @Transactional
    public void paid(Long invoiceId) {
        var rows = jdbc.queryForList("""
                SELECT c.* FROM customer_contracts c JOIN invoices i ON i.rental_contract_id=c.id
                WHERE i.id=? AND i.rental_period_index=0 AND i.status='PAID' FOR UPDATE
                """, invoiceId);
        if (rows.isEmpty() || !"PENDING_PAYMENT".equals(rows.getFirst().get("status"))) return;
        var c = rows.getFirst();
        Long id = ((Number)c.get("id")).longValue();
        LocalDate start=today();
        if(c.get("previous_contract_id") != null) {
            LocalDate reservedStart=ContractCapacityGuard.date(c.get("start_date"));
            if(reservedStart.isAfter(start)) start=reservedStart;
        }
        LocalDate end=start.plusMonths(12).minusDays(1);
        try {
            new ContractCapacityGuard(jdbc).ensureAvailable((BigDecimal)c.get("capacity_m3"),start,end,id);
        } catch (BusinessException unavailable) {
            // A late successful bank payment is recorded, but never oversells warehouse space.
            jdbc.update("UPDATE customer_contracts SET status='PAYMENT_REVIEW' WHERE id=?",id);
            return;
        }
        jdbc.update("UPDATE customer_contracts SET status='ACTIVE',start_date=?,end_date=?,activated_at=?,reservation_expires_at=NULL WHERE id=?",
                start,end,LocalDateTime.now(ZONE),id);
        if (!start.isAfter(today())) jdbc.update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?",c.get("service_package"),c.get("capacity_m3"),c.get("customer_id"));
        jdbc.update("UPDATE invoices SET period_start=?,period_end=?,due_date=? WHERE id=?",start,cycleEnd(start,0),start,invoiceId);
    }

    public static LocalDate cycleEnd(LocalDate anchor, int index) {
        return anchor.plusMonths(index+1L).minusDays(1);
    }

    @Transactional
    public Map<String,Object> preview(Long customerId) {
        var c=contract(customerId);
        if (!"PREPAID".equals(c.get("billing_mode"))) {
            var result=legacyPreview(c);
            return withIssueAvailability(customerId,result,((LocalDate)result.get("periodStart")).minusMonths(1));
        }
        int index=nextIndex(c);
        LocalDate anchor=ContractCapacityGuard.date(c.get("start_date"));
        var result=new java.util.HashMap<String,Object>();
        result.put("contractId",c.get("id")); result.put("index",index);
        result.put("periodStart",anchor.plusMonths(index)); result.put("periodEnd",cycleEnd(anchor,index));
        result.put("monthlyFee",c.get("rental_monthly_fee")); result.put("vatRate",c.get("rental_vat_rate"));
        result.put("servicePackage",c.get("service_package")); result.put("capacityM3",c.get("capacity_m3"));
        return withIssueAvailability(customerId,result,anchor.plusMonths(Math.max(0,index-1)));
    }

    @Transactional
    public Long issueNext(Long customerId) {
        return issueNext(customerId,null);
    }

    @Transactional
    public Long issueNext(Long customerId, LocalDate expectedStart) {
        jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE", Long.class, customerId);
        var c=contract(customerId);
        if (!"PREPAID".equals(c.get("billing_mode"))) {
            var p=legacyPreview(c);
            if(expectedStart!=null && !expectedStart.equals(p.get("periodStart"))) throw bad("Kỳ thuê đã thay đổi. Vui lòng tải lại trước khi phát hành.");
            ensureIssueAvailable(customerId,(LocalDate)p.get("periodStart"),(LocalDate)p.get("periodEnd"),
                    ((LocalDate)p.get("periodStart")).minusMonths(1));
            return insertInvoice(null,customerId,0,(LocalDate)p.get("periodStart"),(LocalDate)p.get("periodEnd"),
                    (BigDecimal)p.get("monthlyFee"),VAT);
        }
        int index=nextIndex(c);
        LocalDate start=ContractCapacityGuard.date(c.get("start_date")).plusMonths(index);
        if(expectedStart!=null && !expectedStart.equals(start)) throw bad("Kỳ thuê đã được phát hành. Vui lòng tải lại danh sách.");
        LocalDate anchor=ContractCapacityGuard.date(c.get("start_date"));
        ensureIssueAvailable(customerId,start,cycleEnd(anchor,index),anchor.plusMonths(Math.max(0,index-1)));
        return insertInvoice(((Number)c.get("id")).longValue(),customerId,index,start,cycleEnd(ContractCapacityGuard.date(c.get("start_date")),index),
                (BigDecimal)c.get("rental_monthly_fee"),(BigDecimal)c.get("rental_vat_rate"));
    }

    private Map<String,Object> withIssueAvailability(Long customerId,Map<String,Object> period,LocalDate issueFrom) {
        var result=new java.util.HashMap<String,Object>(period);
        String notice=issueNotice(customerId,(LocalDate)period.get("periodStart"),(LocalDate)period.get("periodEnd"),issueFrom);
        result.put("canIssue",notice==null);
        result.put("issueFrom",issueFrom);
        if(notice!=null) result.put("issueMessage",notice);
        return result;
    }

    private void ensureIssueAvailable(Long customerId,LocalDate start,LocalDate end,LocalDate issueFrom) {
        String notice=issueNotice(customerId,start,end,issueFrom);
        if(notice!=null) throw new BusinessException(HttpStatus.CONFLICT,"RENTAL_INVOICE_UNAVAILABLE",notice);
    }

    private String issueNotice(Long customerId,LocalDate start,LocalDate end,LocalDate issueFrom) {
        // issueNext holds the customer row lock, shared with the older invoice API.
        // This check covers every non-cancelled invoice, not only rental period indices.
        Integer existing=jdbc.queryForObject("""
                SELECT COUNT(*) FROM invoices WHERE customer_id=? AND status<>'CANCELLED'
                  AND period_start<=? AND period_end>=?
                """,Integer.class,customerId,end,start);
        if(existing!=null && existing>0) return "Đã có hóa đơn cho kỳ thuê này. Không thể phát hành trùng kỳ.";
        if(today().isBefore(issueFrom)) return "Chưa đến thời gian phát hành kỳ thuê này. Chỉ lập trước tối đa một kỳ kế tiếp; có thể phát hành từ ngày "+issueFrom+".";

        // nextIndex() moves to the next rental period as soon as one invoice is issued.
        // Without this month-level guard, repeatedly opening the form would allow
        // issuing periods 1, 2, 3... back-to-back on the same day.
        LocalDate currentMonth=today().withDayOfMonth(1);
        LocalDateTime monthStart=currentMonth.atStartOfDay();
        LocalDateTime nextMonthStart=currentMonth.plusMonths(1).atStartOfDay();
        Integer issuedThisMonth=jdbc.queryForObject("""
                SELECT COUNT(*) FROM invoices
                WHERE customer_id=? AND invoice_code LIKE 'INV-RENT-%' AND status<>'CANCELLED'
                  AND created_at>=? AND created_at<?
                """,Integer.class,customerId,monthStart,nextMonthStart);
        if(issuedThisMonth!=null && issuedThisMonth>0) {
            LocalDate availableFrom=currentMonth.plusMonths(1);
            if(availableFrom.isBefore(issueFrom)) availableFrom=issueFrom;
            return "Doanh nghiệp đã phát hành hóa đơn thuê kho trong tháng này. Mỗi tháng chỉ phát hành một kỳ; có thể phát hành tiếp từ ngày "+availableFrom+".";
        }
        return null;
    }

    @Transactional
    public void reserveAgain(String email) {
        Long customerId=owner(email);
        jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE",Long.class,customerId);
        var rows=jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND billing_mode='PREPAID' ORDER BY id DESC LIMIT 1 FOR UPDATE",customerId);
        if(rows.isEmpty()) throw bad("Không có hợp đồng cần giữ chỗ lại");
        var c=rows.getFirst();
        if(!"EXPIRED".equals(c.get("status"))) throw bad("Hợp đồng chưa hết thời gian giữ chỗ");
        Long id=((Number)c.get("id")).longValue();
        LocalDate start=today(),end=start.plusMonths(12).minusDays(1);
        new ContractCapacityGuard(jdbc).ensureAvailable((BigDecimal)c.get("capacity_m3"),start,end,id);
        jdbc.update("UPDATE customer_contracts SET status='PENDING_PAYMENT',start_date=?,end_date=?,signed_at=NULL,reservation_expires_at=? WHERE id=?",start,end,LocalDateTime.now(ZONE).plusHours(24),id);
        insertInvoice(id,customerId,0,start,cycleEnd(start,0),(BigDecimal)c.get("rental_monthly_fee"),(BigDecimal)c.get("rental_vat_rate"));
    }

    private Map<String,Object> contract(Long customerId) {
        var rows=jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND status='ACTIVE' AND end_date>=? ORDER BY start_date DESC,id DESC LIMIT 1 FOR UPDATE",customerId,today());
        if(rows.isEmpty()) throw bad("Khách hàng chưa có hợp đồng trả trước đang hoạt động");
        return rows.getFirst();
    }

    private int nextIndex(Map<String,Object> contract) {
        Integer index=jdbc.queryForObject("SELECT COALESCE(MAX(rental_period_index),-1)+1 FROM invoices WHERE rental_contract_id=? AND status<>'CANCELLED'",Integer.class,contract.get("id"));
        int next=index==null?0:index;
        if(next>=12) throw bad("Đã lập đủ 12 kỳ; cần gia hạn hợp đồng");
        // Do not issue a second overlapping contract invoice via the old monthly form.
        return next;
    }

    private Map<String,Object> legacyPreview(Map<String,Object> c) {
        var existing=jdbc.queryForList("SELECT MAX(period_end) AS last_end FROM invoices WHERE customer_id=? AND status<>'CANCELLED'",c.get("customer_id"));
        Object last=existing.isEmpty()?null:existing.getFirst().get("last_end");
        LocalDate start=last==null?today().withDayOfMonth(1):ContractCapacityGuard.date(last).plusDays(1);
        LocalDate end=start.plusMonths(1).minusDays(1);
        if(end.isAfter(ContractCapacityGuard.date(c.get("end_date")))) throw bad("Kỳ mới vượt thời hạn hợp đồng; vui lòng gia hạn");
        BigDecimal fee=((BigDecimal)c.get("capacity_m3")).multiply(new BigDecimal("50000")).setScale(2);
        return Map.of("contractId",c.get("id"),"periodStart",start,"periodEnd",end,"monthlyFee",fee,"vatRate",VAT,
                "servicePackage",c.get("service_package"),"capacityM3",c.get("capacity_m3"),"billingMode","LEGACY");
    }

    private Long insertInvoice(Long contractId,Long customerId,int index,LocalDate start,LocalDate end,BigDecimal fee,BigDecimal vatRate) {
        String code="INV-RENT-"+UUID.randomUUID().toString().substring(0,20);
        BigDecimal vat=fee.multiply(vatRate).divide(new BigDecimal("100"),2,RoundingMode.HALF_UP);
        jdbc.update("""
                INSERT INTO invoices(invoice_code,customer_id,description,period_start,period_end,due_date,amount,vat_rate,vat_amount,total_amount,status,created_at,rental_contract_id,rental_period_index)
                VALUES(?,?,?,?,?,?,?,?,?,?,'UNPAID',?,?,?)
                """,code,customerId,"Tiền thuê kho kỳ "+(index+1)+" — đã gồm xử lý nhập/xuất tiêu chuẩn",start,end,start,
                fee,vatRate,vat,fee.add(vat),LocalDateTime.now(ZONE),contractId,index);
        Long id=jdbc.queryForObject("SELECT id FROM invoices WHERE invoice_code=?",Long.class,code);
        jdbc.update("INSERT INTO invoice_items(invoice_id,description,quantity,unit,unit_price,line_amount) VALUES(?,?,1,'tháng',?,?)",
                id,"Thuê kho theo gói — gồm xử lý nhập/xuất tiêu chuẩn",fee,fee);
        return id;
    }

    @Transactional
    public void expireHolds() {
        jdbc.queryForObject("SELECT id FROM warehouse_capacity_lock WHERE id=1 FOR UPDATE",Long.class);
        jdbc.update("""
                UPDATE invoices i JOIN customer_contracts c ON c.id=i.rental_contract_id SET i.status='CANCELLED'
                WHERE c.status='PENDING_PAYMENT' AND c.reservation_expires_at<=? AND i.status IN ('UNPAID','OVERDUE')
                """,LocalDateTime.now(ZONE));
        jdbc.update("UPDATE customer_contracts SET status='EXPIRED' WHERE status='PENDING_PAYMENT' AND reservation_expires_at<=?",LocalDateTime.now(ZONE));
    }

    private Long owner(String email) { return jdbc.queryForObject("SELECT c.id FROM customers c JOIN users u ON u.id=c.user_id WHERE LOWER(u.email)=LOWER(?)",Long.class,email); }
    private LocalDateTime timestamp(Object value) { return value instanceof java.sql.Timestamp t?t.toLocalDateTime():value instanceof LocalDateTime t?t:null; }
    private BusinessException bad(String message) { return new BusinessException(HttpStatus.CONFLICT,"RENTAL_STATE_INVALID",message); }
}
