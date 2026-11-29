package com.example.usercrud.product;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

public final class ProductCsvHelper {

	public static final String HEADER = "sku,name,category,brand,priceBrl,stockQuantity,active,description";

	private ProductCsvHelper() {
	}

	public record ParsedRow(int rowNumber, List<String> cells) {
	}

	public static String toCsv(List<Product> items) {
		StringBuilder sb = new StringBuilder();
		sb.append(HEADER).append('\n');
		for (Product product : items) {
			sb.append(escape(product.getSku())).append(',')
				.append(escape(product.getName())).append(',')
				.append(escape(product.getCategory())).append(',')
				.append(escape(product.getBrand())).append(',')
				.append(escape(product.getPriceBrl() != null ? product.getPriceBrl().toPlainString() : ""))
				.append(',')
				.append(escape(product.getStockQuantity() != null ? String.valueOf(product.getStockQuantity()) : ""))
				.append(',')
				.append(escape(String.valueOf(product.isActive()))).append(',')
				.append(escape(product.getDescription()))
				.append('\n');
		}
		return sb.toString();
	}

	public static List<ParsedRow> parseRows(Reader rawReader) throws IOException {
		Reader reader = rawReader.markSupported() ? rawReader : new BufferedReader(rawReader);
		List<ParsedRow> rows = new ArrayList<>();
		List<String> currentRow = new ArrayList<>();
		StringBuilder currentCell = new StringBuilder();

		boolean inQuotes = false;
		boolean atCellStart = true;
		boolean rowHasContent = false;
		int rowStartLine = 1;
		int currentLine = 1;

		int ch;
		while ((ch = reader.read()) != -1) {
			if (rows.isEmpty() && currentRow.isEmpty() && currentCell.isEmpty() && ch == '\uFEFF') {
				continue;
			}

			if (inQuotes) {
				if (ch == '"') {
					reader.mark(1);
					int next = reader.read();
					if (next == '"') {
						currentCell.append('"');
					} else {
						inQuotes = false;
						if (next != -1) {
							reader.reset();
						}
					}
				} else {
					if (ch == '\r') {
						reader.mark(1);
						int next = reader.read();
						if (next != '\n' && next != -1) {
							reader.reset();
						}
						currentCell.append('\n');
						currentLine++;
					} else if (ch == '\n') {
						currentCell.append('\n');
						currentLine++;
					} else {
						currentCell.append((char) ch);
					}
				}
				continue;
			}

			if (atCellStart && ch == '"') {
				inQuotes = true;
				atCellStart = false;
				rowHasContent = true;
			} else if (ch == ',') {
				currentRow.add(currentCell.toString());
				currentCell.setLength(0);
				atCellStart = true;
				rowHasContent = true;
			} else if (ch == '\r' || ch == '\n') {
				if (ch == '\r') {
					reader.mark(1);
					int next = reader.read();
					if (next != '\n' && next != -1) {
						reader.reset();
					}
				}
				currentRow.add(currentCell.toString());
				if (rowHasContent && !isBlankRow(currentRow)) {
					rows.add(new ParsedRow(rowStartLine, List.copyOf(currentRow)));
				}
				currentRow.clear();
				currentCell.setLength(0);
				atCellStart = true;
				rowHasContent = false;
				currentLine++;
				rowStartLine = currentLine;
			} else {
				currentCell.append((char) ch);
				atCellStart = false;
				if (!Character.isWhitespace(ch)) {
					rowHasContent = true;
				}
			}
		}

		if (inQuotes) {
			throw new IllegalArgumentException("Unclosed quoted field on row " + rowStartLine);
		}

		if (rowHasContent || !currentRow.isEmpty() || !currentCell.isEmpty()) {
			currentRow.add(currentCell.toString());
			if (!isBlankRow(currentRow)) {
				rows.add(new ParsedRow(rowStartLine, List.copyOf(currentRow)));
			}
		}

		return rows;
	}

	private static boolean isBlankRow(List<String> cells) {
		for (String cell : cells) {
			if (cell != null && !cell.isBlank()) {
				return false;
			}
		}
		return true;
	}

	private static String escape(String value) {
		if (value == null) {
			return "";
		}
		boolean needsQuotes = value.indexOf(',') >= 0
			|| value.indexOf('"') >= 0
			|| value.indexOf('\r') >= 0
			|| value.indexOf('\n') >= 0;
		if (!needsQuotes) {
			return value;
		}
		StringBuilder sb = new StringBuilder(value.length() + 4);
		sb.append('"');
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (c == '"') {
				sb.append("\"\"");
			} else {
				sb.append(c);
			}
		}
		sb.append('"');
		return sb.toString();
	}
}
