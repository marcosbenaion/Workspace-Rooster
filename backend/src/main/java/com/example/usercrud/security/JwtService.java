package com.example.usercrud.security;

import com.example.usercrud.roster.RosterMember;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	private final JwtEncoder jwtEncoder;
	private final long expirationSeconds;

	public JwtService(
		JwtEncoder jwtEncoder,
		@Value("${app.jwt.expiration-seconds:900}") long expirationSeconds
	) {
		this.jwtEncoder = jwtEncoder;
		this.expirationSeconds = expirationSeconds;
	}

	public String generateToken(RosterMember member) {
		Instant now = Instant.now();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(member.getWorkEmail())
			.issuedAt(now)
			.expiresAt(now.plusSeconds(expirationSeconds))
			.claim("email", member.getWorkEmail())
			.claim("name", member.getDisplayName())
			.claim("uid", member.getId())
			.claim("roles", member.roleNames())
			.claim("permissions", member.flattenedPermissions())
			.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	public long getExpirationSeconds() {
		return expirationSeconds;
	}
}
