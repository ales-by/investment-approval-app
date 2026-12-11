package com.investmentapproval.identity;

import java.time.Clock;
import java.time.Instant;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TokenService {

	static final String ROLE_CLAIM = "role";

	/** Checked when the username is unknown, so both failure paths cost one BCrypt comparison. */
	private static final String DUMMY_HASH = "$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC";

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final JwtEncoder jwtEncoder;

	private final JwtProperties properties;

	private final Clock clock;

	TokenService(UserRepository users, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder,
			JwtProperties properties, Clock clock) {
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.jwtEncoder = jwtEncoder;
		this.properties = properties;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	TokenResponse issue(String username, String password) {
		AppUser user = users.findById(username).orElse(null);
		String hash = (user != null) ? user.getPasswordHash() : DUMMY_HASH;
		if (!passwordEncoder.matches(password, hash) || user == null) {
			throw new BadCredentialsException("Invalid username or password");
		}
		Instant now = clock.instant();
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(properties.issuer())
			.subject(user.getUsername())
			.issuedAt(now)
			.expiresAt(now.plus(properties.ttl()))
			.claim(ROLE_CLAIM, user.getRole().name())
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return new TokenResponse(token, "Bearer", properties.ttl().toSeconds());
	}

	record TokenResponse(String accessToken, String tokenType, long expiresIn) {
	}

}
