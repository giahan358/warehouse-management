package com.warehouse.report;

import com.warehouse.security.SessionPrincipal;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class  DocumentReportController {
    private final DocumentReportService reports;

    public DocumentReportController(DocumentReportService reports) { this.reports = reports; }

    @GetMapping("/inbound-receipts/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'WAREHOUSE_STAFF', 'CUSTOMER')")
    public ResponseEntity<byte[]> inbound(@PathVariable Long id, @AuthenticationPrincipal SessionPrincipal actor) {
        return pdf(reports.inbound(id, actor), "phieu-nhap-" + id + ".pdf");
    }

    @GetMapping("/outbound-orders/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'WAREHOUSE_STAFF', 'CUSTOMER')")
    public ResponseEntity<byte[]> outbound(@PathVariable Long id, @AuthenticationPrincipal SessionPrincipal actor) {
        return pdf(reports.outbound(id, actor), "phieu-xuat-" + id + ".pdf");
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER')")
    public ResponseEntity<byte[]> invoice(@PathVariable Long id, @AuthenticationPrincipal SessionPrincipal actor) {
        return pdf(reports.invoice(id, actor), "hoa-don-" + id + ".pdf");
    }

    private ResponseEntity<byte[]> pdf(byte[] bytes, String filename) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(bytes);
    }
}
