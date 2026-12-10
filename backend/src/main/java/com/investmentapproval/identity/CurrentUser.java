package com.investmentapproval.identity;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

/** The authenticated caller, read from a validated JWT. */
public record CurrentUser(String username, Role role) {

	public static CurrentUser from(Authentication authentication) {
		Jwt jwt = (Jwt) authentication.getPrincipal();
		return new CurrentUser(jwt.getSubject(), Role.valueOf(jwt.getClaimAsString(TokenService.ROLE_CLAIM)));
	}

	public boolean is(Role role) {
		return this.role == role;
	}

}
