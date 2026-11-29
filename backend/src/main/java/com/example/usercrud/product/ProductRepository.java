package com.example.usercrud.product;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

	boolean existsBySkuIgnoreCase(String sku);

	boolean existsBySkuIgnoreCaseAndIdNot(String sku, Long id);

	Optional<Product> findBySkuIgnoreCase(String sku);

	long countByActiveTrue();

	long countByStockQuantityLessThanEqual(int threshold);

	@Query("select coalesce(sum(p.priceBrl * p.stockQuantity), 0) from Product p")
	BigDecimal sumTotalInventoryValueBrl();

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Product p where p.id = :id")
	Optional<Product> findByIdForUpdate(@Param("id") Long id);

	@Query("""
		select p from Product p
		where (:category is null or upper(p.category) = upper(:category))
		  and (:search is null
		       or lower(p.name) like lower(concat('%', :search, '%'))
		       or lower(p.sku) like lower(concat('%', :search, '%'))
		       or lower(coalesce(p.brand, '')) like lower(concat('%', :search, '%'))
		       or lower(coalesce(p.description, '')) like lower(concat('%', :search, '%')))
		order by p.createdAt desc, p.id desc
		""")
	List<Product> search(@Param("search") String search, @Param("category") String category);

	@Query("""
		select p from Product p
		where (:category is null or upper(p.category) = upper(:category))
		  and (:search is null
		       or lower(p.name) like lower(concat('%', :search, '%'))
		       or lower(p.sku) like lower(concat('%', :search, '%'))
		       or lower(coalesce(p.brand, '')) like lower(concat('%', :search, '%'))
		       or lower(coalesce(p.description, '')) like lower(concat('%', :search, '%')))
		""")
	Page<Product> search(
		@Param("search") String search,
		@Param("category") String category,
		Pageable pageable
	);
}
