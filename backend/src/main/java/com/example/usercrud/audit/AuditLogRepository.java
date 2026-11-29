package com.example.usercrud.audit;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

	List<AuditLog> findTop8ByOrderByCreatedAtDescIdDesc();

	@Query("""
		select a from AuditLog a
		where (:action is null or upper(a.action) = upper(:action))
		  and (:actor is null or lower(a.actorEmail) like lower(concat('%', :actor, '%')))
		order by a.createdAt desc, a.id desc
		""")
	List<AuditLog> search(@Param("action") String action, @Param("actor") String actor);
}
