package com.example.usercrud.roster;

import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
public class RosterMemberController {

	private final RosterMemberService service;

	public RosterMemberController(RosterMemberService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("hasAnyAuthority('VIEW_USERS', 'MANAGE_USERS')")
	public Page<RosterMemberView> list(
		@RequestParam(required = false) String search,
		@PageableDefault(size = 10, sort = "id", direction = Sort.Direction.ASC) Pageable pageable
	) {
		return service.list(search, pageable);
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAnyAuthority('VIEW_USERS', 'MANAGE_USERS')")
	public RosterMemberView get(@PathVariable Long id) {
		return service.findOne(id);
	}

	@PostMapping
	@PreAuthorize("hasAuthority('MANAGE_USERS')")
	public ResponseEntity<RosterMemberView> create(@Valid @RequestBody RosterMemberInput input) {
		var created = service.create(input);
		return ResponseEntity.created(URI.create("/api/users/" + created.id())).body(created);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_USERS')")
	public RosterMemberView update(@PathVariable Long id, @Valid @RequestBody RosterMemberInput input) {
		return service.update(id, input);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('MANAGE_USERS')")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		service.delete(id);
		return ResponseEntity.noContent().build();
	}
}
