package com.example.usercrud.product;

import jakarta.validation.Valid;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/products")
public class ProductController {

	private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

	private final ProductService service;

	public ProductController(ProductService service) {
		this.service = service;
	}

	@GetMapping
	public Page<ProductView> list(
		@RequestParam(required = false) String search,
		@RequestParam(required = false) String category,
		@PageableDefault(size = 10, sort = {"createdAt", "id"}, direction = Sort.Direction.DESC) Pageable pageable
	) {
		return service.list(search, category, pageable);
	}

	@GetMapping("/summary")
	public ProductSummaryView summary() {
		return service.summary();
	}

	@GetMapping("/export/csv")
	public ResponseEntity<String> exportCsv(
		@RequestParam(required = false) String search,
		@RequestParam(required = false) String category
	) {
		String csv = service.exportCsv(search, category);
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(TEXT_CSV_UTF8);
		headers.setContentDisposition(ContentDisposition.attachment().filename("products.csv").build());
		return ResponseEntity.ok().headers(headers).body(csv);
	}

	@PostMapping(value = "/import/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAuthority('MANAGE_PRODUCTS')")
	public CsvImportResult importCsv(
		@RequestParam("file") MultipartFile file,
		Authentication authentication
	) {
		return service.importCsv(file, extractEmail(authentication));
	}

	@GetMapping("/{id}")
	public ProductView get(@PathVariable Long id) {
		return service.findOne(id);
	}

	@PostMapping
	@PreAuthorize("hasAuthority('MANAGE_PRODUCTS')")
	public ResponseEntity<ProductView> create(
		@Valid @RequestBody ProductInput input,
		Authentication authentication
	) {
		String creatorEmail = extractEmail(authentication);
		var created = service.create(input, creatorEmail);
		return ResponseEntity.created(URI.create("/api/products/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_PRODUCTS')")
	public ProductView update(@PathVariable Long id, @Valid @RequestBody ProductInput input) {
		return service.update(id, input);
	}

	@PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAuthority('MANAGE_PRODUCTS')")
	public ProductView uploadImage(
		@PathVariable Long id,
		@RequestParam("file") MultipartFile file
	) {
		return service.uploadImage(id, file);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_PRODUCTS')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		service.delete(id);
		return ResponseEntity.noContent().build();
	}

	private static String extractEmail(Authentication authentication) {
		if (authentication.getPrincipal() instanceof Jwt jwt) {
			String email = jwt.getClaimAsString("email");
			if (email != null && !email.isBlank()) {
				return email;
			}
		}
		return authentication.getName();
	}
}
