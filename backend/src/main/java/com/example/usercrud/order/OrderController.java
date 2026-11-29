package com.example.usercrud.order;

import com.example.usercrud.rbac.Permission;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

	private final OrderService service;

	public OrderController(OrderService service) {
		this.service = service;
	}

	@GetMapping
	public List<OrderView> list(Authentication authentication) {
		String callerEmail = extractEmail(authentication);
		boolean canManageOrders = authentication.getAuthorities().stream()
			.anyMatch(auth -> Permission.MANAGE_ORDERS.name().equals(auth.getAuthority()));
		return service.list(callerEmail, canManageOrders);
	}

	@GetMapping(value = "/{id}/receipt.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<byte[]> downloadReceipt(
		@PathVariable Long id,
		Authentication authentication
	) {
		String callerEmail = extractEmail(authentication);
		boolean canManageOrders = authentication.getAuthorities().stream()
			.anyMatch(auth -> Permission.MANAGE_ORDERS.name().equals(auth.getAuthority()));
		byte[] pdf = service.generateReceiptPdf(id, callerEmail, canManageOrders);
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.APPLICATION_PDF);
		headers.setContentDisposition(
			ContentDisposition.attachment().filename("order-" + id + ".pdf").build()
		);
		return ResponseEntity.ok().headers(headers).body(pdf);
	}

	@PostMapping
	public ResponseEntity<OrderView> create(
		@Valid @RequestBody OrderCreateInput input,
		Authentication authentication
	) {
		String buyerEmail = extractEmail(authentication);
		OrderView created = service.create(input, buyerEmail);
		return ResponseEntity.created(URI.create("/api/orders/" + created.id())).body(created);
	}

	@PatchMapping("/{id}/status")
	@PreAuthorize("hasAuthority('MANAGE_ORDERS')")
	public OrderView updateStatus(
		@PathVariable Long id,
		@Valid @RequestBody OrderStatusUpdateInput input
	) {
		return service.updateStatus(id, input.status());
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
