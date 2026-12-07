package com.warehouse.report;

import java.awt.Color;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.jdt.JRJdtCompiler;
import net.sf.jasperreports.engine.design.*;
import net.sf.jasperreports.engine.type.HorizontalTextAlignEnum;
import net.sf.jasperreports.engine.type.TextAdjustEnum;
import net.sf.jasperreports.engine.type.ModeEnum;
import net.sf.jasperreports.engine.type.StretchTypeEnum;
import net.sf.jasperreports.engine.type.VerticalTextAlignEnum;

/** Builds the template through the JasperReports 7 API, avoiding legacy JRXML formats. */
final class DocumentReportTemplate {
    private DocumentReportTemplate() {}

    static JasperReport compile() throws JRException {
        return compile(true);
    }

    static JasperReport compile(boolean includeSignatures) throws JRException {
        return compile(includeSignatures, false);
    }

    static JasperReport compile(boolean includeSignatures, boolean includeLocation) throws JRException {
        JasperDesign design = new JasperDesign();
        design.setName("warehouse-document");
        design.setPageWidth(595);
        design.setPageHeight(842);
        design.setColumnWidth(535);
        design.setLeftMargin(30);
        design.setRightMargin(30);
        design.setTopMargin(30);
        design.setBottomMargin(30);
        JRDesignStyle base = new JRDesignStyle();
        base.setName("base");
        base.setDefault(true);
        base.setFontName("DejaVu Sans");
        base.setFontSize(9f);
        design.addStyle(base);
        for (String name : new String[]{"DOC_TITLE", "DOC_CODE", "CUSTOMER", "STATUS", "META"}) {
            JRDesignParameter parameter = new JRDesignParameter();
            parameter.setName(name);
            parameter.setValueClass(String.class);
            design.addParameter(parameter);
        }
        int columnCount = includeLocation ? 5 : 4;
        for (int i = 1; i <= columnCount; i++) {
            JRDesignField field = new JRDesignField();
            field.setName("c" + i);
            field.setValueClass(String.class);
            design.addField(field);
        }
        JRDesignBand title = new JRDesignBand();
        title.setHeight(230);
        add(title, "\"LOGISTORAGE\"", 0, 0, 535, 28, 18, true, true);
        add(title, "$P{DOC_TITLE}", 0, 35, 535, 26, 15, true, true);
        add(title, "\"Mã chứng từ: \" + $P{DOC_CODE}", 0, 70, 535, 24, 10, false, false);
        add(title, "\"Trạng thái: \" + $P{STATUS}", 0, 96, 535, 24, 10, false, false);
        add(title, "\"Khách hàng: \" + $P{CUSTOMER}", 0, 122, 535, 24, 10, false, false);
        for (int i = 0; i < 3; i++) {
            String lines = "$P{META}.split(String.valueOf((char)10), -1)";
            String expression = lines + ".length > " + i + " ? " + lines + "[" + i + "] : \"\"";
            add(title, expression, 0, 148 + i * 26, 535, 24, 10, false, false);
        }
        design.setTitle(title);
        JRDesignBand header = new JRDesignBand();
        header.setHeight(28);
        int[] positions = includeLocation ? new int[]{0, 90, 180, 315, 405} : new int[]{0, 140, 250, 390};
        int[] widths = includeLocation ? new int[]{90, 90, 135, 90, 130} : new int[]{140, 110, 140, 145};
        String[] captions = includeLocation ? new String[]{"SKU", "Sản phẩm", "Số lượng", "Vị trí", "Chi tiết"}
                : new String[]{"SKU / Hạng mục", "Sản phẩm / SL", "Số lượng / Đơn giá", "Chi tiết"};
        for (int i = 0; i < columnCount; i++) {
            cell(header, "\"" + captions[i] + "\"", positions[i], widths[i], 28, true);
        }
        design.setColumnHeader(header);
        JRDesignBand detail = new JRDesignBand();
        detail.setHeight(38);
        for (int i = 0; i < columnCount; i++) {
            cell(detail, "$F{c" + (i + 1) + "}", positions[i], widths[i], 38, false);
        }
        ((JRDesignSection) design.getDetailSection()).addBand(detail);
        JRDesignBand signatures = new JRDesignBand();
        signatures.setHeight(125);
        // Keep both signature areas together after the last table row.
        signatures.setSplitType(net.sf.jasperreports.engine.type.SplitTypeEnum.PREVENT);
        add(signatures, "\"ĐẠI DIỆN BÊN GỬI\"", 0, 20, 260, 22, 10, true, true);
        add(signatures, "\"ĐẠI DIỆN BÊN NHẬN\"", 275, 20, 260, 22, 10, true, true);
        add(signatures, "\"(Ký, ghi rõ họ tên)\"", 0, 44, 260, 18, 9, false, true);
        add(signatures, "\"(Ký, ghi rõ họ tên)\"", 275, 44, 260, 18, 9, false, true);
        if (includeSignatures) design.setSummary(signatures);
        JRDesignBand footer = new JRDesignBand();
        footer.setHeight(20);
        add(footer, "\"Trang \" + $V{PAGE_NUMBER}", 0, 0, 535, 18, 8, false, true);
        design.setPageFooter(footer);
        // Resolve report classes through Boot's classloader rather than javac's flat classpath.
        return new JRJdtCompiler(DefaultJasperReportsContext.getInstance()).compileReport(design);
    }

    private static void cell(JRDesignBand band, String expression, int x, int width,
                             int height, boolean header) {
        JRDesignTextField field = add(band, expression, x, 0, width, height, 9, header, false);
        field.setStretchType(StretchTypeEnum.CONTAINER_HEIGHT);
        field.setVerticalTextAlign(VerticalTextAlignEnum.MIDDLE);
        field.setHorizontalTextAlign(HorizontalTextAlignEnum.CENTER);
        field.getLineBox().setPadding(6);
        field.getLineBox().getPen().setLineWidth(0.5f);
        field.getLineBox().getPen().setLineColor(new Color(160, 171, 185));
        if (header) {
            field.setMode(ModeEnum.OPAQUE);
            field.setBackcolor(new Color(235, 241, 250));
        }
    }

    private static JRDesignTextField add(JRDesignBand band, String expression, int x, int y, int width,
                            int height, int fontSize, boolean bold, boolean centered) {
        JRDesignTextField field = new JRDesignTextField();
        field.setX(x);
        field.setY(y);
        field.setWidth(width);
        field.setHeight(height);
        field.setFontSize((float) fontSize);
        field.setBold(bold);
        field.setTextAdjust(TextAdjustEnum.STRETCH_HEIGHT);
        if (centered) field.setHorizontalTextAlign(HorizontalTextAlignEnum.CENTER);
        field.setExpression(new JRDesignExpression(expression));
        band.addElement(field);
        return field;
    }
}
