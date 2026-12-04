package com.warehouse.customer.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.enums.ServicePackage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerWorkflowService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    public CustomerWorkflowService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional(readOnly=true) public List<Map<String,Object>> contracts(Long customerId,String status){existsCustomer(customerId);return jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND (? IS NULL OR status=?) ORDER BY start_date DESC,id DESC",customerId,status,status);}
    @Transactional(readOnly=true) public Map<String,Object> contract(Long customerId,Long contractId){existsCustomer(customerId);List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND id=?",customerId,contractId);if(rows.isEmpty())throw missing();return rows.get(0);}
    @Transactional public Map<String,Object> createContract(Long customerId,Map<String,Object> req,String email){
        existsCustomer(customerId);
        jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE",Long.class,customerId);
        Integer count=jdbc.queryForObject("SELECT COUNT(*) FROM customer_contracts WHERE customer_id=? AND end_date>=?",Integer.class,customerId,LocalDate.now(BUSINESS_ZONE));
        if(count!=null&&count>0)throw bad("Khách hàng đã có hợp đồng; sử dụng chức năng gia hạn trong tháng cuối");
        Object requestedPackage=req.get("servicePackage");
        String packageValue=requestedPackage==null
                ? jdbc.queryForObject("SELECT service_package FROM customers WHERE id=?",String.class,customerId)
                : requestedPackage.toString();
        ServicePackage plan=parsePackage(packageValue);
        return insertContract(customerId,Map.of("servicePackage",plan.name()),null,email);
    }
    @Transactional public Map<String,Object> renew(Long customerId,Long contractId,Map<String,Object> req,String email){
        jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE",Long.class,customerId);
        Map<String,Object> old=contract(customerId,contractId);
        Integer successors=jdbc.queryForObject("SELECT COUNT(*) FROM customer_contracts WHERE previous_contract_id=?",Integer.class,contractId);
        if(successors!=null&&successors>0)throw bad("Hợp đồng đã được gia hạn cho kỳ tiếp theo");
        if(!"ACTIVE".equalsIgnoreCase(String.valueOf(old.get("status"))))
            throw new BusinessException(HttpStatus.CONFLICT,"CONTRACT_NOT_ACTIVE","Chỉ có thể gia hạn hợp đồng đang hoạt động");
        LocalDate oldStart=asDate(old.get("start_date"));
        LocalDate oldEnd=asDate(old.get("end_date"));
        LocalDate today=LocalDate.now(BUSINESS_ZONE);
        LocalDate renewalWindowStart=oldStart.plusMonths(11);
        if(today.isBefore(renewalWindowStart)||today.isAfter(oldEnd))
            throw new BusinessException(HttpStatus.CONFLICT,"RENEWAL_WINDOW_CLOSED","Chỉ được gia hạn trong tháng cuối của hợp đồng");
        BigDecimal debt=jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN i.total_amount>COALESCE(p.paid_amount,0)
                    THEN i.total_amount-COALESCE(p.paid_amount,0) ELSE 0 END),0)
                FROM invoices i LEFT JOIN (
                    SELECT invoice_id,SUM(amount) AS paid_amount FROM payments WHERE status='SUCCESS' GROUP BY invoice_id
                ) p ON p.invoice_id=i.id
                WHERE i.customer_id=? AND i.status IN ('UNPAID','OVERDUE')
                """,BigDecimal.class,customerId);
        if(debt!=null&&debt.signum()>0)
            throw new BusinessException(HttpStatus.CONFLICT,"OUTSTANDING_INVOICE_BALANCE","Còn hóa đơn chưa thanh toán: "+debt.toPlainString()+" VND");

        ServicePackage oldPlan=parsePackage(String.valueOf(old.get("service_package")));
        ServicePackage newPlan=parsePackage(req.get("servicePackage")==null?oldPlan.name():req.get("servicePackage").toString());
        BigDecimal newCapacity=newPlan.defaultCapacityM3();
        if(newCapacity.compareTo(oldPlan.defaultCapacityM3())<0){
            BigDecimal used=jdbc.queryForObject("""
                    SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i
                    JOIN products p ON p.id=i.product_id WHERE i.customer_id=?
                    """,BigDecimal.class,customerId);
            BigDecimal reserved=jdbc.queryForObject("""
                    SELECT COALESCE(SUM(ri.expected_quantity*p.volume_m3),0) FROM inbound_receipts r
                    JOIN inbound_receipt_items ri ON ri.receipt_id=r.id JOIN products p ON p.id=ri.product_id
                    WHERE r.customer_id=? AND r.status IN ('SCHEDULED','RECEIVING')
                    """,BigDecimal.class,customerId);
            if(nvl(used).add(nvl(reserved)).compareTo(newCapacity)>0)
                throw new BusinessException(HttpStatus.CONFLICT,"CAPACITY_EXCEEDED","Tồn kho hiện tại và lượng đã giữ chỗ vượt dung tích của gói mới");
        }
        LocalDate start=oldEnd.plusDays(1);
        LocalDate end=start.plusMonths(12).minusDays(1);
        Map<String,Object> body=new java.util.HashMap<>();
        body.put("servicePackage",newPlan.name());
        body.put("capacityM3",newCapacity);
        body.put("startDate",start.toString());
        body.put("endDate",end.toString());
        if(newPlan==oldPlan)body.put("tariffId",old.get("tariff_id"));
        return insertContract(customerId,body,contractId,email);
    }
    private Map<String,Object> insertContract(Long customerId,Map<String,Object> r,Long previous,String email){
        ServicePackage plan=parsePackage(String.valueOf(r.getOrDefault("servicePackage","STANDARD")));
        BigDecimal capacity=plan.defaultCapacityM3();
        LocalDate start=r.get("startDate")==null?LocalDate.now(BUSINESS_ZONE):LocalDate.parse(r.get("startDate").toString());
        LocalDate end=r.get("endDate")==null?start.plusMonths(12).minusDays(1):LocalDate.parse(r.get("endDate").toString());
        if(!end.equals(start.plusMonths(12).minusDays(1)))throw bad("Hợp đồng phải có thời hạn cố định 12 tháng");
        String code="HD-"+customerId+"-"+LocalDate.now(BUSINESS_ZONE).toString().replace("-","")+"-"+UUID.randomUUID().toString().substring(0,6).toUpperCase();
        Object tariff=r.get("tariffId");
        jdbc.update("INSERT INTO customer_contracts(customer_id,contract_code,previous_contract_id,service_package,capacity_m3,tariff_id,start_date,end_date,status,signed_at,created_by,note) VALUES(?,?,?,?,?,?,?,?,'ACTIVE',?,(SELECT id FROM users WHERE LOWER(email)=LOWER(?)),?)",customerId,code,previous,plan.name(),capacity,tariff,start,end,LocalDateTime.now(BUSINESS_ZONE),email,r.get("note"));
        if(!start.isAfter(LocalDate.now(BUSINESS_ZONE)))
            jdbc.update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?",plan.name(),capacity,customerId);
        Long id=jdbc.queryForObject("SELECT id FROM customer_contracts WHERE contract_code=?",Long.class,code);
        return contract(customerId,id);
    }
    private ServicePackage parsePackage(String value){
        try{return ServicePackage.valueOf(value.toUpperCase(java.util.Locale.ROOT));}
        catch(IllegalArgumentException|NullPointerException e){throw bad("Gói dịch vụ chỉ gồm STANDARD, PRO hoặc ENTERPRISE");}
    }
    private BigDecimal nvl(BigDecimal value){return value==null?BigDecimal.ZERO:value;}
    @Transactional(readOnly=true) public List<Map<String,Object>> contacts(Long customerId){existsCustomer(customerId);return jdbc.queryForList("SELECT * FROM customer_authorized_contacts WHERE customer_id=? ORDER BY status,full_name",customerId);}
    @Transactional public Map<String,Object> createContact(Long customerId,Map<String,Object> r,String email){existsCustomer(customerId);jdbc.update("INSERT INTO customer_authorized_contacts(customer_id,full_name,phone,title,permission_type,created_by) VALUES(?,?,?,?,?,(SELECT id FROM users WHERE LOWER(email)=LOWER(?)))",customerId,r.get("fullName"),r.get("phone"),r.get("title"),r.get("permissionType"),email);Long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);return contact(customerId,id);}
    @Transactional public Map<String,Object> updateContact(Long customerId,Long id,Map<String,Object> r){contact(customerId,id);jdbc.update("UPDATE customer_authorized_contacts SET full_name=?,phone=?,title=?,permission_type=? WHERE customer_id=? AND id=?",r.get("fullName"),r.get("phone"),r.get("title"),r.get("permissionType"),customerId,id);return contact(customerId,id);}
    @Transactional public Map<String,Object> contactStatus(Long customerId,Long id,String status){contact(customerId,id);if(!List.of("ACTIVE","INACTIVE").contains(status))throw bad("status chỉ nhận ACTIVE hoặc INACTIVE");jdbc.update("UPDATE customer_authorized_contacts SET status=? WHERE customer_id=? AND id=?",status,customerId,id);return contact(customerId,id);}
    private Map<String,Object> contact(Long customerId,Long id){List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM customer_authorized_contacts WHERE customer_id=? AND id=?",customerId,id);if(rows.isEmpty())throw missing();return rows.get(0);}
    private LocalDate asDate(Object value){if(value instanceof LocalDate d)return d;if(value instanceof java.sql.Date d)return d.toLocalDate();return LocalDate.parse(value.toString());}
    private void existsCustomer(Long id){if(jdbc.queryForObject("SELECT COUNT(*) FROM customers WHERE id=?",Integer.class,id)==0)throw missing();}
    private BusinessException missing(){return new BusinessException(HttpStatus.NOT_FOUND,"CUSTOMER_WORKFLOW_NOT_FOUND","Không tìm thấy khách hàng hoặc hồ sơ liên quan");}
    private BusinessException bad(String m){return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_CUSTOMER_WORKFLOW",m);}
}
