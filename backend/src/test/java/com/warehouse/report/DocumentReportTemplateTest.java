package com.warehouse.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.junit.jupiter.api.Test;

class DocumentReportTemplateTest {
    @Test
    void exportsMultiPagePdfWithVietnameseTextAndLastRow() throws Exception {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("DOC_TITLE", "HÓA ĐƠN DỊCH VỤ KHO");
        parameters.put("DOC_CODE", "INV-202610-AP01");
        parameters.put("CUSTOMER", "Cửa hàng An Phát");
        parameters.put("STATUS", "Chưa thanh toán");
        parameters.put("META", "Kỳ phí: 01/10/2026 - 31/10/2026\nHạn thanh toán: 30/10/2026\nTổng thanh toán: 38.500.000 đ");
        List<Map<String, ?>> rows = new ArrayList<>();
        for (int i = 1; i <= 35; i++) {
            rows.add(Map.of("c1", "SKU-" + i, "c2", "Thùng giấy", "c3", "100", "c4", "Ghi chú hàng hóa"));
        }
        // Boot's nested dependencies are absent from java.class.path on hosting.
        // The report compiler must resolve them through the application classloader instead.
        var flatClasspath = System.getProperty("java.class.path");
        net.sf.jasperreports.engine.JasperReport report;
        try {
            System.setProperty("java.class.path", "");
            report = DocumentReportTemplate.compile();
        } finally {
            if (flatClasspath == null) System.clearProperty("java.class.path");
            else System.setProperty("java.class.path", flatClasspath);
        }
        var print = JasperFillManager.fillReport(report, parameters,
                new JRMapCollectionDataSource(rows));
        byte[] bytes = JasperExportManager.exportReportToPdf(print);
        Path preview = Path.of("target", "report-preview.pdf");
        Files.write(preview, bytes);
        try (PdfReader pdf = new PdfReader(bytes)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            PdfTextExtractor extractor = new PdfTextExtractor(pdf);
            assertThat(extractor.getTextFromPage(1)).contains("HÓA ĐƠN DỊCH VỤ KHO", "Cửa hàng An Phát", "38.500.000");
            assertThat(extractor.getTextFromPage(pdf.getNumberOfPages()))
                    .contains("SKU-35", "Thùng giấy", "ĐẠI DIỆN BÊN GỬI", "ĐẠI DIỆN BÊN NHẬN", "(Ký, ghi rõ họ tên)");
        }
        // Invoice PDFs omit the goods-handover signature areas.
        print = JasperFillManager.fillReport(DocumentReportTemplate.compile(false), parameters,
                new JRMapCollectionDataSource(rows.subList(0, 4)));
        byte[] invoicePdf = JasperExportManager.exportReportToPdf(print);
        Files.write(Path.of("target", "report-preview-short.pdf"), invoicePdf);
        try (PdfReader pdf = new PdfReader(invoicePdf)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(new PdfTextExtractor(pdf).getTextFromPage(1))
                    .contains("Kỳ phí:", "Hạn thanh toán:", "Tổng thanh toán:")
                    .doesNotContain("ĐẠI DIỆN BÊN GỬI", "ĐẠI DIỆN BÊN NHẬN", "Ký, ghi rõ họ tên");
        }
    }
}
