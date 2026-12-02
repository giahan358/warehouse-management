package com.warehouse.report;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.inbound.dto.InboundReceiptDetailResponse;
import com.warehouse.inbound.service.InboundReceiptService;
import com.warehouse.invoice.dto.InvoiceDetailResponse;
import com.warehouse.invoice.service.InvoiceService;
import com.warehouse.outbound.dto.OutboundOrderDetailResponse;
import com.warehouse.outbound.service.OutboundOrderService;
import com.warehouse.security.SessionPrincipal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class DocumentReportService {
    private final InboundReceiptService inbound;
    private final OutboundOrderService outbound;
    private final InvoiceService invoices;

    public DocumentReportService(InboundReceiptService inbound, OutboundOrderService outbound, InvoiceService invoices) {
        this.inbound = inbound;
        this.outbound = outbound;
        this.invoices = invoices;
    }

    public byte[] inbound(Long id, SessionPrincipal actor) {
        InboundReceiptDetailResponse receipt = inbound.getById(id, actor.subject(), actor.role().name());
        List<Map<String, ?>> rows = new ArrayList<>();
        receipt.items().forEach(item -> {
            Map<String, String> entry = new HashMap<>(row(item.sku(), item.productName(),
                "Khai: " + item.expectedQuantity() + "\nThực nhận: " + value(item.actualQuantity()) + "\nHỏng: " + value(item.damagedQuantity()),
                value(item.locationCode())));
            entry.put("c5", value(item.note()));
            rows.add(entry);
        });
        String meta = "Dự kiến: " + value(receipt.expectedAt()) + "\nDock: " + value(receipt.dockCode())
                + "\nXe: " + value(receipt.vehiclePlate());
        return render("PHIẾU NHẬP KHO", receipt.receiptCode(), receipt.customerName(), statusLabel(receipt.status().name()), meta, rows, true, true);
    }

    public byte[] outbound(Long id, SessionPrincipal actor) {
        OutboundOrderDetailResponse order = outbound.getById(id, actor.subject(), actor.role().name());
        List<Map<String, ?>> rows = new ArrayList<>();
        order.items().forEach(item -> rows.add(row(item.sku(), item.productName(),
                "Yêu cầu: " + item.quantityRequested() + "\nThực xuất: " + value(item.quantityActual()),
                value(item.unit()) + (item.note() == null ? "" : " | " + item.note()))));
        String meta = "Người nhận: " + value(order.recipientName()) + " | SĐT: " + value(order.recipientPhone())
                + "\nDVVC: " + value(order.carrier()) + "\nMã vận đơn: " + value(order.trackingCode());
        return render("PHIẾU XUẤT KHO / BÀN GIAO", order.orderCode(), order.customerName(), statusLabel(order.status().name()), meta, rows, true);
    }

    public byte[] invoice(Long id, SessionPrincipal actor) {
        boolean admin = actor.roles().contains("ADMIN");
        InvoiceDetailResponse invoice = invoices.getById(id, actor.subject(), admin);
        List<Map<String, ?>> rows = new ArrayList<>();
        invoice.items().forEach(item -> rows.add(row(item.description(), item.quantity() + " " + value(item.unit()),
                item.unitPrice() + " đ", item.lineAmount() + " đ")));
        String period = "Kỳ phí: " + value(invoice.periodStart()) + " - " + value(invoice.periodEnd())
                + "\nHạn thanh toán: " + value(invoice.dueDate()) + "\nTổng thanh toán: " + invoice.totalAmount() + " đ";
        return render("HÓA ĐƠN DỊCH VỤ KHO", invoice.invoiceCode(), invoice.customerName(), statusLabel(invoice.status().name()), period, rows, false);
    }

    private byte[] render(String title, String code, String customer, String status, String meta, List<Map<String, ?>> rows, boolean includeSignatures) {
        return render(title, code, customer, status, meta, rows, includeSignatures, false);
    }

    private byte[] render(String title, String code, String customer, String status, String meta, List<Map<String, ?>> rows,
                          boolean includeSignatures, boolean includeLocation) {
        try {
            var report = DocumentReportTemplate.compile(includeSignatures, includeLocation);
            Map<String, Object> parameters = new HashMap<>();
            parameters.put("DOC_TITLE", title); parameters.put("DOC_CODE", code); parameters.put("CUSTOMER", value(customer));
            parameters.put("STATUS", status); parameters.put("META", meta);
            var print = JasperFillManager.fillReport(report, parameters, new JRMapCollectionDataSource(rows));
            return JasperExportManager.exportReportToPdf(print);
        } catch (Exception ex) {
            log.error("Không thể tạo PDF cho chứng từ {}", code, ex);
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "PDF_GENERATION_FAILED",
                    "Không thể tạo PDF chứng từ. Vui lòng thử lại hoặc liên hệ quản trị viên.");
        }
    }

    private static Map<String, String> row(String c1, String c2, String c3, String c4) {
        return Map.of("c1", value(c1), "c2", value(c2), "c3", value(c3), "c4", value(c4));
    }
    private static String statusLabel(String status) {
        return switch (status) {
            case "SCHEDULED" -> "Đã lên lịch";
            case "RECEIVING" -> "Đang tiếp nhận";
            case "CONFIRMED" -> "Đã nhập kho";
            case "PENDING" -> "Chờ xử lý";
            case "PREPARING" -> "Đang soạn hàng";
            case "PACKED" -> "Đã đóng gói";
            case "IN_DELIVERY" -> "Đang giao";
            case "DELIVERED" -> "Đã giao";
            case "RETURNED" -> "Đã hoàn hàng";
            case "UNPAID" -> "Chưa thanh toán";
            case "OVERDUE" -> "Quá hạn";
            case "PAID" -> "Đã thanh toán";
            case "CANCELLED" -> "Đã hủy";
            default -> status;
        };
    }
    private static String value(Object value) { return value == null ? "—" : value.toString(); }
}
