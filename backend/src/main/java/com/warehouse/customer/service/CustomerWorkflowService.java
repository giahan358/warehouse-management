package com.warehouse.customer.service;

import com.warehouse.common.exception.BusinessException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerWorkflowService {
    private final JdbcTemplate jdbc;
    public CustomerWorkflowService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional(readOnly=true) public List<Map<String,Object>> contracts(Long customerId,String status){existsCustomer(customerId);return jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND (? IS NULL OR status=?) ORDER BY start_date DESC,id DESC",customerId,status,status);}
    @Transactional(readOnly=true) public Map<String,Object> contract(Long customerId,Long contractId){existsCustomer(customerId);List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM customer_contracts WHERE customer_id=? AND id=?",customerId,contractId);if(rows.isEmpty())throw missing();return rows.get(0);}
    @Transactional public Map<String,Object> createContract(Long customerId,Map<String,Object> req,String email){existsCustomer(customerId);return insertContract(customerId,req,null,email);}
    @Transactional public Map<String,Object> renew(Long customerId,Long contractId,Map<String,Object> req,String email){Map<String,Object> old=contract(customerId,contractId);LocalDate nextDay=asDate(old.get("end_date")).plusDays(1);LocalDate start=req.get("startDate")==null?(nextDay.isBefore(LocalDate.now())?LocalDate.now():nextDay):LocalDate.parse(req.get("startDate").toString());int months=req.get("months")==null?12:Integer.parseInt(req.get("months").toString());LocalDate end=req.get("endDate")==null?start.plusMonths(months):LocalDate.parse(req.get("endDate").toString());jdbc.update("UPDATE customer_contracts SET status='RENEWED' WHERE id=?",contractId);Map<String,Object> body=new java.util.HashMap<>(req);body.putIfAbsent("servicePackage",old.get("service_package"));body.putIfAbsent("capacityM3",old.get("capacity_m3"));body.putIfAbsent("tariffId",old.get("tariff_id"));body.put("startDate",start.toString());body.put("endDate",end.toString());return insertContract(customerId,body,contractId,email);}
    private Map<String,Object> insertContract(Long customerId,Map<String,Object> r,Long previous,String email){String plan=String.valueOf(r.getOrDefault("servicePackage","STANDARD"));Object cap=r.get("capacityM3");if(cap==null)throw bad("Thiếu capacityM3");LocalDate start=LocalDate.parse(String.valueOf(r.getOrDefault("startDate",LocalDate.now().toString())));LocalDate end=LocalDate.parse(String.valueOf(r.getOrDefault("endDate",start.plusYears(1).toString())));if(end.isBefore(start))throw bad("endDate không được trước startDate");String code="HD-"+customerId+"-"+LocalDate.now().toString().replace("-","")+"-"+UUID.randomUUID().toString().substring(0,6).toUpperCase();Object tariff=r.get("tariffId");jdbc.update("INSERT INTO customer_contracts(customer_id,contract_code,previous_contract_id,service_package,capacity_m3,tariff_id,start_date,end_date,status,signed_at,created_by,note) VALUES(?,?,?,?,?,?,?,?,'ACTIVE',?,(SELECT id FROM users WHERE LOWER(email)=LOWER(?)),?)",customerId,code,previous,plan,cap,tariff,start,end,LocalDateTime.now(),email,r.get("note"));jdbc.update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?",plan,cap,customerId);Long id=jdbc.queryForObject("SELECT id FROM customer_contracts WHERE contract_code=?",Long.class,code);return contract(customerId,id);}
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
