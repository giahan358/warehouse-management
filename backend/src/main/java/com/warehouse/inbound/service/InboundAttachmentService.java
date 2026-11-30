package com.warehouse.inbound.service;

import com.warehouse.common.exception.BusinessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class InboundAttachmentService {
    private static final long MAX_BYTES=10L*1024*1024;
    private final JdbcTemplate jdbc; private final Path root;
    public InboundAttachmentService(JdbcTemplate jdbc,@Value("${app.upload.root:./data/uploads}") String root){this.jdbc=jdbc;this.root=Path.of(root).toAbsolutePath().normalize();}
    @Transactional(readOnly=true) public List<Map<String,Object>> list(Long receiptId,Long itemId,String email,String role){ensureAccessibleItem(receiptId,itemId,email,role);return jdbc.queryForList("SELECT id,receipt_item_id AS itemId,original_file_name AS originalFileName,content_type AS contentType,file_size_bytes AS fileSizeBytes,caption,uploaded_by AS uploadedBy,created_at AS createdAt FROM inbound_item_attachments WHERE receipt_item_id=? AND deleted_at IS NULL ORDER BY created_at DESC",itemId);}
    @Transactional public Map<String,Object> upload(Long receiptId,Long itemId,MultipartFile file,String caption,String email){ensureItem(receiptId,itemId);if(file==null||file.isEmpty()||file.getSize()>MAX_BYTES)throw bad("Ảnh phải có dung lượng từ 1 byte đến 10 MB");String type=file.getContentType();if(!List.of("image/jpeg","image/png","image/webp","application/pdf").contains(type))throw bad("Chỉ nhận ảnh JPEG, PNG, WebP hoặc PDF");Long actor=jdbc.queryForObject("SELECT id FROM users WHERE LOWER(email)=LOWER(?)",Long.class,email);String ext=switch(type){case "image/jpeg"->".jpg";case "image/png"->".png";case "image/webp"->".webp";default->".pdf";};String key="inbound/"+receiptId+"/"+UUID.randomUUID()+ext;Path target=root.resolve(key).normalize();if(!target.startsWith(root))throw bad("Đường dẫn file không hợp lệ");try{Files.createDirectories(target.getParent());file.transferTo(target);}catch(IOException e){throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR,"FILE_STORE_FAILED","Không lưu được file đính kèm");}jdbc.update("INSERT INTO inbound_item_attachments(receipt_item_id,original_file_name,storage_key,content_type,file_size_bytes,caption,uploaded_by) VALUES(?,?,?,?,?,?,?)",itemId,file.getOriginalFilename(),key,type,file.getSize(),caption,actor);Long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);return jdbc.queryForMap("SELECT id,receipt_item_id AS itemId,original_file_name AS originalFileName,content_type AS contentType,file_size_bytes AS fileSizeBytes,caption,uploaded_by AS uploadedBy,created_at AS createdAt FROM inbound_item_attachments WHERE id=?",id);}
    @Transactional(readOnly=true) public Resource download(Long receiptId,Long itemId,Long attachmentId,String email,String role){ensureAccessibleItem(receiptId,itemId,email,role);List<Map<String,Object>> rows=jdbc.queryForList("SELECT storage_key FROM inbound_item_attachments WHERE id=? AND receipt_item_id=? AND deleted_at IS NULL",attachmentId,itemId);if(rows.isEmpty())throw missing();Path file=root.resolve((String)rows.get(0).get("storage_key")).normalize();try{Resource resource=new UrlResource(file.toUri());if(!resource.exists()||!resource.isReadable())throw missing();return resource;}catch(IOException e){throw missing();}}
    @Transactional(readOnly=true) public MediaType contentType(Long receiptId,Long itemId,Long attachmentId,String email,String role){ensureAccessibleItem(receiptId,itemId,email,role);String type=jdbc.query("SELECT content_type FROM inbound_item_attachments WHERE id=? AND receipt_item_id=? AND deleted_at IS NULL",rs->rs.next()?rs.getString(1):null,attachmentId,itemId);if(type==null)throw missing();try{return MediaType.parseMediaType(type);}catch(org.springframework.http.InvalidMediaTypeException e){return MediaType.APPLICATION_OCTET_STREAM;}}
    @Transactional public void delete(Long receiptId,Long itemId,Long attachmentId){ensureItem(receiptId,itemId);int count=jdbc.update("UPDATE inbound_item_attachments SET deleted_at=CURRENT_TIMESTAMP WHERE id=? AND receipt_item_id=? AND deleted_at IS NULL",attachmentId,itemId);if(count==0)throw missing();}
    private void ensureItem(Long receiptId,Long itemId){Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM inbound_receipt_items WHERE id=? AND receipt_id=?",Integer.class,itemId,receiptId);if(n==null||n==0)throw new BusinessException(HttpStatus.NOT_FOUND,"INBOUND_ITEM_NOT_FOUND","Không tìm thấy dòng phiếu nhập");}
    private void ensureAccessibleItem(Long receiptId,Long itemId,String email,String role){ensureItem(receiptId,itemId);if("CUSTOMER".equals(role)){Integer owned=jdbc.queryForObject("SELECT COUNT(*) FROM inbound_receipt_items i JOIN inbound_receipts r ON r.id=i.receipt_id JOIN customers c ON c.id=r.customer_id JOIN users u ON u.id=c.user_id WHERE r.id=? AND i.id=? AND LOWER(u.email)=LOWER(?)",Integer.class,receiptId,itemId,email);if(owned==null||owned==0)throw new BusinessException(HttpStatus.NOT_FOUND,"INBOUND_ITEM_NOT_FOUND","Không tìm thấy dòng phiếu nhập");}}
    private BusinessException bad(String m){return new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_ATTACHMENT",m);}private BusinessException missing(){return new BusinessException(HttpStatus.NOT_FOUND,"ATTACHMENT_NOT_FOUND","Không tìm thấy file đính kèm");}
}
