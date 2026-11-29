package com.example.usercrud.roster;

import com.example.usercrud.rbac.Permission;
import com.example.usercrud.rbac.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "roster_members")
public class RosterMember {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@NotBlank
	@Column(name = "display_name", nullable = false, length = 120)
	private String displayName;

	@NotBlank
	@Email
	@Column(name = "work_email", nullable = false, unique = true, length = 255)
	private String workEmail;

	@ManyToMany(fetch = FetchType.EAGER)
	@JoinTable(
		name = "roster_member_roles",
		joinColumns = @JoinColumn(name = "member_id"),
		inverseJoinColumns = @JoinColumn(name = "role_id")
	)
	private Set<Role> roles = new LinkedHashSet<>();

	@Column(name = "password_hash", length = 100)
	private String passwordHash;

	protected RosterMember() {
	}

	public RosterMember(String displayName, String workEmail, Set<Role> roles) {
		this(displayName, workEmail, roles, null);
	}

	public RosterMember(String displayName, String workEmail, Set<Role> roles, String passwordHash) {
		this.displayName = displayName;
		this.workEmail = workEmail;
		setRoles(roles);
		this.passwordHash = passwordHash;
	}

	public Long getId() {
		return id;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		this.displayName = displayName;
	}

	public String getWorkEmail() {
		return workEmail;
	}

	public void setWorkEmail(String workEmail) {
		this.workEmail = workEmail;
	}

	public Set<Role> getRoles() {
		return roles;
	}

	public void setRoles(Set<Role> roles) {
		this.roles.clear();
		if (roles != null) {
			this.roles.addAll(roles);
		}
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public List<String> roleNames() {
		return roles.stream()
			.map(Role::getName)
			.sorted()
			.toList();
	}

	public List<String> flattenedPermissions() {
		return roles.stream()
			.flatMap(role -> role.getPermissions().stream())
			.distinct()
			.sorted(Comparator.comparingInt(Enum::ordinal))
			.map(Permission::name)
			.toList();
	}
}
