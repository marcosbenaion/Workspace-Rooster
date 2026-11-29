package com.example.usercrud.rbac;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/roles")
public class RoleController {

	private final RoleService service;

	public RoleController(RoleService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("hasAnyAuthority('VIEW_USERS', 'MANAGE_ROLES')")
	public List<RoleView> list() {
		return service.listAll();
	}

	@GetMapping("/permissions")
	@PreAuthorize("hasAnyAuthority('VIEW_USERS', 'MANAGE_ROLES')")
	public List<PermissionView> permissions() {
		return service.listPermissions();
	}

	@PostMapping
	@PreAuthorize("hasAuthority('MANAGE_ROLES')")
	public ResponseEntity<RoleView> create(@Valid @RequestBody RoleInput input) {
		var created = service.create(input);
		return ResponseEntity.created(URI.create("/api/roles/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_ROLES')")
	public RoleView update(@PathVariable Long id, @Valid @RequestBody RoleInput input) {
		return service.update(id, input);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_ROLES')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		service.delete(id);
		return ResponseEntity.noContent().build();
	}
}
