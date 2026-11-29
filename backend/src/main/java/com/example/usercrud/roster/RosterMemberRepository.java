package com.example.usercrud.roster;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RosterMemberRepository extends JpaRepository<RosterMember, Long> {

	boolean existsByWorkEmailIgnoreCase(String workEmail);

	boolean existsByWorkEmailIgnoreCaseAndIdNot(String workEmail, Long id);

	boolean existsByRoles_Id(Long roleId);

	Optional<RosterMember> findByWorkEmailIgnoreCase(String workEmail);

	List<RosterMember> findAllByOrderByIdAsc();

	@Query("""
		select m from RosterMember m
		where :search is null
		   or lower(m.displayName) like lower(concat('%', :search, '%'))
		   or lower(m.workEmail) like lower(concat('%', :search, '%'))
		   or exists (
		       select 1 from m.roles r
		       where lower(r.name) like lower(concat('%', :search, '%'))
		   )
		""")
	Page<RosterMember> search(@Param("search") String search, Pageable pageable);
}
