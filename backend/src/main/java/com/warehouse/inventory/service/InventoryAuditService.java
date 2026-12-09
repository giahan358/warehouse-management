package com.warehouse.inventory.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.inventory.dto.AuditStatusRequest;
import com.warehouse.inventory.dto.CountInventoryAuditItemRequest;
import com.warehouse.inventory.dto.CreateInventoryAuditRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryAuditService {
    private final JdbcTemplate jdbc;
    private final InventoryMovementRecorder movements;
    public InventoryAuditService(JdbcTemplate jdbc, InventoryMovementRecorder movements){this.jdbc=jdbc;this.movements=movements;}

    @Transactional(readOnly=true)
    public PageResponse<Map<String,Object>> list(String status,Long zoneId,String keyword,int page,int size){
        pageCheck(page,size);
        Long count=jdbc.queryForObject("SELECT COUNT(*) FROM inventory_audits a WHERE (? IS NULL OR a.status=?) AND (? IS NULL OR a.zone_id=?) AND (? IS NULL OR LOWER(a.name) LIKE CONCAT('%',?,'%') OR LOWER(a.audit_code) LIKE CONCAT('%',?,'%'))",Long.class,status,status,zoneId,zoneId,keyword,keyword,keyword);
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT a.*,u.full_name AS created_by_name FROM inventory_audits a LEFT JOIN users u ON u.id=a.created_by WHERE (? IS NULL OR a.status=?) AND (? IS NULL OR a.zone_id=?) AND (? IS NULL OR LOWER(a.name) LIKE CONCAT('%',?,'%') OR LOWER(a.audit_code) LIKE CONCAT('%',?,'%')) ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",status,status,zoneId,zoneId,keyword,keyword,keyword,size,page*size);
        int total=count==null?0:count.intValue();return new PageResponse<>(rows,page,size,total,(int)Math.ceil((double)total/size));
    }

    @Transactional
    public Map<String,Object> create(CreateInventoryAuditRequest req,Long actor){
        if("ZONE".equals(req.scope())&&req.zoneId()==null)throw invalid("Cần chọn zone cho phạm vi kiểm kê ZONE");
        if("PRODUCTS".equals(req.scope())&&(req.productIds()==null||req.productIds().isEmpty()))throw invalid("Cần chọn ít nhất một SKU");
        String code="KK-"+java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"))+"-"+java.util.UUID.randomUUID().toString().substring(0,6).toUpperCase();
        jdbc.update("INSERT INTO inventory_audits(audit_code,name,scope,zone_id,status,created_by) VALUES(?,?,?,?,'DRAFT',?)",code,req.name().trim(),req.scope(),req.zoneId(),actor);
        Long id=jdbc.queryForObject("SELECT id FROM inventory_audits WHERE audit_code=?",Long.class,code);
        String sql="SELECT i.id,i.product_id,i.quantity FROM inventory i WHERE (? IS NULL OR i.zone_id=?) AND (?=0 OR i.product_id IN ("+(req.productIds()==null||req.productIds().isEmpty()?"NULL":String.join(",",req.productIds().stream().map(v->"?").toList()))+")) ORDER BY i.id";
        java.util.ArrayList<Object> args=new java.util.ArrayList<>(java.util.Arrays.asList(req.zoneId(),req.zoneId(),req.productIds()==null||req.productIds().isEmpty()?0:1));
        if(req.productIds()!=null&&!req.productIds().isEmpty())args.addAll(req.productIds());
        List<Map<String,Object>> inventory=jdbc.queryForList(sql,args.toArray());
        for(Map<String,Object> row:inventory) jdbc.update("INSERT INTO inventory_audit_items(audit_id,inventory_id,product_id,system_quantity) VALUES(?,?,?,?)",id,row.get("id"),row.get("product_id"),row.get("quantity"));
        return get(id);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> get(Long id){
        List<Map<String,Object>> head=jdbc.queryForList("SELECT a.*,u.full_name AS created_by_name FROM inventory_audits a LEFT JOIN users u ON u.id=a.created_by WHERE a.id=?",id);
        if(head.isEmpty())throw missing();
        List<Map<String,Object>> items=jdbc.queryForList("SELECT ai.id AS itemId,ai.inventory_id AS inventoryId,ai.product_id AS productId,p.sku,p.name AS productName,ai.system_quantity AS systemQuantity,ai.counted_quantity AS countedQuantity,ai.variance,ai.note,ai.counted_at AS countedAt FROM inventory_audit_items ai JOIN products p ON p.id=ai.product_id WHERE ai.audit_id=? ORDER BY p.sku",id);
        Map<String,Object> result=new java.util.LinkedHashMap<>(head.get(0));result.put("items",items);return result;
    }

    @Transactional
    public Map<String,Object> start(Long id,Long assignee){
        Map<String,Object> audit=lock(id);requireStatus(audit,"DRAFT");
        jdbc.update("UPDATE inventory_audits SET status='COUNTING',assigned_to=?,started_at=? WHERE id=?",assignee,LocalDateTime.now(),id);return get(id);
    }

    @Transactional
    public Map<String,Object> count(Long id,Long itemId,CountInventoryAuditItemRequest req,Long actor){
        Map<String,Object> audit=lock(id);requireStatus(audit,"COUNTING");
        int changed=jdbc.update("UPDATE inventory_audit_items SET counted_quantity=?,variance=?-system_quantity,note=?,counted_by=?,counted_at=? WHERE id=? AND audit_id=?",req.countedQuantity(),req.countedQuantity(),req.note(),actor,LocalDateTime.now(),itemId,id);
        if(changed==0)throw new BusinessException(HttpStatus.NOT_FOUND,"AUDIT_ITEM_NOT_FOUND","Không tìm thấy dòng kiểm kê");
        return get(id);
    }

    @Transactional
    public Map<String,Object> confirm(Long id,AuditStatusRequest req,Long actor){
        Map<String,Object> audit=lock(id);requireStatus(audit,"COUNTING");
        List<Map<String,Object>> items=jdbc.queryForList("SELECT ai.*,i.customer_id,i.quantity AS current_quantity,i.allocated_quantity,i.location_code FROM inventory_audit_items ai JOIN inventory i ON i.id=ai.inventory_id WHERE ai.audit_id=? FOR UPDATE",id);
        if(items.isEmpty()||items.stream().anyMatch(row->row.get("counted_quantity")==null))throw new BusinessException(HttpStatus.CONFLICT,"AUDIT_NOT_FULLY_COUNTED","Cần đếm đủ tất cả SKU trước khi xác nhận");
        for(Map<String,Object> item:items){
            BigDecimal before=(BigDecimal)item.get("current_quantity"),counted=(BigDecimal)item.get("counted_quantity"),allocated=(BigDecimal)item.get("allocated_quantity");
            if(counted.compareTo(allocated)<0)throw new BusinessException(HttpStatus.CONFLICT,"AUDIT_BELOW_ALLOCATED","Tồn kiểm kê không thể thấp hơn lượng đã phân bổ");
            BigDecimal delta=counted.subtract(before);if(delta.signum()!=0){
                jdbc.update("UPDATE inventory SET quantity=?,updated_at=? WHERE id=?",counted,LocalDateTime.now(),item.get("inventory_id"));
                movements.record(((Number)item.get("customer_id")).longValue(),((Number)item.get("product_id")).longValue(),((Number)item.get("inventory_id")).longValue(),"AUDIT_ADJUSTMENT",delta,before,counted,(String)item.get("location_code"),(String)item.get("location_code"),"INVENTORY_AUDIT",id,actor,req==null?null:req.note());
            }
        }
        jdbc.update("UPDATE inventory_audit_items SET variance=counted_quantity-system_quantity WHERE audit_id=?",id);
        jdbc.update("UPDATE inventory_audits SET status='CONFIRMED',confirmed_by=?,confirmed_at=?,note=COALESCE(?,note) WHERE id=?",actor,LocalDateTime.now(),req==null?null:req.note(),id);
        return get(id);
    }

    @Transactional
    public Map<String,Object> cancel(Long id,AuditStatusRequest req,Long actor){
        Map<String,Object> audit=lock(id);String status=(String)audit.get("status");if(!List.of("DRAFT","COUNTING").contains(status))throw invalid("Chỉ hủy được phiếu DRAFT hoặc COUNTING");
        jdbc.update("UPDATE inventory_audits SET status='CANCELLED',cancel_reason=?,cancelled_by=? WHERE id=?",req==null?null:req.reason(),actor,id);return get(id);
    }

    private Map<String,Object> lock(Long id){List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM inventory_audits WHERE id=? FOR UPDATE",id);if(rows.isEmpty())throw missing();return rows.get(0);}
    private void requireStatus(Map<String,Object> audit,String expected){if(!expected.equals(audit.get("status")))throw invalid("Trạng thái phiếu không cho phép thao tác này");}
    private void pageCheck(int p,int s){if(p<0||s<1||s>100)throw invalid("page >= 0, size từ 1 đến 100");}
    private BusinessException invalid(String m){return new BusinessException(HttpStatus.CONFLICT,"INVALID_AUDIT_REQUEST",m);}
    private BusinessException missing(){return new BusinessException(HttpStatus.NOT_FOUND,"AUDIT_NOT_FOUND","Không tìm thấy phiếu kiểm kê");}
}
