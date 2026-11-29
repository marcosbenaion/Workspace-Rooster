package com.example.usercrud.dashboard;

import com.example.usercrud.audit.AuditLogRepository;
import com.example.usercrud.audit.AuditLogView;
import com.example.usercrud.dashboard.DashboardMetricsView.CategoryBreakdownItem;
import com.example.usercrud.dashboard.DashboardMetricsView.DailyRevenuePoint;
import com.example.usercrud.dashboard.DashboardMetricsView.LowStockProductItem;
import com.example.usercrud.dashboard.DashboardMetricsView.TopProductItem;
import com.example.usercrud.order.Order;
import com.example.usercrud.order.OrderItem;
import com.example.usercrud.order.OrderRepository;
import com.example.usercrud.order.OrderStatus;
import com.example.usercrud.product.Product;
import com.example.usercrud.product.ProductRepository;
import com.example.usercrud.roster.RosterMemberRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class DashboardService {

	public static final int LOW_STOCK_THRESHOLD = 5;
	public static final int DAILY_WINDOW_DAYS = 14;
	public static final int TOP_PRODUCTS_LIMIT = 5;

	private final OrderRepository orderRepository;
	private final ProductRepository productRepository;
	private final RosterMemberRepository rosterMemberRepository;
	private final AuditLogRepository auditLogRepository;

	public DashboardService(
		OrderRepository orderRepository,
		ProductRepository productRepository,
		RosterMemberRepository rosterMemberRepository,
		AuditLogRepository auditLogRepository
	) {
		this.orderRepository = orderRepository;
		this.productRepository = productRepository;
		this.rosterMemberRepository = rosterMemberRepository;
		this.auditLogRepository = auditLogRepository;
	}

	public DashboardMetricsView getMetrics(
		String callerEmail,
		boolean canManageOrders,
		boolean canViewAuditLogs
	) {
		List<Order> orders = canManageOrders
			? orderRepository.findAllByOrderByCreatedAtDescIdDesc()
			: orderRepository.findByBuyerEmailIgnoreCaseOrderByCreatedAtDescIdDesc(callerEmail);

		Map<String, Long> orderCountByStatus = new LinkedHashMap<>();
		for (OrderStatus status : OrderStatus.values()) {
			orderCountByStatus.put(status.name(), 0L);
		}

		LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
		Map<LocalDate, DailyAccumulator> dailyBuckets = new LinkedHashMap<>();
		for (int i = DAILY_WINDOW_DAYS - 1; i >= 0; i--) {
			dailyBuckets.put(todayUtc.minusDays(i), new DailyAccumulator());
		}

		BigDecimal totalRevenueBrl = BigDecimal.ZERO;
		Map<Long, ProductSalesAccumulator> productSales = new HashMap<>();

		for (Order order : orders) {
			orderCountByStatus.merge(order.getStatus().name(), 1L, Long::sum);
			if (order.getStatus() == OrderStatus.CANCELLED) {
				continue;
			}

			totalRevenueBrl = totalRevenueBrl.add(order.getTotalBrl());

			if (order.getCreatedAt() != null) {
				LocalDate orderDate = order.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
				DailyAccumulator bucket = dailyBuckets.get(orderDate);
				if (bucket != null) {
					bucket.revenueBrl = bucket.revenueBrl.add(order.getTotalBrl());
					bucket.orderCount++;
				}
			}

			for (OrderItem item : order.getItems()) {
				Long productId = item.getProduct().getId();
				ProductSalesAccumulator acc = productSales.computeIfAbsent(
					productId,
					id -> new ProductSalesAccumulator(
						id,
						item.getProduct().getSku(),
						item.getProductNameSnapshot()
					)
				);
				long qty = item.getQuantity();
				acc.quantitySold += qty;
				acc.revenueBrl = acc.revenueBrl.add(
					item.getUnitPriceBrlSnapshot().multiply(BigDecimal.valueOf(qty))
				);
			}
		}

		List<DailyRevenuePoint> dailyRevenue = dailyBuckets.entrySet().stream()
			.map(entry -> new DailyRevenuePoint(
				entry.getKey().toString(),
				scaleBrl(entry.getValue().revenueBrl),
				entry.getValue().orderCount
			))
			.toList();

		List<TopProductItem> topProducts = productSales.values().stream()
			.sorted(Comparator
				.comparingLong((ProductSalesAccumulator a) -> a.quantitySold).reversed()
				.thenComparing((ProductSalesAccumulator a) -> a.revenueBrl, Comparator.reverseOrder())
				.thenComparingLong(a -> a.productId))
			.limit(TOP_PRODUCTS_LIMIT)
			.map(acc -> new TopProductItem(
				acc.productId,
				acc.sku,
				acc.productName,
				acc.quantitySold,
				scaleBrl(acc.revenueBrl)
			))
			.toList();

		List<Product> products = productRepository.findAll();
		long totalProducts = products.size();
		long activeProducts = 0L;
		Map<String, CategoryAccumulator> categoryMap = new HashMap<>();

		for (Product product : products) {
			if (product.isActive()) {
				activeProducts++;
			}
			CategoryAccumulator cat = categoryMap.computeIfAbsent(
				product.getCategory(),
				c -> new CategoryAccumulator()
			);
			cat.productCount++;
			cat.totalStock += product.getStockQuantity();
			cat.inventoryValueBrl = cat.inventoryValueBrl.add(
				product.getPriceBrl().multiply(BigDecimal.valueOf(product.getStockQuantity()))
			);
		}

		List<CategoryBreakdownItem> categoryBreakdown = categoryMap.entrySet().stream()
			.map(entry -> new CategoryBreakdownItem(
				entry.getKey(),
				entry.getValue().productCount,
				entry.getValue().totalStock,
				scaleBrl(entry.getValue().inventoryValueBrl)
			))
			.sorted(Comparator
				.comparing(CategoryBreakdownItem::inventoryValueBrl).reversed()
				.thenComparing(CategoryBreakdownItem::category))
			.toList();

		List<LowStockProductItem> lowStockProducts = products.stream()
			.filter(p -> p.isActive() && p.getStockQuantity() <= LOW_STOCK_THRESHOLD)
			.sorted(Comparator
				.comparingInt(Product::getStockQuantity)
				.thenComparing(Product::getName, String.CASE_INSENSITIVE_ORDER))
			.map(p -> new LowStockProductItem(
				p.getId(),
				p.getSku(),
				p.getName(),
				p.getCategory(),
				p.getStockQuantity(),
				scaleBrl(p.getPriceBrl())
			))
			.toList();

		long totalUsers = rosterMemberRepository.count();

		List<AuditLogView> recentAuditLogs = canViewAuditLogs
			? auditLogRepository.findTop8ByOrderByCreatedAtDescIdDesc().stream()
				.map(AuditLogView::from)
				.toList()
			: List.of();

		return new DashboardMetricsView(
			scaleBrl(totalRevenueBrl),
			orders.size(),
			orderCountByStatus,
			dailyRevenue,
			categoryBreakdown,
			topProducts,
			lowStockProducts,
			totalProducts,
			activeProducts,
			totalUsers,
			recentAuditLogs
		);
	}

	private static BigDecimal scaleBrl(BigDecimal value) {
		return value.setScale(2, RoundingMode.HALF_UP);
	}

	private static final class DailyAccumulator {
		BigDecimal revenueBrl = BigDecimal.ZERO;
		long orderCount = 0L;
	}

	private static final class ProductSalesAccumulator {
		final Long productId;
		final String sku;
		final String productName;
		long quantitySold = 0L;
		BigDecimal revenueBrl = BigDecimal.ZERO;

		ProductSalesAccumulator(Long productId, String sku, String productName) {
			this.productId = productId;
			this.sku = sku;
			this.productName = productName;
		}
	}

	private static final class CategoryAccumulator {
		long productCount = 0L;
		long totalStock = 0L;
		BigDecimal inventoryValueBrl = BigDecimal.ZERO;
	}
}
