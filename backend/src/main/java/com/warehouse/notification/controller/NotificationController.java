package com.warehouse.notification.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.common.response.PageResponse;
import com.warehouse.notification.service.NotificationService;
import com.warehouse.security.SessionPrincipal;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/notifications")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF','CUSTOMER')")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service){this.service=service;}
    @GetMapping("/me") public ApiResponse<PageResponse<Map<String,Object>>> list(@AuthenticationPrincipal SessionPrincipal user,@RequestParam(defaultValue="false") boolean unreadOnly,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(service.list(user.subject(),unreadOnly,page,size),"Lấy thông báo thành công");}
    @GetMapping("/me/unread-count") public ApiResponse<Map<String,Object>> count(@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.unreadCount(user.subject()),"Lấy số thông báo chưa đọc thành công");}
    @PatchMapping("/{id}/read") public ApiResponse<Map<String,Object>> read(@PathVariable Long id,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.markRead(id,user.subject()),"Đánh dấu đã đọc thành công");}
    @PatchMapping("/me/read-all") public ApiResponse<Map<String,Object>> readAll(@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(Map.of("updatedCount",service.markAllRead(user.subject())),"Đánh dấu tất cả đã đọc thành công");}
}
