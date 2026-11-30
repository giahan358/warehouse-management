package com.warehouse.inbound.controller;

import tools.jackson.databind.ObjectMapper;
import com.warehouse.common.response.ApiResponse;
import com.warehouse.inbound.dto.CreateInboundReceiptRequest;
import com.warehouse.inbound.service.InboundReceiptDraftService;
import com.warehouse.inbound.service.InboundReceiptService;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.notification.service.NotificationService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inbound-receipt-drafts")
@PreAuthorize("hasAnyRole('ADMIN','CUSTOMER')")
public class InboundReceiptDraftController {
    private final InboundReceiptDraftService drafts; private final InboundReceiptService receipts; private final ObjectMapper mapper; private final NotificationService notificationService;
    public InboundReceiptDraftController(InboundReceiptDraftService drafts,InboundReceiptService receipts,ObjectMapper mapper,NotificationService notificationService){this.drafts=drafts;this.receipts=receipts;this.mapper=mapper;this.notificationService=notificationService;}
    @GetMapping public ApiResponse<List<Map<String,Object>>> list(@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(drafts.list(user.subject(),user.role().name()),"Lấy bản nháp phiếu nhập thành công");}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public ApiResponse<Map<String,Object>> create(@AuthenticationPrincipal SessionPrincipal user,@RequestBody Map<String,Object> body){return ApiResponse.success(drafts.create(user.subject(),user.role().name(),body),"Lưu bản nháp thành công");}
    @GetMapping("/{id}") public ApiResponse<Map<String,Object>> get(@PathVariable Long id,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(drafts.get(id,user.subject(),user.role().name()),"Lấy bản nháp thành công");}
    @PutMapping("/{id}") public ApiResponse<Map<String,Object>> update(@PathVariable Long id,@AuthenticationPrincipal SessionPrincipal user,@RequestBody Map<String,Object> body){return ApiResponse.success(drafts.update(id,user.subject(),user.role().name(),body),"Cập nhật bản nháp thành công");}
    @DeleteMapping("/{id}") public ApiResponse<Void> delete(@PathVariable Long id,@AuthenticationPrincipal SessionPrincipal user){drafts.delete(id,user.subject(),user.role().name());return ApiResponse.success(null,"Xóa bản nháp thành công");}
    @PostMapping("/{id}/submit") public ApiResponse<?> submit(@PathVariable Long id,@AuthenticationPrincipal SessionPrincipal user){Map<String,Object> draft=drafts.get(id,user.subject(),user.role().name());final CreateInboundReceiptRequest request;try{Object raw=draft.get("payload_json");request=raw instanceof String json?mapper.readValue(json,CreateInboundReceiptRequest.class):mapper.convertValue(raw,CreateInboundReceiptRequest.class);}catch(tools.jackson.core.JacksonException|IllegalArgumentException e){throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Dữ liệu bản nháp chưa đủ để gửi thành phiếu nhập");}if(request.expectedAt()==null||request.items()==null||request.items().isEmpty()||request.items().stream().anyMatch(item->item==null||item.productId()==null||item.expectedQuantity()==null||item.expectedQuantity().signum()<=0))throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,"Bản nháp cần có ngày nhập và ít nhất một sản phẩm với số lượng hợp lệ");var result=receipts.create(user.subject(),user.role().name(),request);drafts.submitted(id,user.subject(),user.role().name(),result.id());if(user.role()==com.warehouse.common.enums.UserRole.CUSTOMER){notificationService.createForRoles(List.of("ADMIN","WAREHOUSE_STAFF"),"INBOUND_CREATED","Có phiếu nhập mới","Phiếu "+result.receiptCode()+" đang chờ tiếp nhận.","INBOUND_RECEIPT",result.id());}else{notificationService.createForCustomer(result.customerId(),"INBOUND_CREATED","Phiếu nhập đã được tạo","Phiếu "+result.receiptCode()+" đã được đăng ký.","INBOUND_RECEIPT",result.id());}return ApiResponse.success(result,"Đã gửi bản nháp thành phiếu nhập");}
}
