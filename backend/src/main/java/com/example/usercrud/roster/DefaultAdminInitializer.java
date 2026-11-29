package com.example.usercrud.roster;

import com.example.usercrud.product.Product;
import com.example.usercrud.product.ProductRepository;
import com.example.usercrud.rbac.Permission;
import com.example.usercrud.rbac.Role;
import com.example.usercrud.rbac.RoleRepository;
import com.example.usercrud.rbac.RoleService;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ensures default RBAC roles (ADMIN, STANDARD_USER) and default accounts exist in H2 on startup.
 * Idempotent: skips insertion if already present and migrates older schemas smoothly.
 */
@Component
public class DefaultAdminInitializer implements CommandLineRunner {

	public static final String DEFAULT_ADMIN_NAME = "System Admin";
	public static final String DEFAULT_ADMIN_EMAIL = "admin@local.dev";
	public static final String DEFAULT_ADMIN_PASSWORD = "admin123";

	public static final String DEFAULT_USER_NAME = "Standard User";
	public static final String DEFAULT_USER_EMAIL = "user@local.dev";
	public static final String DEFAULT_USER_PASSWORD = "user123";

	private static final Logger log = LoggerFactory.getLogger(DefaultAdminInitializer.class);

	private final RosterMemberRepository members;
	private final RoleRepository roles;
	private final ProductRepository products;
	private final PasswordEncoder passwordEncoder;
	private final JdbcTemplate jdbcTemplate;

	public DefaultAdminInitializer(
		RosterMemberRepository members,
		RoleRepository roles,
		ProductRepository products,
		PasswordEncoder passwordEncoder,
		JdbcTemplate jdbcTemplate
	) {
		this.members = members;
		this.roles = roles;
		this.products = products;
		this.passwordEncoder = passwordEncoder;
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional
	public void run(String... args) {
		migrateLegacyTierColumn();
		migratePermissionColumnType();

		Role adminRole = ensureRole(
			RoleService.ADMIN_ROLE,
			"Full administrative access to users, roles, and products",
			true,
			EnumSet.allOf(Permission.class)
		);
		Role standardRole = ensureRole(
			RoleService.STANDARD_USER_ROLE,
			"Read-only access to the workspace user directory",
			false,
			EnumSet.of(Permission.VIEW_USERS)
		);
		ensureRole(
			RoleService.PRODUCT_MANAGER_ROLE,
			"View user directory and manage workspace products, inventory, and orders",
			false,
			EnumSet.of(Permission.VIEW_USERS, Permission.MANAGE_PRODUCTS, Permission.MANAGE_ORDERS)
		);

		ensureMember(DEFAULT_ADMIN_NAME, DEFAULT_ADMIN_EMAIL, adminRole, DEFAULT_ADMIN_PASSWORD, true);
		ensureMember(DEFAULT_USER_NAME, DEFAULT_USER_EMAIL, standardRole, DEFAULT_USER_PASSWORD, false);
		ensureSampleProducts();
	}

	private void migrateLegacyTierColumn() {
		try {
			jdbcTemplate.execute("ALTER TABLE roster_members DROP COLUMN IF EXISTS tier");
		} catch (Exception ignored) {
			// Fresh database or column already dropped.
		}
	}

	private void migratePermissionColumnType() {
		try {
			jdbcTemplate.execute("ALTER TABLE role_permissions ALTER COLUMN permission VARCHAR(64) NOT NULL");
		} catch (Exception ignored) {
			// Fresh database or column already migrated.
		}
	}

	private Role ensureRole(String name, String description, boolean systemProtected, Set<Permission> defaultPermissions) {
		var existing = roles.findByNameIgnoreCase(name);
		if (existing.isEmpty()) {
			var saved = roles.saveAndFlush(new Role(name, description, systemProtected, defaultPermissions));
			log.info("Seeded default role '{}' with permissions {}", name, defaultPermissions);
			return saved;
		}
		var role = existing.get();
		boolean changed = false;
		if (systemProtected && !role.isSystemProtected()) {
			role.setSystemProtected(true);
			changed = true;
		}
		if (RoleService.ADMIN_ROLE.equalsIgnoreCase(name)) {
			for (Permission required : List.of(
				Permission.MANAGE_USERS,
				Permission.MANAGE_ROLES,
				Permission.MANAGE_ORDERS,
				Permission.VIEW_AUDIT_LOGS
			)) {
				if (!role.getPermissions().contains(required)) {
					role.getPermissions().add(required);
					changed = true;
				}
			}
		}
		return changed ? roles.saveAndFlush(role) : role;
	}

	private void ensureMember(
		String name,
		String email,
		Role defaultRole,
		String rawPassword,
		boolean requireDefaultRole
	) {
		var existing = members.findByWorkEmailIgnoreCase(email);
		if (existing.isEmpty()) {
			members.saveAndFlush(
				new RosterMember(name, email, Set.of(defaultRole), passwordEncoder.encode(rawPassword))
			);
			log.info("Seeded default user '{}' ({}) with role {}", name, email, defaultRole.getName());
			return;
		}
		var member = existing.get();
		boolean changed = false;
		if (member.getPasswordHash() == null || member.getPasswordHash().isBlank()) {
			member.setPasswordHash(passwordEncoder.encode(rawPassword));
			changed = true;
		}
		if (member.getRoles().isEmpty() || (requireDefaultRole && !member.getRoles().contains(defaultRole))) {
			member.getRoles().add(defaultRole);
			changed = true;
		}
		if (changed) {
			members.saveAndFlush(member);
			log.info("Updated seeded user '{}' roles/credentials", email);
		}
	}

	private void ensureSampleProducts() {
		if (products.count() > 0) {
			return;
		}
		List<Product> samples = List.of(
			new Product(
				"TOY-BLK-001",
				"Modular Robotics Building Set",
				"320-piece STEM snap-together robotics kit for ages 8+.",
				"TOYS",
				"BrinkTech",
				new BigDecimal("249.90"),
				34,
				true,
				DEFAULT_ADMIN_EMAIL
			),
			new Product(
				"AUTO-DASH-204",
				"Full HD Dual-Lens Dashcam",
				"1080p front and rear cabin camera with night vision and loop recording.",
				"AUTOMOTIVE",
				"ViaSafe",
				new BigDecimal("489.00"),
				18,
				true,
				DEFAULT_ADMIN_EMAIL
			),
			new Product(
				"FOOD-COF-012",
				"Single-Origin Cerrado Specialty Coffee 1kg",
				"Medium-roast whole Arabica beans with chocolate and caramel notes.",
				"FOOD_AND_BEVERAGE",
				"Fazenda Alta",
				new BigDecimal("89.50"),
				65,
				true,
				DEFAULT_ADMIN_EMAIL
			),
			new Product(
				"ELEC-ANC-510",
				"Wireless ANC Over-Ear Headphones",
				"Bluetooth 5.3 active noise-cancelling headphones with 40-hour battery.",
				"ELECTRONICS",
				"Sonora Pro",
				new BigDecimal("799.90"),
				22,
				true,
				DEFAULT_ADMIN_EMAIL
			)
		);
		products.saveAllAndFlush(samples);
		log.info("Seeded {} sample products", samples.size());
	}
}
