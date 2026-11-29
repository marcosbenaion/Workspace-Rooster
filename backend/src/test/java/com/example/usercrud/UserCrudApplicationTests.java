package com.example.usercrud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.order.OrderRepository;
import com.example.usercrud.product.ProductRepository;
import com.example.usercrud.rbac.Permission;
import com.example.usercrud.rbac.RoleRepository;
import com.example.usercrud.rbac.RoleService;
import com.example.usercrud.roster.DefaultAdminInitializer;
import com.example.usercrud.roster.RosterMemberRepository;
import com.example.usercrud.security.RefreshToken;
import com.example.usercrud.security.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:test_rbac_roster;DB_CLOSE_DELAY=-1")
class UserCrudApplicationTests {

	private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\":\"([^\"]+)\"");
	private static final Pattern REFRESH_TOKEN_PATTERN = Pattern.compile("\"refreshToken\":\"([^\"]+)\"");
	private static final Pattern ID_PATTERN = Pattern.compile("\"id\":(\\d+)");

	@Autowired
	private RosterMemberRepository memberRepository;

	@Autowired
	private RoleRepository roleRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private RefreshTokenRepository refreshTokenRepository;

	@Autowired
	private DefaultAdminInitializer defaultAdminInitializer;

	@Autowired
	private AuditLogService auditLogService;

	@Autowired
	private WebApplicationContext context;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
			.apply(springSecurity())
			.build();
	}

	@Test
	void defaultRolesAndUsersAreSeededIdempotently() {
		var adminRole = roleRepository.findByNameIgnoreCase(RoleService.ADMIN_ROLE).orElseThrow();
		assertThat(adminRole.isSystemProtected()).isTrue();
		assertThat(adminRole.getPermissions()).containsExactlyInAnyOrder(Permission.values());

		var standardRole = roleRepository.findByNameIgnoreCase(RoleService.STANDARD_USER_ROLE).orElseThrow();
		assertThat(standardRole.isSystemProtected()).isFalse();
		assertThat(standardRole.getPermissions()).containsExactly(Permission.VIEW_USERS);

		var pmRole = roleRepository.findByNameIgnoreCase(RoleService.PRODUCT_MANAGER_ROLE).orElseThrow();
		assertThat(pmRole.isSystemProtected()).isFalse();
		assertThat(pmRole.getPermissions()).containsExactlyInAnyOrder(
			Permission.VIEW_USERS,
			Permission.MANAGE_PRODUCTS,
			Permission.MANAGE_ORDERS
		);

		assertThat(productRepository.count()).isEqualTo(4);

		var admin = memberRepository.findByWorkEmailIgnoreCase(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL).orElseThrow();
		assertThat(admin.getDisplayName()).isEqualTo(DefaultAdminInitializer.DEFAULT_ADMIN_NAME);
		assertThat(admin.roleNames()).containsExactly(RoleService.ADMIN_ROLE);
		assertThat(admin.getPasswordHash()).isNotBlank();

		var user = memberRepository.findByWorkEmailIgnoreCase(DefaultAdminInitializer.DEFAULT_USER_EMAIL).orElseThrow();
		assertThat(user.getDisplayName()).isEqualTo(DefaultAdminInitializer.DEFAULT_USER_NAME);
		assertThat(user.roleNames()).containsExactly(RoleService.STANDARD_USER_ROLE);
		assertThat(user.getPasswordHash()).isNotBlank();

		// Subsequent runs must not duplicate roles or accounts.
		defaultAdminInitializer.run();
		defaultAdminInitializer.run();

		assertThat(roleRepository.findAll().stream()
			.filter(r -> RoleService.ADMIN_ROLE.equalsIgnoreCase(r.getName())).count()).isEqualTo(1);
		assertThat(roleRepository.findAll().stream()
			.filter(r -> RoleService.STANDARD_USER_ROLE.equalsIgnoreCase(r.getName())).count()).isEqualTo(1);
		assertThat(roleRepository.findAll().stream()
			.filter(r -> RoleService.PRODUCT_MANAGER_ROLE.equalsIgnoreCase(r.getName())).count()).isEqualTo(1);
		assertThat(productRepository.count()).isEqualTo(4);
		assertThat(memberRepository.findAll().stream()
			.filter(m -> DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL.equalsIgnoreCase(m.getWorkEmail())).count()).isEqualTo(1);
		assertThat(memberRepository.findAll().stream()
			.filter(m -> DefaultAdminInitializer.DEFAULT_USER_EMAIL.equalsIgnoreCase(m.getWorkEmail())).count()).isEqualTo(1);
	}

	@Test
	void unauthenticatedAndInvalidLoginAreRejected() throws Exception {
		mockMvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/roles")).andExpect(status().isUnauthorized());

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"admin@local.dev\",\"password\":\"wrongpass\"}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.status").value(401))
			.andExpect(jsonPath("$.message").value("Invalid email or password"));
	}

	@Test
	void standardUserCanReadButGetsForbiddenOnUserAndRoleMutations() throws Exception {
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		mockMvc.perform(get("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(content().string(not(containsString("passwordHash"))));

		mockMvc.perform(get("/api/roles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk());

		mockMvc.perform(get("/api/roles/permissions")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[*].name", containsInAnyOrder(
				"VIEW_USERS",
				"MANAGE_USERS",
				"MANAGE_ROLES",
				"MANAGE_PRODUCTS",
				"MANAGE_ORDERS",
				"VIEW_AUDIT_LOGS"
			)));

		var standardRole = roleRepository.findByNameIgnoreCase(RoleService.STANDARD_USER_ROLE).orElseThrow();
		var admin = memberRepository.findByWorkEmailIgnoreCase(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL).orElseThrow();

		mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Blocked\",\"workEmail\":\"blocked@example.com\",\"roleIds\":[" + standardRole.getId() + "]}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(put("/api/users/{id}", admin.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Blocked\",\"workEmail\":\"admin@local.dev\",\"roleIds\":[" + standardRole.getId() + "]}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/users/{id}", admin.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/roles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"BLOCKED_ROLE\",\"description\":\"No\",\"permissions\":[\"VIEW_USERS\"]}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(put("/api/roles/{id}", standardRole.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"STANDARD_USER\",\"description\":\"No\",\"permissions\":[\"VIEW_USERS\"]}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/roles/{id}", standardRole.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isForbidden());
	}

	@Test
	void adminProtectionRulesAndCustomRoleAssignmentWorkEndToEnd() throws Exception {
		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);

		var adminRole = roleRepository.findByNameIgnoreCase(RoleService.ADMIN_ROLE).orElseThrow();
		var standardRole = roleRepository.findByNameIgnoreCase(RoleService.STANDARD_USER_ROLE).orElseThrow();
		var admin = memberRepository.findByWorkEmailIgnoreCase(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL).orElseThrow();

		// 1. admin@local.dev cannot lose the ADMIN role.
		mockMvc.perform(put("/api/users/{id}", admin.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"System Admin\",\"workEmail\":\"admin@local.dev\",\"roleIds\":[" + standardRole.getId() + "]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message", containsString("ADMIN role cannot be unassigned")));

		// 2. admin@local.dev cannot be deleted.
		mockMvc.perform(delete("/api/users/{id}", admin.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isConflict());

		// 3. ADMIN role cannot be deleted or stripped of MANAGE_USERS / MANAGE_ROLES.
		mockMvc.perform(delete("/api/roles/{id}", adminRole.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isConflict());

		mockMvc.perform(put("/api/roles/{id}", adminRole.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"ADMIN\",\"description\":\"Admin\",\"permissions\":[\"VIEW_USERS\"]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message", containsString("Core ADMIN permissions")));

		// 4. Create custom role CATALOG_AUDITOR (VIEW_USERS + MANAGE_PRODUCTS).
		String createdRoleBody = mockMvc.perform(post("/api/roles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"CATALOG_AUDITOR\",\"description\":\"Audits products\",\"permissions\":[\"VIEW_USERS\",\"MANAGE_PRODUCTS\"]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.name").value("CATALOG_AUDITOR"))
			.andExpect(jsonPath("$.systemProtected").value(false))
			.andExpect(jsonPath("$.permissions", containsInAnyOrder("VIEW_USERS", "MANAGE_PRODUCTS")))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long pmRoleId = extractId(createdRoleBody);

		// 5. Assign CATALOG_AUDITOR to a new user and verify permissions flatten cleanly.
		String createdUserBody = mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Pat Manager\",\"workEmail\":\"pat.pm@example.com\",\"roleIds\":[" + pmRoleId + "],\"password\":\"pmpass123\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.roles[0].name").value("CATALOG_AUDITOR"))
			.andExpect(jsonPath("$.permissions", containsInAnyOrder("VIEW_USERS", "MANAGE_PRODUCTS")))
			.andExpect(jsonPath("$.passwordHash").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long pmUserId = extractId(createdUserBody);

		// 6. Deleting an in-use role returns 409 Conflict.
		mockMvc.perform(delete("/api/roles/{id}", pmRoleId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message", containsString("currently assigned")));

		// 7. Delete user first, then unused custom role succeeds with 204 No Content.
		mockMvc.perform(delete("/api/users/{id}", pmUserId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());

		mockMvc.perform(delete("/api/roles/{id}", pmRoleId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());
	}

	@Test
	void productsCatalogAuthAndCrudRulesWorkEndToEnd() throws Exception {
		mockMvc.perform(get("/api/products")).andExpect(status().isUnauthorized());

		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		String listBody = mockMvc.perform(get("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(4))
			.andExpect(jsonPath("$.totalElements").value(4))
			.andExpect(jsonPath("$.totalPages").value(1))
			.andExpect(jsonPath("$.number").value(0))
			.andExpect(jsonPath("$.size").value(10))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long firstId = extractId(listBody);

		mockMvc.perform(get("/api/products/{id}", firstId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(firstId));

		mockMvc.perform(get("/api/products")
				.param("category", "FOOD_AND_BEVERAGE")
				.param("search", "Coffee")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].sku").value("FOOD-COF-012"));

		mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"HOME-LMP-001\",\"name\":\"Desk Lamp\",\"category\":\"HOME\",\"priceBrl\":129.90,\"stockQuantity\":10}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(put("/api/products/{id}", firstId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"HOME-LMP-001\",\"name\":\"Desk Lamp\",\"category\":\"HOME\",\"priceBrl\":129.90,\"stockQuantity\":10}"))
			.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/products/{id}", firstId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isForbidden());

		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);

		String createdProductBody = mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"home-lmp-009\",\"name\":\"Warm Desk Lamp\",\"description\":\"LED aluminum lamp\",\"category\":\"home\",\"brand\":\"Lumi\",\"priceBrl\":159.90,\"stockQuantity\":15,\"active\":true}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.sku").value("HOME-LMP-009"))
			.andExpect(jsonPath("$.category").value("HOME"))
			.andExpect(jsonPath("$.createdBy").value(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL))
			.andExpect(jsonPath("$.createdAt").isNotEmpty())
			.andExpect(jsonPath("$.updatedAt").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long createdProductId = extractId(createdProductBody);

		mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"HOME-LMP-009\",\"name\":\"Duplicate SKU\",\"category\":\"HOME\",\"priceBrl\":99.00,\"stockQuantity\":5}"))
			.andExpect(status().isConflict());

		mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"\",\"name\":\"\",\"category\":\"\",\"priceBrl\":-1,\"stockQuantity\":-2}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.sku").isNotEmpty())
			.andExpect(jsonPath("$.fieldErrors.priceBrl").isNotEmpty());

		mockMvc.perform(put("/api/products/{id}", createdProductId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"HOME-LMP-009\",\"name\":\"Warm Desk Lamp Pro\",\"description\":\"Updated\",\"category\":\"HOME\",\"brand\":\"Lumi\",\"priceBrl\":189.90,\"stockQuantity\":12,\"active\":false}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Warm Desk Lamp Pro"))
			.andExpect(jsonPath("$.active").value(false))
			.andExpect(jsonPath("$.createdBy").value(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL));

		mockMvc.perform(delete("/api/products/{id}", createdProductId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/products/{id}", createdProductId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNotFound());
	}

	@Test
	void ordersWorkflowStockDeductionAndCancellationWorkEndToEnd() throws Exception {
		mockMvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());

		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		String productBody = mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"ORD-TST-001\",\"name\":\"Mechanical Keyboard\",\"category\":\"ELECTRONICS\",\"priceBrl\":150.00,\"stockQuantity\":5,\"active\":true}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long productId = extractId(productBody);

		// Standard user places an order for 3 units -> 201 Created, server computes total (450.00), stock becomes 2.
		String userOrderBody = mockMvc.perform(post("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":3}]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.buyerEmail").value(DefaultAdminInitializer.DEFAULT_USER_EMAIL))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.totalBrl").value(450.00))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].quantity").value(3))
			.andExpect(jsonPath("$.items[0].productNameSnapshot").value("Mechanical Keyboard"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long userOrderId = extractId(userOrderBody);

		assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(2);

		// Ordering more than remaining stock (3 > 2) returns 409 Conflict and leaves stock unchanged.
		mockMvc.perform(post("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":3}]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.message", containsString("Insufficient stock")));

		assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(2);

		// Admin places a separate order for 1 unit -> stock becomes 1.
		String adminOrderBody = mockMvc.perform(post("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.buyerEmail").value(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL))
			.andReturn()
			.getResponse()
			.getContentAsString();
		long adminOrderId = extractId(adminOrderBody);

		assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(1);

		// Standard user only sees their own orders; admin sees all orders.
		mockMvc.perform(get("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(userOrderId));

		mockMvc.perform(get("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2));

		// Standard user cannot change order status.
		mockMvc.perform(patch("/api/orders/{id}/status", userOrderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"APPROVED\"}"))
			.andExpect(status().isForbidden());

		// Admin approves and marks shipped.
		mockMvc.perform(patch("/api/orders/{id}/status", userOrderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"APPROVED\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPROVED"));

		mockMvc.perform(patch("/api/orders/{id}/status", userOrderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"SHIPPED\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SHIPPED"));

		// Admin cancels their own pending order -> stock restored from 1 back to 2.
		mockMvc.perform(patch("/api/orders/{id}/status", adminOrderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"CANCELLED\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"));

		assertThat(productRepository.findById(productId).orElseThrow().getStockQuantity()).isEqualTo(2);

		// Transitioning an already cancelled order returns 409 Conflict.
		mockMvc.perform(patch("/api/orders/{id}/status", adminOrderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"APPROVED\"}"))
			.andExpect(status().isConflict());
	}

	@Test
	void auditTrailRecordsMutationsAndEnforcesViewAuditLogsPermission() throws Exception {
		mockMvc.perform(get("/api/audit-logs")).andExpect(status().isUnauthorized());

		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);
		mockMvc.perform(get("/api/audit-logs")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isForbidden());

		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);

		// Role create, update, and later delete
		String roleBody = mockMvc.perform(post("/api/roles")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"AUDIT_TEST_ROLE\",\"description\":\"Initial\",\"permissions\":[\"VIEW_USERS\"]}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long roleId = extractId(roleBody);

		mockMvc.perform(put("/api/roles/{id}", roleId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"AUDIT_TEST_ROLE\",\"description\":\"Updated\",\"permissions\":[\"VIEW_USERS\",\"VIEW_AUDIT_LOGS\"]}"))
			.andExpect(status().isOk());

		// User create, update, delete
		String userBody = mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Audit User\",\"workEmail\":\"audit.user@example.com\",\"roleIds\":[" + roleId + "],\"password\":\"audit123\"}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long userId = extractId(userBody);

		mockMvc.perform(put("/api/users/{id}", userId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Audit User Updated\",\"workEmail\":\"audit.user@example.com\",\"roleIds\":[" + roleId + "]}"))
			.andExpect(status().isOk());

		// Product create, update, delete
		String productBody = mockMvc.perform(post("/api/products")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"AUD-PRD-001\",\"name\":\"Audit Headset\",\"category\":\"ELECTRONICS\",\"priceBrl\":299.90,\"stockQuantity\":10,\"active\":true}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long productId = extractId(productBody);

		mockMvc.perform(put("/api/products/{id}", productId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"sku\":\"AUD-PRD-001\",\"name\":\"Audit Headset v2\",\"category\":\"ELECTRONICS\",\"priceBrl\":319.90,\"stockQuantity\":8,\"active\":true}"))
			.andExpect(status().isOk());

		mockMvc.perform(delete("/api/products/{id}", productId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());

		// Order create + status changes on a seeded product
		long seededProductId = productRepository.findAll().get(0).getId();
		String orderBody = mockMvc.perform(post("/api/orders")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"items\":[{\"productId\":" + seededProductId + ",\"quantity\":1}]}"))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long orderId = extractId(orderBody);

		mockMvc.perform(patch("/api/orders/{id}/status", orderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"APPROVED\"}"))
			.andExpect(status().isOk());

		mockMvc.perform(patch("/api/orders/{id}/status", orderId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"CANCELLED\"}"))
			.andExpect(status().isOk());

		mockMvc.perform(delete("/api/users/{id}", userId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());

		mockMvc.perform(delete("/api/roles/{id}", roleId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());

		// Verify SYSTEM fallback when SecurityContextHolder has no authentication
		SecurityContextHolder.clearContext();
		try {
			auditLogService.record("SYSTEM_CHECK", "SYSTEM", "0", "Startup check");
		} finally {
			SecurityContextHolder.clearContext();
		}

		// Newest-first ordering: most recent entry is SYSTEM_CHECK
		mockMvc.perform(get("/api/audit-logs")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("SYSTEM_CHECK"))
			.andExpect(jsonPath("$[0].actorEmail").value("SYSTEM"))
			.andExpect(jsonPath("$[0].targetType").value("SYSTEM"))
			.andExpect(jsonPath("$[0].targetId").value("0"))
			.andExpect(jsonPath("$[0].details").value("Startup check"))
			.andExpect(jsonPath("$[0].createdAt").isNotEmpty())
			.andExpect(jsonPath("$[1].action").value("ROLE_DELETED"))
			.andExpect(jsonPath("$[1].actorEmail").value(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL));

		// Filter by action
		mockMvc.perform(get("/api/audit-logs")
				.param("action", "PRODUCT_CREATED")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("PRODUCT_CREATED"))
			.andExpect(jsonPath("$[0].targetType").value("PRODUCT"))
			.andExpect(jsonPath("$[0].targetId").value(String.valueOf(productId)));

		// Filter by actor
		mockMvc.perform(get("/api/audit-logs")
				.param("actor", "SYSTEM")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].actorEmail").value("SYSTEM"));

		mockMvc.perform(get("/api/audit-logs")
				.param("actor", DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL)
				.param("action", "ORDER_STATUS_CHANGED")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].action").value("ORDER_STATUS_CHANGED"))
			.andExpect(jsonPath("$[0].targetType").value("ORDER"))
			.andExpect(jsonPath("$[0].targetId").value(String.valueOf(orderId)));
	}

	@Test
	void paginationSummaryAndCsvImportExportWorkEndToEnd() throws Exception {
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);
		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);

		// Users server-side pagination & search
		mockMvc.perform(get("/api/users")
				.param("page", "0")
				.param("size", "1")
				.param("sort", "id,asc")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.totalElements").value(2))
			.andExpect(jsonPath("$.totalPages").value(2))
			.andExpect(jsonPath("$.number").value(0))
			.andExpect(jsonPath("$.size").value(1));

		mockMvc.perform(get("/api/users")
				.param("search", "ADMIN")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].workEmail").value(DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL));

		// Products pagination & sorting
		mockMvc.perform(get("/api/products")
				.param("page", "0")
				.param("size", "2")
				.param("sort", "sku,asc")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.content[0].sku").value("AUTO-DASH-204"))
			.andExpect(jsonPath("$.number").value(0))
			.andExpect(jsonPath("$.size").value(2));

		// CSV export (authenticated user)
		mockMvc.perform(get("/api/products/export/csv")
				.param("category", "TOYS")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("text/csv")))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("products.csv")))
			.andExpect(content().string(containsString("sku,name,category,brand,priceBrl,stockQuantity,active,description")))
			.andExpect(content().string(containsString("TOY-BLK-001")))
			.andExpect(content().string(not(containsString("FOOD-COF-012"))));

		// CSV import is forbidden for standard user
		MockMultipartFile unauthorizedCsv = new MockMultipartFile(
			"file",
			"products.csv",
			"text/csv",
			"sku,name,category,brand,priceBrl,stockQuantity,active,description\nCSV-BLK-001,Test,OTHER,,10.00,5,true,\n"
				.getBytes(StandardCharsets.UTF_8)
		);
		mockMvc.perform(multipart("/api/products/import/csv")
				.file(unauthorizedCsv)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isForbidden());

		// CSV import creates new items and reports invalid rows
		String initialCsv = """
			sku,name,category,brand,priceBrl,stockQuantity,active,description
			csv-imp-001,USB-C Hub,electronics,Volt,120.00,3,true,"7-in-1 adapter, aluminum"
			,Missing SKU,OTHER,Brand,50.00,4,true,Should fail
			CSV-BAD-002,Bad Price,OTHER,Brand,-10.00,4,true,Negative price
			""";
		MockMultipartFile importFile1 = new MockMultipartFile(
			"file",
			"import1.csv",
			"text/csv",
			initialCsv.getBytes(StandardCharsets.UTF_8)
		);
		mockMvc.perform(multipart("/api/products/import/csv")
				.file(importFile1)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.created").value(1))
			.andExpect(jsonPath("$.updated").value(0))
			.andExpect(jsonPath("$.errors.length()").value(2))
			.andExpect(jsonPath("$.errors[0].row").value(3))
			.andExpect(jsonPath("$.errors[0].message", containsString("SKU is required")))
			.andExpect(jsonPath("$.errors[1].row").value(4));

		// Summary reflects newly imported low-stock item
		mockMvc.perform(get("/api/products/summary")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalProducts").isNumber())
			.andExpect(jsonPath("$.activeProducts").isNumber())
			.andExpect(jsonPath("$.lowStockCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
			.andExpect(jsonPath("$.totalInventoryValueBrl").isNumber());

		// CSV import upserts existing SKU
		String updateCsv = """
			sku,name,category,brand,priceBrl,stockQuantity,active,description
			CSV-IMP-001,USB-C Hub Pro,ELECTRONICS,Volt,149.90,10,false,Updated via CSV
			CSV-IMP-002,Cable Organizer,HOME,Tidy,39.90,2,true,Compact desk clip
			""";
		MockMultipartFile importFile2 = new MockMultipartFile(
			"file",
			"import2.csv",
			"text/csv",
			updateCsv.getBytes(StandardCharsets.UTF_8)
		);
		mockMvc.perform(multipart("/api/products/import/csv")
				.file(importFile2)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.created").value(1))
			.andExpect(jsonPath("$.updated").value(1))
			.andExpect(jsonPath("$.errors.length()").value(0));

		var updatedProduct = productRepository.findBySkuIgnoreCase("CSV-IMP-001").orElseThrow();
		assertThat(updatedProduct.getName()).isEqualTo("USB-C Hub Pro");
		assertThat(updatedProduct.getStockQuantity()).isEqualTo(10);
		assertThat(updatedProduct.isActive()).isFalse();

		// Cleanup imported test products
		long id1 = updatedProduct.getId();
		long id2 = productRepository.findBySkuIgnoreCase("CSV-IMP-002").orElseThrow().getId();
		mockMvc.perform(delete("/api/products/{id}", id1).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());
		mockMvc.perform(delete("/api/products/{id}", id2).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNoContent());
	}

	@Test
	void openApiDocsAndSwaggerUiArePubliclyAccessible() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(content().string(containsString("bearerAuth")))
			.andExpect(content().string(containsString("/api/me")));

		mockMvc.perform(get("/swagger-ui/index.html"))
			.andExpect(status().isOk());
	}

	@Test
	void accountSelfServiceProfileAndPasswordChangeWorkEndToEnd() throws Exception {
		mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch("/api/me/profile")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"No Auth\"}"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/me/change-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"user123\",\"newPassword\":\"newpass456\"}"))
			.andExpect(status().isUnauthorized());

		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		mockMvc.perform(get("/api/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.workEmail").value(DefaultAdminInitializer.DEFAULT_USER_EMAIL))
			.andExpect(jsonPath("$.displayName").value(DefaultAdminInitializer.DEFAULT_USER_NAME))
			.andExpect(jsonPath("$.roles[0].name").value(RoleService.STANDARD_USER_ROLE))
			.andExpect(jsonPath("$.permissions", containsInAnyOrder("VIEW_USERS")))
			.andExpect(jsonPath("$.passwordHash").doesNotExist());

		mockMvc.perform(patch("/api/me/profile")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"Updated Standard User\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.displayName").value("Updated Standard User"));

		mockMvc.perform(get("/api/me")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.displayName").value("Updated Standard User"));

		// Restore original display name
		mockMvc.perform(patch("/api/me/profile")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"displayName\":\"" + DefaultAdminInitializer.DEFAULT_USER_NAME + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.displayName").value(DefaultAdminInitializer.DEFAULT_USER_NAME));

		// Wrong current password returns 400 Bad Request
		mockMvc.perform(post("/api/me/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"wrong-pass\",\"newPassword\":\"newpass456\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.fieldErrors.currentPassword").isNotEmpty());

		// Valid password change returns 204 and updates credentials
		mockMvc.perform(post("/api/me/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"" + DefaultAdminInitializer.DEFAULT_USER_PASSWORD + "\",\"newPassword\":\"newpass456\"}"))
			.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + DefaultAdminInitializer.DEFAULT_USER_EMAIL + "\",\"password\":\"" + DefaultAdminInitializer.DEFAULT_USER_PASSWORD + "\"}"))
			.andExpect(status().isUnauthorized());

		String newToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			"newpass456",
			RoleService.STANDARD_USER_ROLE
		);

		// Restore default password so other tests remain unaffected
		mockMvc.perform(post("/api/me/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"currentPassword\":\"newpass456\",\"newPassword\":\"" + DefaultAdminInitializer.DEFAULT_USER_PASSWORD + "\"}"))
			.andExpect(status().isNoContent());
	}

	@Test
	void dashboardMetricsScopeRevenueAndAuditVisibilityWorkEndToEnd() throws Exception {
		mockMvc.perform(get("/api/dashboard/metrics")).andExpect(status().isUnauthorized());

		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		Long activeProductId = null;
		Long inactiveProductId = null;
		Long userOrderId = null;
		Long adminOrderId1 = null;
		Long adminOrderId2 = null;

		try {
			String activeProductBody = mockMvc.perform(post("/api/products")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"DSH-LOW-001\",\"name\":\"Dashboard Active Low Stock\",\"category\":\"ELECTRONICS\",\"priceBrl\":100.00,\"stockQuantity\":4,\"active\":true}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			activeProductId = extractId(activeProductBody);

			String inactiveProductBody = mockMvc.perform(post("/api/products")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"DSH-INA-001\",\"name\":\"Dashboard Inactive Low Stock\",\"category\":\"ELECTRONICS\",\"priceBrl\":50.00,\"stockQuantity\":2,\"active\":false}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			inactiveProductId = extractId(inactiveProductBody);

			String userOrderBody = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + activeProductId + ",\"quantity\":2}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			userOrderId = extractId(userOrderBody);

			String adminOrderBody1 = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + activeProductId + ",\"quantity\":1}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			adminOrderId1 = extractId(adminOrderBody1);

			String adminOrderBody2 = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + activeProductId + ",\"quantity\":1}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			adminOrderId2 = extractId(adminOrderBody2);

			mockMvc.perform(patch("/api/orders/{id}/status", adminOrderId2)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"CANCELLED\"}"))
				.andExpect(status().isOk());

			String adminMetrics = mockMvc.perform(get("/api/dashboard/metrics")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dailyRevenue.length()").value(14))
				.andExpect(jsonPath("$.orderCountByStatus.PENDING").isNumber())
				.andExpect(jsonPath("$.orderCountByStatus.CANCELLED").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.categoryBreakdown").isNotEmpty())
				.andExpect(jsonPath("$.topProducts").isNotEmpty())
				.andExpect(jsonPath("$.topProducts[0].sku").isNotEmpty())
				.andExpect(jsonPath("$.lowStockProducts[*].sku", org.hamcrest.Matchers.hasItem("DSH-LOW-001")))
				.andExpect(jsonPath("$.lowStockProducts[*].sku", not(org.hamcrest.Matchers.hasItem("DSH-INA-001"))))
				.andExpect(jsonPath("$.totalUsers").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
				.andExpect(jsonPath("$.recentAuditLogs.length()").value(org.hamcrest.Matchers.allOf(
					org.hamcrest.Matchers.greaterThan(0),
					org.hamcrest.Matchers.lessThanOrEqualTo(8)
				)))
				.andReturn()
				.getResponse()
				.getContentAsString();

			String userMetrics = mockMvc.perform(get("/api/dashboard/metrics")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.dailyRevenue.length()").value(14))
				.andExpect(jsonPath("$.orderCountByStatus.CANCELLED").value(0))
				.andExpect(jsonPath("$.recentAuditLogs.length()").value(0))
				.andExpect(jsonPath("$.lowStockProducts[*].sku", org.hamcrest.Matchers.hasItem("DSH-LOW-001")))
				.andReturn()
				.getResponse()
				.getContentAsString();

			assertThat(extractTotalRevenue(adminMetrics)).isGreaterThan(extractTotalRevenue(userMetrics));
		} finally {
			if (adminOrderId2 != null) orderRepository.deleteById(adminOrderId2);
			if (adminOrderId1 != null) orderRepository.deleteById(adminOrderId1);
			if (userOrderId != null) orderRepository.deleteById(userOrderId);
			if (inactiveProductId != null) productRepository.deleteById(inactiveProductId);
			if (activeProductId != null) productRepository.deleteById(activeProductId);
		}
	}

	@Test
	void productImageUploadAndStaticServingWorkEndToEnd() throws Exception {
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);
		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);

		Long productId = null;
		String uploadedImageUrl = null;
		try {
			String productBody = mockMvc.perform(post("/api/products")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"IMG-TST-001\",\"name\":\"Image Test Item\",\"category\":\"ELECTRONICS\",\"priceBrl\":89.90,\"stockQuantity\":6,\"active\":true}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			productId = extractId(productBody);

			byte[] pngBytes = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A };
			MockMultipartFile validPng = new MockMultipartFile("file", "photo.png", "image/png", pngBytes);

			// Standard user cannot upload product images -> 403 Forbidden.
			mockMvc.perform(multipart("/api/products/{id}/image", productId)
					.file(validPng)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isForbidden());

			// Unsupported MIME type -> 400 Bad Request.
			MockMultipartFile badMime = new MockMultipartFile("file", "notes.txt", "text/plain", "not-an-image".getBytes(StandardCharsets.UTF_8));
			mockMvc.perform(multipart("/api/products/{id}/image", productId)
					.file(badMime)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("Unsupported image format")));

			// Oversized payload (> 5 MB) -> 400 Bad Request.
			byte[] oversizedBytes = new byte[5 * 1024 * 1024 + 1];
			MockMultipartFile oversized = new MockMultipartFile("file", "huge.png", "image/png", oversizedBytes);
			mockMvc.perform(multipart("/api/products/{id}/image", productId)
					.file(oversized)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message", containsString("5 MB")));

			// Admin uploads valid PNG -> 200 OK with /uploads/<filename>.
			String uploadedBody = mockMvc.perform(multipart("/api/products/{id}/image", productId)
					.file(validPng)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").isNotEmpty())
				.andReturn()
				.getResponse()
				.getContentAsString();

			Matcher imgMatcher = Pattern.compile("\"imageUrl\":\"([^\"]+)\"").matcher(uploadedBody);
			assertThat(imgMatcher.find()).isTrue();
			uploadedImageUrl = imgMatcher.group(1);
			assertThat(uploadedImageUrl).startsWith("/uploads/").endsWith(".png");

			// Unauthenticated GET /uploads/<filename> serves the uploaded file.
			byte[] servedBytes = mockMvc.perform(get(uploadedImageUrl))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsByteArray();
			assertThat(servedBytes).isEqualTo(pngBytes);
		} finally {
			if (uploadedImageUrl != null && uploadedImageUrl.startsWith("/uploads/")) {
				String filename = uploadedImageUrl.substring("/uploads/".length());
				Files.deleteIfExists(Path.of("./data/uploads").toAbsolutePath().normalize().resolve(filename));
			}
			if (productId != null) {
				productRepository.deleteById(productId);
			}
		}
	}

	@Test
	void orderPdfReceiptDownloadAndAccessControlWorkEndToEnd() throws Exception {
		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		Long productId = null;
		Long userOrderId = null;
		Long adminOrderId = null;
		try {
			String productBody = mockMvc.perform(post("/api/products")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"PDF-TST-001\",\"name\":\"Receipt Test Monitor\",\"category\":\"ELECTRONICS\",\"priceBrl\":450.00,\"stockQuantity\":10,\"active\":true}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			productId = extractId(productBody);

			String userOrderBody = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":2}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			userOrderId = extractId(userOrderBody);

			String adminOrderBody = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":1}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			adminOrderId = extractId(adminOrderBody);

			// Unauthenticated -> 401 Unauthorized.
			mockMvc.perform(get("/api/orders/{id}/receipt.pdf", userOrderId))
				.andExpect(status().isUnauthorized());

			// Buyer downloads own receipt -> 200 OK PDF.
			byte[] buyerPdf = mockMvc.perform(get("/api/orders/{id}/receipt.pdf", userOrderId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/pdf")))
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("order-" + userOrderId + ".pdf")))
				.andReturn()
				.getResponse()
				.getContentAsByteArray();
			assertThat(new String(buyerPdf, 0, Math.min(5, buyerPdf.length), StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

			// Standard user cannot download another user's receipt -> 403 Forbidden.
			mockMvc.perform(get("/api/orders/{id}/receipt.pdf", adminOrderId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isForbidden());

			// Admin (MANAGE_ORDERS) can download standard user's receipt -> 200 OK PDF.
			byte[] adminPdf = mockMvc.perform(get("/api/orders/{id}/receipt.pdf", userOrderId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/pdf")))
				.andReturn()
				.getResponse()
				.getContentAsByteArray();
			assertThat(new String(adminPdf, 0, Math.min(5, adminPdf.length), StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

			// Non-existent order -> 404 Not Found.
			mockMvc.perform(get("/api/orders/{id}/receipt.pdf", 999999L)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isNotFound());
		} finally {
			if (adminOrderId != null) orderRepository.deleteById(adminOrderId);
			if (userOrderId != null) orderRepository.deleteById(userOrderId);
			if (productId != null) productRepository.deleteById(productId);
		}
	}

	@Test
	void realTimeNotificationsStreamAndRecentEventsRespectPermissions() throws Exception {
		String adminToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL,
			DefaultAdminInitializer.DEFAULT_ADMIN_PASSWORD,
			RoleService.ADMIN_ROLE
		);
		String userToken = loginAndExtractToken(
			DefaultAdminInitializer.DEFAULT_USER_EMAIL,
			DefaultAdminInitializer.DEFAULT_USER_PASSWORD,
			RoleService.STANDARD_USER_ROLE
		);

		// Stream and recent endpoints require authentication (stream accepts ?token=<jwt>).
		mockMvc.perform(get("/api/notifications/stream"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/notifications/stream").queryParam("token", "invalid.jwt.token"))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/notifications/recent"))
			.andExpect(status().isUnauthorized());

		mockMvc.perform(get("/api/notifications/stream").queryParam("token", adminToken))
			.andExpect(status().isOk())
			.andExpect(request().asyncStarted());

		Long productId = null;
		Long orderId = null;
		try {
			String productBody = mockMvc.perform(post("/api/products")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"SSE-TST-001\",\"name\":\"SSE Notification Headset\",\"category\":\"ELECTRONICS\",\"priceBrl\":200.00,\"stockQuantity\":6,\"active\":true}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			productId = extractId(productBody);

			// User places an order for 2 units -> stock drops from 6 to 4 (<= 5).
			String orderBody = mockMvc.perform(post("/api/orders")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"items\":[{\"productId\":" + productId + ",\"quantity\":2}]}"))
				.andExpect(status().isCreated())
				.andReturn()
				.getResponse()
				.getContentAsString();
			orderId = extractId(orderBody);

			// Admin (MANAGE_ORDERS + MANAGE_PRODUCTS) receives NEW_ORDER and LOW_STOCK.
			mockMvc.perform(get("/api/notifications/recent")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].type", hasItem("NEW_ORDER")))
				.andExpect(jsonPath("$[*].type", hasItem("LOW_STOCK")))
				.andExpect(jsonPath("$[*].link", hasItem("/orders")))
				.andExpect(jsonPath("$[*].link", hasItem("/products")));

			// Standard user does NOT receive NEW_ORDER or LOW_STOCK.
			mockMvc.perform(get("/api/notifications/recent")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].type", not(hasItem("NEW_ORDER"))))
				.andExpect(jsonPath("$[*].type", not(hasItem("LOW_STOCK"))));

			// Admin updates the order status -> buyer receives ORDER_UPDATED.
			mockMvc.perform(patch("/api/orders/{id}/status", orderId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"status\":\"APPROVED\"}"))
				.andExpect(status().isOk());

			mockMvc.perform(get("/api/notifications/recent")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].type", hasItem("ORDER_UPDATED")))
				.andExpect(jsonPath("$[0].link").value("/orders"));

			// Admin reduces stock via PUT /api/products/{id} from 4 down to 2 -> LOW_STOCK published.
			mockMvc.perform(put("/api/products/{id}", productId)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"sku\":\"SSE-TST-001\",\"name\":\"SSE Notification Headset\",\"category\":\"ELECTRONICS\",\"priceBrl\":200.00,\"stockQuantity\":2,\"active\":true}"))
				.andExpect(status().isOk());

			mockMvc.perform(get("/api/notifications/recent")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].type").value("LOW_STOCK"))
				.andExpect(jsonPath("$[0].message", containsString("2 unit(s)")));
		} finally {
			if (orderId != null) orderRepository.deleteById(orderId);
			if (productId != null) productRepository.deleteById(productId);
		}
	}

	@Test
	void refreshTokensRotateExpireRevokeAndManageSessions() throws Exception {
		// Login issues 15-minute access JWT (900s) and refresh token.
		String loginBody = mockMvc.perform(post("/api/auth/login")
				.header(HttpHeaders.USER_AGENT, "TestBrowser/1.0")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"user@local.dev\",\"password\":\"user123\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andExpect(jsonPath("$.refreshToken").isNotEmpty())
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andReturn()
			.getResponse()
			.getContentAsString();

		String firstAccess = extractMatch(TOKEN_PATTERN, loginBody);
		String firstRefresh = extractMatch(REFRESH_TOKEN_PATTERN, loginBody);

		// Rotate refresh token -> returns new pair and revokes old refresh token.
		String refreshBody = mockMvc.perform(post("/api/auth/refresh")
				.header(HttpHeaders.USER_AGENT, "TestBrowser/1.0")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + firstRefresh + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andExpect(jsonPath("$.refreshToken").isNotEmpty())
			.andExpect(jsonPath("$.expiresIn").value(900))
			.andReturn()
			.getResponse()
			.getContentAsString();

		String secondAccess = extractMatch(TOKEN_PATTERN, refreshBody);
		String secondRefresh = extractMatch(REFRESH_TOKEN_PATTERN, refreshBody);
		assertThat(secondRefresh).isNotEqualTo(firstRefresh);

		// Reusing the rotated (revoked) refresh token fails with 401.
		mockMvc.perform(post("/api/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + firstRefresh + "\"}"))
			.andExpect(status().isUnauthorized());

		// Expired refresh token fails with 401.
		String expiredRaw = "expired-refresh-token-sample";
		String expiredHash = HexFormat.of().formatHex(
			MessageDigest.getInstance("SHA-256").digest(expiredRaw.getBytes(StandardCharsets.UTF_8))
		);
		refreshTokenRepository.saveAndFlush(new RefreshToken(
			expiredHash,
			"user@local.dev",
			"ExpiredDevice/1.0",
			Instant.now().minusSeconds(60),
			Instant.now().minusSeconds(3600)
		));
		mockMvc.perform(post("/api/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + expiredRaw + "\"}"))
			.andExpect(status().isUnauthorized());

		// GET /api/me/sessions lists the active session for user@local.dev.
		String sessionsBody = mockMvc.perform(get("/api/me/sessions")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccess))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].deviceInfo").value("TestBrowser/1.0"))
			.andExpect(jsonPath("$[0].createdAt").isNotEmpty())
			.andExpect(jsonPath("$[0].expiresAt").isNotEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		long userSessionId = extractId(sessionsBody);

		// Another user (admin@local.dev) cannot revoke user@local.dev's session (404).
		String adminToken = loginAndExtractToken("admin@local.dev", "admin123", "ADMIN");
		mockMvc.perform(delete("/api/me/sessions/{id}", userSessionId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.andExpect(status().isNotFound());

		// Owner revokes own session via DELETE /api/me/sessions/{id} -> refresh token is invalidated.
		mockMvc.perform(delete("/api/me/sessions/{id}", userSessionId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + secondAccess))
			.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + secondRefresh + "\"}"))
			.andExpect(status().isUnauthorized());

		// POST /api/auth/logout revokes the submitted refresh token.
		String secondLoginBody = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"user@local.dev\",\"password\":\"user123\"}"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String thirdRefresh = extractMatch(REFRESH_TOKEN_PATTERN, secondLoginBody);

		mockMvc.perform(post("/api/auth/logout")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + thirdRefresh + "\"}"))
			.andExpect(status().isNoContent());

		mockMvc.perform(post("/api/auth/refresh")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + thirdRefresh + "\"}"))
			.andExpect(status().isUnauthorized());
		assertThat(firstAccess).isNotBlank();
	}

	private static String extractMatch(Pattern pattern, String json) {
		Matcher matcher = pattern.matcher(json);
		assertThat(matcher.find()).isTrue();
		return matcher.group(1);
	}

	private static double extractTotalRevenue(String json) {
		Matcher m = Pattern.compile("\"totalRevenueBrl\":([0-9.]+)").matcher(json);
		assertThat(m.find()).isTrue();
		return Double.parseDouble(m.group(1));
	}

	private String loginAndExtractToken(String email, String password, String expectedRole) throws Exception {
		String response = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isNotEmpty())
			.andExpect(jsonPath("$.roles", containsInAnyOrder(expectedRole)))
			.andExpect(jsonPath("$.permissions").isArray())
			.andExpect(jsonPath("$.user.workEmail").value(email))
			.andExpect(jsonPath("$.user.passwordHash").doesNotExist())
			.andReturn()
			.getResponse()
			.getContentAsString();

		Matcher matcher = TOKEN_PATTERN.matcher(response);
		assertThat(matcher.find()).isTrue();
		return matcher.group(1);
	}

	private static long extractId(String json) {
		Matcher matcher = ID_PATTERN.matcher(json);
		assertThat(matcher.find()).isTrue();
		return Long.parseLong(matcher.group(1));
	}
}
