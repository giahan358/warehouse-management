package com.warehouse.notification.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final JdbcTemplate jdbc;
    public NotificationService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional(readOnly=true) public PageResponse<Map<String,Object>> list(String email,boolean unreadOnly,int page,int size){checkPage(page,size);Long user=userId(email);String where=unreadOnly?" AND read_at IS NULL":"";Long total=jdbc.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE recipient_user_id=?"+where,Long.class,user);List<Map<String,Object>> rows=jdbc.queryForList("SELECT * FROM user_notifications WHERE recipient_user_id=?"+where+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",user,size,page*size);int count=total==null?0:total.intValue();return new PageResponse<>(rows,page,size,count,(int)Math.ceil((double)count/size));}
    @Transactional(readOnly=true) public Map<String,Object> unreadCount(String email){Long count=jdbc.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE recipient_user_id=? AND read_at IS NULL",Long.class,userId(email));return Map.of("unreadCount",count==null?0:count);}
    @Transactional public Map<String,Object> markRead(Long id,String email){Long user=userId(email);int updated=jdbc.update("UPDATE user_notifications SET read_at=COALESCE(read_at,?) WHERE id=? AND recipient_user_id=?",LocalDateTime.now(),id,user);if(updated==0)throw new BusinessException(HttpStatus.NOT_FOUND,"NOTIFICATION_NOT_FOUND","Không tìm thấy thông báo");return jdbc.queryForMap("SELECT * FROM user_notifications WHERE id=?",id);}
    @Transactional public int markAllRead(String email){return jdbc.update("UPDATE user_notifications SET read_at=? WHERE recipient_user_id=? AND read_at IS NULL",LocalDateTime.now(),userId(email));}
    @Transactional public void create(Long recipient,String type,String title,String body,String refType,Long refId){jdbc.update("INSERT INTO user_notifications(recipient_user_id,notification_type,title,body,reference_type,reference_id) VALUES(?,?,?,?,?,?)",recipient,type,title,body,refType,refId);}
    @Transactional public void createForCustomer(Long customerId,String type,String title,String body,String refType,Long refId){
        List<Long> recipients=jdbc.query("SELECT user_id FROM customers WHERE id=?",(rs,row)->rs.getLong(1),customerId);
        recipients.forEach(recipient->create(recipient,type,title,body,refType,refId));
    }
    @Transactional public void createForRoles(List<String> roles,String type,String title,String body,String refType,Long refId){
        if(roles==null||roles.isEmpty())return;
        String placeholders=String.join(",",java.util.Collections.nCopies(roles.size(),"?"));
        List<Long> recipients=jdbc.query("SELECT id FROM users WHERE status='ACTIVE' AND role IN ("+placeholders+")",(rs,row)->rs.getLong(1),roles.toArray());
        recipients.forEach(recipient->create(recipient,type,title,body,refType,refId));
    }
    private Long userId(String email){List<Map<String,Object>> rows=jdbc.queryForList("SELECT id FROM users WHERE LOWER(email)=LOWER(?)",email);if(rows.isEmpty())throw new BusinessException(HttpStatus.UNAUTHORIZED,"UNAUTHENTICATED","Tài khoản không còn tồn tại");return ((Number)rows.get(0).get("id")).longValue();}
    private void checkPage(int p,int s){if(p<0||s<1||s>100)throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_PAGE","page >= 0, size từ 1 đến 100");}
}
