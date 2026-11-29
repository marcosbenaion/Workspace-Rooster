package com.example.usercrud.security;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

	Optional<RefreshToken> findByTokenHash(String tokenHash);

	List<RefreshToken> findByUserEmailIgnoreCaseAndRevokedFalseAndExpiresAtAfterOrderByCreatedAtDescIdDesc(
		String userEmail,
		Instant now
	);

	Optional<RefreshToken> findByIdAndUserEmailIgnoreCase(Long id, String userEmail);
}
