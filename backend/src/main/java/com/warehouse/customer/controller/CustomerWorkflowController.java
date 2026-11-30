package com.warehouse.customer.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.customer.service.CustomerWorkflowService;
import com.warehouse.security.SessionPrincipal;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers/{customerId}")
@PreAuthorize("hasRole('ADMIN')")
public class CustomerWorkflowController {
    private final CustomerWorkflowService service;
    public CustomerWorkflowController(CustomerWorkflowService service){this.service=service;}
    @GetMapping("/contracts") public ApiResponse<List<Map<String,Object>>> contracts(@PathVariable Long customerId,@RequestParam(required=false) String status){return ApiResponse.success(service.contracts(customerId,status),"Lấy lịch sử hợp đồng thành công");}
    @PostMapping("/contracts") public ApiResponse<Map<String,Object>> create(@PathVariable Long customerId,@RequestBody Map<String,Object> body,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.createContract(customerId,body,actor.getSubject()),"Tạo hợp đồng thành công");}
    @GetMapping("/contracts/{contractId}") public ApiResponse<Map<String,Object>> contract(@PathVariable Long customerId,@PathVariable Long contractId){return ApiResponse.success(service.contract(customerId,contractId),"Lấy hợp đồng thành công");}
    @PostMapping("/contracts/{contractId}/renew") public ApiResponse<Map<String,Object>> renew(@PathVariable Long customerId,@PathVariable Long contractId,@RequestBody Map<String,Object> body,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.renew(customerId,contractId,body,actor.getSubject()),"Gia hạn hợp đồng thành công");}
    @GetMapping("/authorized-contacts") public ApiResponse<List<Map<String,Object>>> contacts(@PathVariable Long customerId){return ApiResponse.success(service.contacts(customerId),"Lấy người được ủy quyền thành công");}
    @PostMapping("/authorized-contacts") public ApiResponse<Map<String,Object>> createContact(@PathVariable Long customerId,@RequestBody Map<String,Object> body,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.createContact(customerId,body,actor.getSubject()),"Thêm người được ủy quyền thành công");}
    @PutMapping("/authorized-contacts/{contactId}") public ApiResponse<Map<String,Object>> updateContact(@PathVariable Long customerId,@PathVariable Long contactId,@RequestBody Map<String,Object> body){return ApiResponse.success(service.updateContact(customerId,contactId,body),"Cập nhật liên hệ thành công");}
    @PatchMapping("/authorized-contacts/{contactId}/status") public ApiResponse<Map<String,Object>> contactStatus(@PathVariable Long customerId,@PathVariable Long contactId,@RequestBody Map<String,String> body){return ApiResponse.success(service.contactStatus(customerId,contactId,body.get("status")),"Cập nhật trạng thái liên hệ thành công");}
}
