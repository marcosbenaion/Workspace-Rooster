package com.example.usercrud.web;

import com.example.usercrud.account.InvalidCurrentPasswordException;
import com.example.usercrud.order.InsufficientStockException;
import com.example.usercrud.order.InvalidOrderTransitionException;
import com.example.usercrud.order.OrderException;
import com.example.usercrud.order.OrderNotFoundException;
import com.example.usercrud.order.ProductInactiveException;
import com.example.usercrud.product.DuplicateSkuException;
import com.example.usercrud.product.InvalidProductImageException;
import com.example.usercrud.product.ProductException;
import com.example.usercrud.product.ProductNotFoundException;
import com.example.usercrud.rbac.DuplicateRoleNameException;
import com.example.usercrud.rbac.ProtectedRoleException;
import com.example.usercrud.rbac.RbacException;
import com.example.usercrud.rbac.RoleInUseException;
import com.example.usercrud.rbac.RoleNotFoundException;
import com.example.usercrud.roster.DuplicateWorkEmailException;
import com.example.usercrud.roster.ProtectedMemberException;
import com.example.usercrud.roster.RosterException;
import com.example.usercrud.roster.RosterMemberNotFoundException;
import com.example.usercrud.security.InvalidRefreshTokenException;
import com.example.usercrud.security.SessionNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(RosterException.class)
	public ResponseEntity<ApiError> handleRoster(RosterException ex, HttpServletRequest request) {
		HttpStatus status = switch (ex) {
			case RosterMemberNotFoundException notFound -> HttpStatus.NOT_FOUND;
			case DuplicateWorkEmailException duplicate -> HttpStatus.CONFLICT;
			case ProtectedMemberException protectedMember -> HttpStatus.CONFLICT;
		};
		return build(status, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(RbacException.class)
	public ResponseEntity<ApiError> handleRbac(RbacException ex, HttpServletRequest request) {
		HttpStatus status = switch (ex) {
			case RoleNotFoundException notFound -> HttpStatus.NOT_FOUND;
			case DuplicateRoleNameException duplicate -> HttpStatus.CONFLICT;
			case RoleInUseException inUse -> HttpStatus.CONFLICT;
			case ProtectedRoleException protectedRole -> HttpStatus.CONFLICT;
		};
		return build(status, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(ProductException.class)
	public ResponseEntity<ApiError> handleProduct(ProductException ex, HttpServletRequest request) {
		HttpStatus status = switch (ex) {
			case ProductNotFoundException notFound -> HttpStatus.NOT_FOUND;
			case DuplicateSkuException duplicate -> HttpStatus.CONFLICT;
			case InvalidProductImageException invalidImage -> HttpStatus.BAD_REQUEST;
		};
		return build(status, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(OrderException.class)
	public ResponseEntity<ApiError> handleOrder(OrderException ex, HttpServletRequest request) {
		HttpStatus status = switch (ex) {
			case OrderNotFoundException notFound -> HttpStatus.NOT_FOUND;
			case InsufficientStockException insufficient -> HttpStatus.CONFLICT;
			case ProductInactiveException inactive -> HttpStatus.CONFLICT;
			case InvalidOrderTransitionException invalid -> HttpStatus.CONFLICT;
		};
		return build(status, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(InvalidCurrentPasswordException.class)
	public ResponseEntity<ApiError> handleInvalidCurrentPassword(
		InvalidCurrentPasswordException ex,
		HttpServletRequest request
	) {
		return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request, Map.of("currentPassword", ex.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
		Map<String, String> fields = new LinkedHashMap<>();
		ex.getBindingResult().getFieldErrors()
			.forEach(fe -> fields.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
		return build(HttpStatus.BAD_REQUEST, "Validation failed", request, fields);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Malformed request body", request, Map.of());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST,
			"Invalid value '" + ex.getValue() + "' for parameter '" + ex.getName() + "'", request, Map.of());
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<ApiError> handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
		return build(HttpStatus.BAD_REQUEST, "Uploaded file exceeds the maximum allowed size of 5 MB", request, Map.of());
	}

	@ExceptionHandler(BadCredentialsException.class)
	public ResponseEntity<ApiError> handleBadCredentials(BadCredentialsException ex, HttpServletRequest request) {
		return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(InvalidRefreshTokenException.class)
	public ResponseEntity<ApiError> handleInvalidRefreshToken(
		InvalidRefreshTokenException ex,
		HttpServletRequest request
	) {
		return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request, Map.of());
	}

	@ExceptionHandler(SessionNotFoundException.class)
	public ResponseEntity<ApiError> handleSessionNotFound(
		SessionNotFoundException ex,
		HttpServletRequest request
	) {
		return build(HttpStatus.NOT_FOUND, ex.getMessage(), request, Map.of());
	}

	/** Safety net for concurrent inserts racing past unique-constraint pre-checks. */
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ApiError> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
		return build(HttpStatus.CONFLICT, "Resource violates a uniqueness constraint", request, Map.of());
	}

	private static ResponseEntity<ApiError> build(HttpStatus status, String message,
			HttpServletRequest request, Map<String, String> fieldErrors) {
		var body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(),
			message, request.getRequestURI(), fieldErrors);
		return ResponseEntity.status(status).body(body);
	}
}
