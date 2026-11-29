package com.example.usercrud.product;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.notification.SseNotificationService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class ProductService {

	private static final int LOW_STOCK_THRESHOLD = 5;
	private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
	private static final Map<String, String> ALLOWED_IMAGE_TYPES = Map.of(
		"image/png", ".png",
		"image/jpeg", ".jpg",
		"image/jpg", ".jpg",
		"image/webp", ".webp"
	);
	private static final List<String> REQUIRED_CSV_COLUMNS = List.of(
		"sku", "name", "category", "pricebrl", "stockquantity"
	);

	private final ProductRepository products;
	private final AuditLogService auditLogs;
	private final SseNotificationService notifications;
	private final Path uploadDir;

	public ProductService(
		ProductRepository products,
		AuditLogService auditLogs,
		SseNotificationService notifications,
		@Value("${app.uploads.dir:./data/uploads}") String uploadsDir
	) {
		this.products = products;
		this.auditLogs = auditLogs;
		this.notifications = notifications;
		this.uploadDir = Path.of(uploadsDir).toAbsolutePath().normalize();
	}

	@Transactional(readOnly = true)
	public Page<ProductView> list(String search, String category, Pageable pageable) {
		String cleanSearch = normalizeFilter(search);
		String cleanCategory = normalizeFilter(category);
		return products.search(cleanSearch, cleanCategory, pageable)
			.map(ProductView::from);
	}

	@Transactional(readOnly = true)
	public ProductSummaryView summary() {
		BigDecimal totalValue = products.sumTotalInventoryValueBrl();
		return new ProductSummaryView(
			products.count(),
			products.countByActiveTrue(),
			products.countByStockQuantityLessThanEqual(LOW_STOCK_THRESHOLD),
			scalePrice(totalValue != null ? totalValue : BigDecimal.ZERO)
		);
	}

	@Transactional(readOnly = true)
	public String exportCsv(String search, String category) {
		String cleanSearch = normalizeFilter(search);
		String cleanCategory = normalizeFilter(category);
		List<Product> matching = products.search(cleanSearch, cleanCategory);
		return ProductCsvHelper.toCsv(matching);
	}

	public CsvImportResult importCsv(MultipartFile file, String creatorEmail) {
		if (file == null || file.isEmpty()) {
			return new CsvImportResult(0, 0, List.of(new CsvImportError(1, "CSV file is empty")));
		}

		List<ProductCsvHelper.ParsedRow> rows;
		try (BufferedReader reader = new BufferedReader(
			new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)
		)) {
			rows = ProductCsvHelper.parseRows(reader);
		} catch (IllegalArgumentException ex) {
			return new CsvImportResult(0, 0, List.of(new CsvImportError(1, ex.getMessage())));
		} catch (IOException ex) {
			return new CsvImportResult(0, 0, List.of(new CsvImportError(1, "Unable to read CSV file")));
		}

		if (rows.isEmpty()) {
			return new CsvImportResult(0, 0, List.of(new CsvImportError(1, "CSV file is empty")));
		}

		ProductCsvHelper.ParsedRow headerRow = rows.getFirst();
		Map<String, Integer> columnIndex = new LinkedHashMap<>();
		List<String> headerCells = headerRow.cells();
		for (int i = 0; i < headerCells.size(); i++) {
			String key = headerCells.get(i).trim().toLowerCase(Locale.ROOT);
			if (!key.isEmpty()) {
				columnIndex.putIfAbsent(key, i);
			}
		}

		List<String> missingColumns = REQUIRED_CSV_COLUMNS.stream()
			.filter(col -> !columnIndex.containsKey(col))
			.toList();
		if (!missingColumns.isEmpty()) {
			return new CsvImportResult(
				0,
				0,
				List.of(new CsvImportError(
					headerRow.rowNumber(),
					"Missing required CSV column(s): " + String.join(", ", missingColumns)
				))
			);
		}

		int created = 0;
		int updated = 0;
		List<CsvImportError> errors = new ArrayList<>();

		for (int i = 1; i < rows.size(); i++) {
			ProductCsvHelper.ParsedRow row = rows.get(i);
			int rowNum = row.rowNumber();

			String rawSku = cellAt(row, columnIndex.get("sku"));
			String rawName = cellAt(row, columnIndex.get("name"));
			String rawCategory = cellAt(row, columnIndex.get("category"));
			String rawBrand = cellAt(row, columnIndex.get("brand"));
			String rawPrice = cellAt(row, columnIndex.get("pricebrl"));
			String rawStock = cellAt(row, columnIndex.get("stockquantity"));
			String rawActive = cellAt(row, columnIndex.get("active"));
			String rawDescription = cellAt(row, columnIndex.get("description"));

			if (rawSku == null || rawSku.isBlank()) {
				errors.add(new CsvImportError(rowNum, "SKU is required"));
				continue;
			}
			String sku = normalizeCode(rawSku);
			if (sku.length() > 64) {
				errors.add(new CsvImportError(rowNum, "SKU must be at most 64 characters"));
				continue;
			}

			if (rawName == null || rawName.isBlank()) {
				errors.add(new CsvImportError(rowNum, "Product name is required"));
				continue;
			}
			String name = rawName.trim();
			if (name.length() > 160) {
				errors.add(new CsvImportError(rowNum, "Product name must be at most 160 characters"));
				continue;
			}

			if (rawCategory == null || rawCategory.isBlank()) {
				errors.add(new CsvImportError(rowNum, "Category is required"));
				continue;
			}
			String category = normalizeCode(rawCategory);
			if (category.length() > 60) {
				errors.add(new CsvImportError(rowNum, "Category must be at most 60 characters"));
				continue;
			}

			String brand = trimToNull(rawBrand);
			if (brand != null && brand.length() > 120) {
				errors.add(new CsvImportError(rowNum, "Brand must be at most 120 characters"));
				continue;
			}

			String description = trimToNull(rawDescription);
			if (description != null && description.length() > 1000) {
				errors.add(new CsvImportError(rowNum, "Description must be at most 1000 characters"));
				continue;
			}

			BigDecimal priceBrl;
			if (rawPrice == null || rawPrice.isBlank()) {
				errors.add(new CsvImportError(rowNum, "Price (BRL) is required"));
				continue;
			}
			try {
				priceBrl = new BigDecimal(rawPrice.trim());
			} catch (NumberFormatException ex) {
				errors.add(new CsvImportError(rowNum, "Invalid priceBrl '" + rawPrice.trim() + "'"));
				continue;
			}
			if (priceBrl.compareTo(BigDecimal.ZERO) < 0) {
				errors.add(new CsvImportError(rowNum, "Price (BRL) must be zero or greater"));
				continue;
			}
			priceBrl = scalePrice(priceBrl);

			Integer stockQuantity;
			if (rawStock == null || rawStock.isBlank()) {
				errors.add(new CsvImportError(rowNum, "Stock quantity is required"));
				continue;
			}
			try {
				stockQuantity = Integer.valueOf(rawStock.trim());
			} catch (NumberFormatException ex) {
				errors.add(new CsvImportError(rowNum, "Invalid stockQuantity '" + rawStock.trim() + "'"));
				continue;
			}
			if (stockQuantity < 0) {
				errors.add(new CsvImportError(rowNum, "Stock quantity must be zero or greater"));
				continue;
			}

			Boolean parsedActive = null;
			if (rawActive != null && !rawActive.isBlank()) {
				String normalizedActive = rawActive.trim().toLowerCase(Locale.ROOT);
				if ("true".equals(normalizedActive)) {
					parsedActive = Boolean.TRUE;
				} else if ("false".equals(normalizedActive)) {
					parsedActive = Boolean.FALSE;
				} else {
					errors.add(new CsvImportError(rowNum, "Invalid active value '" + rawActive.trim() + "' (expected true or false)"));
					continue;
				}
			}

			Optional<Product> existingOpt = products.findBySkuIgnoreCase(sku);
			if (existingOpt.isPresent()) {
				Product existing = existingOpt.get();
				int previousStock = existing.getStockQuantity();
				existing.setSku(sku);
				existing.setName(name);
				existing.setCategory(category);
				existing.setBrand(brand);
				existing.setPriceBrl(priceBrl);
				existing.setStockQuantity(stockQuantity);
				existing.setDescription(description);
				if (parsedActive != null) {
					existing.setActive(parsedActive);
				}
				Product savedExisting = products.saveAndFlush(existing);
				if (savedExisting.getStockQuantity() <= LOW_STOCK_THRESHOLD
					&& savedExisting.getStockQuantity() < previousStock) {
					notifications.notifyLowStock(
						savedExisting.getId(),
						savedExisting.getSku(),
						savedExisting.getName(),
						savedExisting.getStockQuantity()
					);
				}
				updated++;
			} else {
				Product createdProduct = new Product(
					sku,
					name,
					description,
					category,
					brand,
					priceBrl,
					stockQuantity,
					parsedActive == null || parsedActive,
					creatorEmail
				);
				products.saveAndFlush(createdProduct);
				created++;
			}
		}

		if (created > 0 || updated > 0) {
			auditLogs.record(
				"PRODUCTS_CSV_IMPORTED",
				"PRODUCT",
				"BULK",
				"Imported products CSV: created=" + created + ", updated=" + updated + ", errors=" + errors.size()
			);
		}

		return new CsvImportResult(created, updated, errors);
	}

	@Transactional(readOnly = true)
	public ProductView findOne(Long id) {
		return products.findById(id)
			.map(ProductView::from)
			.orElseThrow(() -> new ProductNotFoundException(id));
	}

	public ProductView create(ProductInput input, String creatorEmail) {
		String sku = normalizeCode(input.sku());
		if (products.existsBySkuIgnoreCase(sku)) {
			throw new DuplicateSkuException(sku);
		}
		String category = normalizeCode(input.category());
		boolean active = input.active() == null || input.active();
		Product created = new Product(
			sku,
			input.name().trim(),
			trimToNull(input.description()),
			category,
			trimToNull(input.brand()),
			scalePrice(input.priceBrl()),
			input.stockQuantity(),
			active,
			creatorEmail
		);
		created.setImageUrl(trimToNull(input.imageUrl()));
		var saved = products.saveAndFlush(created);
		auditLogs.record(
			"PRODUCT_CREATED",
			"PRODUCT",
			saved.getId(),
			"Created product " + saved.getSku() + " (" + saved.getName() + ") — R$ "
				+ saved.getPriceBrl() + ", stock " + saved.getStockQuantity()
		);
		return ProductView.from(saved);
	}

	public ProductView update(Long id, ProductInput input) {
		Product target = products.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
		int previousStock = target.getStockQuantity();
		String sku = normalizeCode(input.sku());
		if (products.existsBySkuIgnoreCaseAndIdNot(sku, id)) {
			throw new DuplicateSkuException(sku);
		}
		target.setSku(sku);
		target.setName(input.name().trim());
		target.setDescription(trimToNull(input.description()));
		target.setCategory(normalizeCode(input.category()));
		target.setBrand(trimToNull(input.brand()));
		target.setPriceBrl(scalePrice(input.priceBrl()));
		target.setStockQuantity(input.stockQuantity());
		if (input.active() != null) {
			target.setActive(input.active());
		}
		target.setImageUrl(trimToNull(input.imageUrl()));
		var saved = products.saveAndFlush(target);
		auditLogs.record(
			"PRODUCT_UPDATED",
			"PRODUCT",
			saved.getId(),
			"Updated product " + saved.getSku() + " (" + saved.getName() + ") — R$ "
				+ saved.getPriceBrl() + ", stock " + saved.getStockQuantity() + ", active=" + saved.isActive()
		);
		if (saved.getStockQuantity() <= LOW_STOCK_THRESHOLD && saved.getStockQuantity() < previousStock) {
			notifications.notifyLowStock(
				saved.getId(),
				saved.getSku(),
				saved.getName(),
				saved.getStockQuantity()
			);
		}
		return ProductView.from(saved);
	}

	public ProductView uploadImage(Long id, MultipartFile file) {
		Product target = products.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
		if (file == null || file.isEmpty()) {
			throw new InvalidProductImageException("Image file is required");
		}
		if (file.getSize() > MAX_IMAGE_BYTES) {
			throw new InvalidProductImageException("Image file must be 5 MB or smaller");
		}
		String contentType = file.getContentType() != null
			? file.getContentType().trim().toLowerCase(Locale.ROOT)
			: "";
		String extension = ALLOWED_IMAGE_TYPES.get(contentType);
		if (extension == null) {
			throw new InvalidProductImageException("Unsupported image format. Allowed types: PNG, JPG, WEBP");
		}

		String filename = "product-" + id + "-" + UUID.randomUUID() + extension;
		Path destination = uploadDir.resolve(filename).normalize();
		if (!destination.startsWith(uploadDir)) {
			throw new InvalidProductImageException("Invalid upload destination");
		}
		try {
			Files.createDirectories(uploadDir);
			try (var inputStream = file.getInputStream()) {
				Files.copy(inputStream, destination, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException ex) {
			throw new IllegalStateException("Unable to store product image", ex);
		}

		target.setImageUrl("/uploads/" + filename);
		var saved = products.saveAndFlush(target);
		auditLogs.record(
			"PRODUCT_IMAGE_UPDATED",
			"PRODUCT",
			saved.getId(),
			"Updated image for product " + saved.getSku() + " (" + saved.getImageUrl() + ")"
		);
		return ProductView.from(saved);
	}

	public void delete(Long id) {
		Product target = products.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
		Long targetId = target.getId();
		String sku = target.getSku();
		String name = target.getName();
		products.delete(target);
		products.flush();
		auditLogs.record(
			"PRODUCT_DELETED",
			"PRODUCT",
			targetId,
			"Deleted product " + sku + " (" + name + ")"
		);
	}

	private static String normalizeCode(String raw) {
		return raw.trim().toUpperCase(Locale.ROOT);
	}

	private static String trimToNull(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static String normalizeFilter(String raw) {
		return trimToNull(raw);
	}

	private static BigDecimal scalePrice(BigDecimal price) {
		return price.setScale(2, RoundingMode.HALF_UP);
	}

	private static String cellAt(ProductCsvHelper.ParsedRow row, Integer index) {
		if (index == null || index < 0 || index >= row.cells().size()) {
			return null;
		}
		return row.cells().get(index);
	}
}
