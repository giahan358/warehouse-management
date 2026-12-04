package com.warehouse.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.warehouse.common.enums.*;
import com.warehouse.inbound.dto.*;
import com.warehouse.inbound.service.InboundReceiptService;
import com.warehouse.outbound.dto.*;
import com.warehouse.outbound.service.OutboundOrderService;
import com.warehouse.invoice.service.InvoiceService;
import com.warehouse.security.SessionPrincipal;
import java.math.BigDecimal;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DocumentReportServiceTest {
    @Test
    void generatesInboundAndOutboundPdfFromAuthorizedDetails() throws Exception {
        var inbound = mock(InboundReceiptService.class);
        var outbound = mock(OutboundOrderService.class);
        var service = new DocumentReportService(inbound, outbound, mock(InvoiceService.class));
        var actor = new SessionPrincipal("staff@example.com", UserRole.WAREHOUSE_STAFF);
        var item = new InboundReceiptItemResponse(1L, 1L, "AN-SP001", "Thùng giấy", "thùng",
                new BigDecimal("80"), new BigDecimal("50"), new BigDecimal("30"), "ZA-R04-S02-B12",
                "Tình trạng: TORN — bị móp thùng", new BigDecimal("-30"));
        when(inbound.getById(3L, actor.subject(), actor.role().name())).thenReturn(
                new InboundReceiptDetailResponse(3L, "NK-TEST", 1L, "An Phát", InboundStatus.CONFIRMED,
                        null, null, null, null, null, null, null, null,
                        new BigDecimal("80"), new BigDecimal("50"), new BigDecimal("30"), new BigDecimal("-30"), List.of(item), 21L, "Nguyễn Văn Kiểm", "WAREHOUSE_STAFF"));
        when(outbound.getById(2L, actor.subject(), actor.role().name())).thenReturn(
                new OutboundOrderDetailResponse(2L, "OUT-TEST", 1L, "An Phát", "Nguyễn Văn Nam", "0900000000",
                        null, Carrier.SELF_PICKUP, null, null, OutboundStatus.PACKED, null, BigDecimal.ZERO, CodStatus.NONE,
                        null, List.of(new OutboundItemResponse(1L, 1L, "AN-SP001", "Thùng giấy", "thùng",
                                new BigDecimal("10"), new BigDecimal("10"), null, null))));
        byte[] inboundPdf = service.inbound(3L, actor);
        Files.write(Path.of("target", "inbound-location-preview.pdf"), inboundPdf);
        assertPdf(inboundPdf, "PHIẾU NHẬP KHO", "AN-SP001");
        try (PdfReader pdf = new PdfReader(inboundPdf)) {
            String text = new PdfTextExtractor(pdf).getTextFromPage(1).replaceAll("\\s+", " ");
            assertThat(text).contains("Vị trí", "ZA-R04-S02-B12", "Tình trạng:", "TORN", "bị móp thùng")
                    .doesNotContain("Nguyễn Văn Kiểm", "Người kiểm đếm & xác nhận");
            // Location is now a standalone column rather than text prefixed inside details.
            assertThat(text).doesNotContain("Vị trí:");
        }
        byte[] outboundPdf = service.outbound(2L, actor);
        Files.write(Path.of("target", "outbound-preview.pdf"), outboundPdf);
        assertPdf(outboundPdf, "PHIẾU XUẤT KHO", "AN-SP001");
        verify(inbound).getById(3L, actor.subject(), actor.role().name());
        verify(outbound).getById(2L, actor.subject(), actor.role().name());
    }

    private void assertPdf(byte[] bytes, String title, String sku) throws Exception {
        try (PdfReader reader = new PdfReader(bytes)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains(title, sku);
        }
    }
}
