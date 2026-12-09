package com.warehouse.inbound.service;

import tools.jackson.databind.ObjectMapper;
import com.warehouse.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InboundReceiptDraftService {
    private final JdbcTemplate jdbc; private final ObjectMapper mapper;
    public InboundReceiptDraftService(JdbcTemplate jdbc,ObjectMapper mapper){this.jdbc=jdbc;this.mapper=mapper;}
    @Transactional(readOnly=true) public List<Map<String,Object>> list(String email,String role){Long user=userId(email);if("CUSTOMER".equals(role)){Long customer=customerId(user);return jdbc.queryForList("SELECT d.id,d.customer_id,d.status,d.payload_json,d.created_at,d.updated_at FROM inbound_receipt_drafts d WHERE d.created_by=? AND d.status='DRAFT' ORDER BY d.created_at DESC,d.id DESC",user);}return jdbc.queryForList("SELECT d.id,d.customer_id,d.status,d.payload_json,d.created_at,d.updated_at FROM inbound_receipt_drafts d WHERE d.created_by=? AND d.status='DRAFT' ORDER BY d.created_at DESC,d.id DESC",user);}
    @Transactional public Map<String,Object> create(String email,String role,Map<String,Object> payload){Long user=userId(email);Long customer=resolveCustomer(user,role,payload.get("customerId"));return insert(user,customer,payload);}
    @Transactional public Map<String,Object> update(Long id,String email,String role,Map<String,Object> payload){Map<String,Object> old=own(id,email,role,true);Long customer=((Number)old.get("customer_id")).longValue();if("ADMIN".equals(role)&&payload.get("customerId")!=null)customer=resolveCustomer(userId(email),role,payload.get("customerId"));jdbc.update("UPDATE inbound_receipt_drafts SET customer_id=?,payload_json=? WHERE id=?",customer,json(payload),id);return get(id,email,role);}
    @Transactional(readOnly=true) public Map<String,Object> get(Long id,String email,String role){return own(id,email,role,true);}
    @Transactional public void delete(Long id,String email,String role){own(id,email,role,true);jdbc.update("DELETE FROM inbound_receipt_drafts WHERE id=?",id);}
    @Transactional public void submitted(Long id,String email,String role,Long receiptId){own(id,email,role,true);jdbc.update("UPDATE inbound_receipt_drafts SET status='SUBMITTED',submitted_receipt_id=? WHERE id=?",receiptId,id);}
    private Map<String,Object> insert(Long user,Long customer,Map<String,Object> payload){jdbc.update("INSERT INTO inbound_receipt_drafts(created_by,customer_id,payload_json) VALUES(?,?,?)",user,customer,json(payload));Long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);return getById(id);}
    private Map<String,Object> own(Long id,String email,String role,boolean draftOnly){Long user=userId(email);List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM inbound_receipt_drafts WHERE id=? AND created_by=?"+(draftOnly?" AND status='DRAFT'":""),id,user);if(rows.isEmpty())throw new BusinessException(HttpStatus.NOT_FOUND,"INBOUND_DRAFT_NOT_FOUND","Không tìm thấy bản nháp");Map<String,Object> row=rows.get(0);if("CUSTOMER".equals(role)&&!customerId(user).equals(((Number)row.get("customer_id")).longValue()))throw new BusinessException(HttpStatus.FORBIDDEN,"DRAFT_ACCESS_DENIED","Bản nháp không thuộc doanh nghiệp của bạn");return row;}
    private Map<String,Object> getById(Long id){List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM inbound_receipt_drafts WHERE id=?",id);return rows.get(0);}
    private Long resolveCustomer(Long user,String role,Object requested){if("CUSTOMER".equals(role))return customerId(user);if(requested==null)throw new BusinessException(HttpStatus.BAD_REQUEST,"CUSTOMER_REQUIRED","Cần chọn khách hàng cho phiếu nháp");return ((Number)requested).longValue();}
    private Long userId(String email){List<Map<String,Object>> rows=jdbc.queryForList("SELECT id FROM users WHERE LOWER(email)=LOWER(?)",email);if(rows.isEmpty())throw new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHENTICATED","Tài khoản không còn tồn tại");return ((Number)rows.get(0).get("id")).longValue();}
    private Long customerId(Long user){List<Map<String,Object>> rows=jdbc.queryForList("SELECT id FROM customers WHERE user_id=?",user);if(rows.isEmpty())throw new BusinessException(HttpStatus.NOT_FOUND,"CUSTOMER_PROFILE_NOT_FOUND","Tài khoản chưa có hồ sơ khách hàng");return ((Number)rows.get(0).get("id")).longValue();}
    private String json(Map<String,Object> value){try{return mapper.writeValueAsString(value);}catch(Exception e){throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_DRAFT","Không thể lưu dữ liệu bản nháp");}}
}
