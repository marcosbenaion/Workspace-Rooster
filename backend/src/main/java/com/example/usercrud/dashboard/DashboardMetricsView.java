package com.example.usercrud.dashboard;

import com.example.usercrud.audit.AuditLogView;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record DashboardMetricsView(
	BigDecimal totalRevenueBrl,
	long totalOrders,
	Map<String, Long> orderCountByStatus,
	List<DailyRevenuePoint> dailyRevenue,
	List<CategoryBreakdownItem> categoryBreakdown,
	List<TopProductItem> topProducts,
	List<LowStockProductItem> lowStockProducts,
	long totalProducts,
	long activeProducts,
	long totalUsers,
	List<AuditLogView> recentAuditLogs
) {
	public record DailyRevenuePoint(
		String date,
		BigDecimal revenueBrl,
		long orderCount
	) {
	}

	public record CategoryBreakdownItem(
		String category,
		long productCount,
		long totalStock,
		BigDecimal inventoryValueBrl
	) {
	}

	public record TopProductItem(
		Long productId,
		String sku,
		String productName,
		long quantitySold,
		BigDecimal revenueBrl
	) {
	}

	public record LowStockProductItem(
		Long id,
		String sku,
		String name,
		String category,
		int stockQuantity,
		BigDecimal priceBrl
	) {
	}
}
