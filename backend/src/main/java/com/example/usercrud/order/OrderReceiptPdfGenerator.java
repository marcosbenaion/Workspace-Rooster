package com.example.usercrud.order;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class OrderReceiptPdfGenerator {

	private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter
		.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
		.withZone(ZoneOffset.UTC);

	private static final Color BORDER_COLOR = new Color(227, 230, 238);
	private static final Color HEADER_BG = new Color(79, 70, 229);
	private static final Color SUBTLE_BG = new Color(245, 246, 250);
	private static final Color TEXT_COLOR = new Color(28, 32, 48);
	private static final Color MUTED_COLOR = new Color(107, 113, 133);

	public record ReceiptLine(
		String sku,
		String productName,
		int quantity,
		BigDecimal unitPriceBrl,
		BigDecimal subtotalBrl
	) {
	}

	public record ReceiptData(
		Long orderId,
		Instant createdAt,
		String buyerEmail,
		OrderStatus status,
		List<ReceiptLine> lines,
		BigDecimal totalBrl
	) {
	}

	private OrderReceiptPdfGenerator() {
	}

	public static byte[] generate(ReceiptData data) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			Document document = new Document(PageSize.A4, 36, 36, 40, 40);
			PdfWriter.getInstance(document, out);
			document.open();

			Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, TEXT_COLOR);
			Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, MUTED_COLOR);
			Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, MUTED_COLOR);
			Font valueFont = FontFactory.getFont(FontFactory.HELVETICA, 10, TEXT_COLOR);
			Font tableHeaderFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, Color.WHITE);
			Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, TEXT_COLOR);
			Font totalFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, TEXT_COLOR);

			Paragraph title = new Paragraph("Order Receipt", titleFont);
			title.setSpacingAfter(2);
			document.add(title);

			Paragraph subtitle = new Paragraph("Order #" + data.orderId(), subtitleFont);
			subtitle.setSpacingAfter(16);
			document.add(subtitle);

			PdfPTable metaTable = new PdfPTable(2);
			metaTable.setWidthPercentage(100);
			metaTable.setWidths(new float[] { 1.2f, 3.8f });
			metaTable.setSpacingAfter(18);

			addMetaRow(metaTable, "Order ID", "#" + data.orderId(), labelFont, valueFont);
			addMetaRow(metaTable, "Date", formatDate(data.createdAt()), labelFont, valueFont);
			addMetaRow(metaTable, "Buyer Email", data.buyerEmail(), labelFont, valueFont);
			addMetaRow(metaTable, "Status", data.status().name(), labelFont, valueFont);
			document.add(metaTable);

			PdfPTable itemsTable = new PdfPTable(5);
			itemsTable.setWidthPercentage(100);
			itemsTable.setWidths(new float[] { 1.4f, 2.7f, 0.7f, 1.3f, 1.3f });
			itemsTable.setHeaderRows(1);
			itemsTable.setSpacingAfter(14);

			addHeaderCell(itemsTable, "SKU", Element.ALIGN_LEFT, tableHeaderFont);
			addHeaderCell(itemsTable, "Product", Element.ALIGN_LEFT, tableHeaderFont);
			addHeaderCell(itemsTable, "Qty", Element.ALIGN_RIGHT, tableHeaderFont);
			addHeaderCell(itemsTable, "Unit Price R$", Element.ALIGN_RIGHT, tableHeaderFont);
			addHeaderCell(itemsTable, "Subtotal R$", Element.ALIGN_RIGHT, tableHeaderFont);

			boolean alternate = false;
			for (ReceiptLine line : data.lines()) {
				Color rowBg = alternate ? SUBTLE_BG : Color.WHITE;
				addBodyCell(itemsTable, line.sku(), Element.ALIGN_LEFT, cellFont, rowBg);
				addBodyCell(itemsTable, line.productName(), Element.ALIGN_LEFT, cellFont, rowBg);
				addBodyCell(itemsTable, String.valueOf(line.quantity()), Element.ALIGN_RIGHT, cellFont, rowBg);
				addBodyCell(itemsTable, formatBrl(line.unitPriceBrl()), Element.ALIGN_RIGHT, cellFont, rowBg);
				addBodyCell(itemsTable, formatBrl(line.subtotalBrl()), Element.ALIGN_RIGHT, cellFont, rowBg);
				alternate = !alternate;
			}
			document.add(itemsTable);

			Paragraph totalParagraph = new Paragraph("Total: " + formatBrl(data.totalBrl()), totalFont);
			totalParagraph.setAlignment(Element.ALIGN_RIGHT);
			document.add(totalParagraph);

			document.close();
			return out.toByteArray();
		} catch (DocumentException | java.io.IOException ex) {
			throw new IllegalStateException("Failed to generate PDF receipt for order #" + data.orderId(), ex);
		}
	}

	private static void addMetaRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
		PdfPCell labelCell = new PdfPCell(new Phrase(label, labelFont));
		labelCell.setBorderColor(BORDER_COLOR);
		labelCell.setBackgroundColor(SUBTLE_BG);
		labelCell.setPadding(6);
		table.addCell(labelCell);

		PdfPCell valueCell = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
		valueCell.setBorderColor(BORDER_COLOR);
		valueCell.setPadding(6);
		table.addCell(valueCell);
	}

	private static void addHeaderCell(PdfPTable table, String text, int alignment, Font font) {
		PdfPCell cell = new PdfPCell(new Phrase(text, font));
		cell.setHorizontalAlignment(alignment);
		cell.setBackgroundColor(HEADER_BG);
		cell.setBorderColor(HEADER_BG);
		cell.setPadding(7);
		table.addCell(cell);
	}

	private static void addBodyCell(PdfPTable table, String text, int alignment, Font font, Color bg) {
		PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "-", font));
		cell.setHorizontalAlignment(alignment);
		cell.setBackgroundColor(bg);
		cell.setBorderColor(BORDER_COLOR);
		cell.setPadding(6);
		table.addCell(cell);
	}

	private static String formatDate(Instant instant) {
		return instant != null ? DATE_FORMATTER.format(instant) : "-";
	}

	private static String formatBrl(BigDecimal amount) {
		BigDecimal scaled = (amount != null ? amount : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
		DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.of("pt", "BR"));
		DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
		return "R$ " + format.format(scaled);
	}
}
