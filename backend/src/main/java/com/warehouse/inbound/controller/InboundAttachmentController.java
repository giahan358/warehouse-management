package com.warehouse.inbound.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.inbound.service.InboundAttachmentService;
import com.warehouse.security.SessionPrincipal;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/v1/inbound-receipts/{receiptId}/items/{itemId}/attachments")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF','CUSTOMER')")
public class InboundAttachmentController {
    private final InboundAttachmentService service;
    public InboundAttachmentController(InboundAttachmentService service){this.service=service;}
    @GetMapping public ApiResponse<List<Map<String,Object>>> list(@PathVariable Long receiptId,@PathVariable Long itemId,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.list(receiptId,itemId,actor.subject(),actor.role().name()),"Lấy file đính kèm thành công");}
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')") public ApiResponse<Map<String,Object>> upload(@PathVariable Long receiptId,@PathVariable Long itemId,@RequestPart("file") MultipartFile file,@RequestPart(value="caption",required=false) String caption,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.upload(receiptId,itemId,file,caption,actor.subject()),"Tải file biên bản thành công");}
    @GetMapping("/{attachmentId}/download") public ResponseEntity<Resource> download(@PathVariable Long receiptId,@PathVariable Long itemId,@PathVariable Long attachmentId,@AuthenticationPrincipal SessionPrincipal actor){return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"inline").contentType(service.contentType(receiptId,itemId,attachmentId,actor.subject(),actor.role().name())).body(service.download(receiptId,itemId,attachmentId,actor.subject(),actor.role().name()));}
    @DeleteMapping("/{attachmentId}") @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')") public ApiResponse<Void> delete(@PathVariable Long receiptId,@PathVariable Long itemId,@PathVariable Long attachmentId){service.delete(receiptId,itemId,attachmentId);return ApiResponse.success(null,"Đã gỡ file đính kèm");}
}
