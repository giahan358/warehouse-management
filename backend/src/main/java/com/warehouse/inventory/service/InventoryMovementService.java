package com.warehouse.inventory.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.dto.InventoryMovementResponse;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryMovementService {
    private final JdbcTemplate jdbc;
    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    public InventoryMovementService(JdbcTemplate jdbc, UserRepository userRepository, CustomerRepository customerRepository) {
        this.jdbc=jdbc; this.userRepository=userRepository; this.customerRepository=customerRepository;
    }

    @Transactional(readOnly=true)
    public PageResponse<InventoryMovementResponse> get(Long productId,String email,String role,
            LocalDate from,LocalDate to,String type,int page,int size) {
        if(page<0||size<1||size>100) throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_PAGE","page phải >= 0, size từ 1 đến 100");
        Long customerId=null;
        if("CUSTOMER".equals(role)) {
            User user=userRepository.findByEmailIgnoreCase(email).orElseThrow(()->new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHENTICATED","Tài khoản không còn tồn tại"));
            customerId=customerRepository.findByUserId(user.getId()).orElseThrow(()->new BusinessException(HttpStatus.NOT_FOUND,"CUSTOMER_PROFILE_NOT_FOUND","Tài khoản chưa có hồ sơ khách hàng")).getId();
        }
        Long visibleCustomerId=customerId;
        Long total=jdbc.queryForObject("SELECT COUNT(*) FROM inventory_movements m WHERE m.product_id=? AND (? IS NULL OR m.customer_id=?) AND (? IS NULL OR m.occurred_at>=?) AND (? IS NULL OR m.occurred_at<DATE_ADD(?,INTERVAL 1 DAY)) AND (? IS NULL OR m.movement_type=?)",
                Long.class,productId,visibleCustomerId,visibleCustomerId,from,from,to,to,type,type);
        List<InventoryMovementResponse> content=jdbc.query("""
                SELECT m.id,m.product_id,p.sku,p.name,m.movement_type,m.quantity_delta,m.quantity_before,m.quantity_after,
                       m.location_from,m.location_to,m.reference_type,m.reference_id,m.note,m.occurred_at,u.full_name
                FROM inventory_movements m JOIN products p ON p.id=m.product_id
                LEFT JOIN users u ON u.id=m.actor_user_id
                WHERE m.product_id=? AND (? IS NULL OR m.customer_id=?)
                  AND (? IS NULL OR m.occurred_at>=?) AND (? IS NULL OR m.occurred_at<DATE_ADD(?,INTERVAL 1 DAY))
                  AND (? IS NULL OR m.movement_type=?) ORDER BY m.occurred_at DESC,m.id DESC LIMIT ? OFFSET ?
                """,(rs,n)->new InventoryMovementResponse(rs.getLong("id"),rs.getLong("product_id"),rs.getString("sku"),rs.getString("name"),rs.getString("movement_type"),rs.getBigDecimal("quantity_delta"),rs.getBigDecimal("quantity_before"),rs.getBigDecimal("quantity_after"),rs.getString("location_from"),rs.getString("location_to"),rs.getString("reference_type"),(Long)rs.getObject("reference_id"),rs.getString("note"),rs.getTimestamp("occurred_at").toLocalDateTime(),rs.getString("full_name")),productId,visibleCustomerId,visibleCustomerId,from,from,to,to,type,type,size,page*size);
        int totalElements=total==null?0:total.intValue();
        return new PageResponse<>(content,page,size,totalElements,(int)Math.ceil((double)totalElements/size));
    }
}
