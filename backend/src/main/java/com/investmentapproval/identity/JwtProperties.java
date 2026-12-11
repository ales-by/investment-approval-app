package com.investmentapproval.identity;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param secret HMAC key for HS256; at least 32 bytes, so startup fails with a weak or missing key
 * @param issuer written to and required in every token
 * @param ttl token lifetime
 */
@ConfigurationProperties("app.jwt")
record JwtProperties(String secret, String issuer, Duration ttl) {

	JwtProperties {
		if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
			throw new IllegalArgumentException("app.jwt.secret (JWT_SECRET) must be at least 32 bytes long");
		}
	}

}
