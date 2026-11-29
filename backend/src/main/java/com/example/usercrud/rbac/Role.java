package com.example.usercrud.rbac;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Entity
@Table(name = "roles")
public class Role {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@NotBlank
	@Column(name = "name", nullable = false, unique = true, length = 64)
	private String name;

	@Column(name = "description", length = 255)
	private String description;

	@Column(name = "system_protected", nullable = false)
	private boolean systemProtected;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "role_permissions", joinColumns = @JoinColumn(name = "role_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "permission", nullable = false, length = 64, columnDefinition = "varchar(64)")
	private Set<Permission> permissions = new LinkedHashSet<>();

	protected Role() {
	}

	public Role(String name, String description, boolean systemProtected, Set<Permission> permissions) {
		this.name = name;
		this.description = description;
		this.systemProtected = systemProtected;
		setPermissions(permissions);
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public boolean isSystemProtected() {
		return systemProtected;
	}

	public void setSystemProtected(boolean systemProtected) {
		this.systemProtected = systemProtected;
	}

	public Set<Permission> getPermissions() {
		return permissions;
	}

	public void setPermissions(Set<Permission> permissions) {
		this.permissions.clear();
		if (permissions != null) {
			this.permissions.addAll(permissions);
		}
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof Role other)) return false;
		if (name == null || other.name == null) return false;
		return name.equalsIgnoreCase(other.name);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(name == null ? null : name.toLowerCase(Locale.ROOT));
	}
}
