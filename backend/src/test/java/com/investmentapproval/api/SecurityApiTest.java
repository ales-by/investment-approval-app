package com.investmentapproval.api;

import java.time.Instant;

import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityApiTest extends ApiTestSupport {

	private static final String TEST_SECRET = "test-only-secret-that-is-at-least-32-bytes-long";

	@Test
	void healthEndpointsArePublic() throws Exception {
		mvc.perform(get("/api/health")).andExpect(status().isOk());
		mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
	}

	@Test
	void apiRequiresAToken() throws Exception {
		mvc.perform(get("/api/v1/applications")).andExpect(status().isUnauthorized())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(401));
		mvc.perform(get("/api/v1/categories")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/applications").header("Authorization", "Bearer not-a-jwt"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void wrongPasswordAndUnknownUserGetNoToken() throws Exception {
		mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"alice\",\"password\":\"wrong\"}")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"username\":\"mallory\",\"password\":\"password\"}")).andExpect(status().isUnauthorized());
	}

	@Test
	void tokenIdentifiesTheUserAndRole() throws Exception {
		getAs("alice", "/api/v1/me").andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("alice"))
			.andExpect(jsonPath("$.role").value("REQUESTER"));
		getAs("bob", "/api/v1/me").andExpect(jsonPath("$.role").value("APPROVER"));
	}

	@Test
	void expiredOrForeignTokensAreRejected() throws Exception {
		Instant past = Instant.now().minusSeconds(7200);
		String expired = sign(TEST_SECRET, "investment-approval", past, past.plusSeconds(3600));
		String foreignKey = sign("another-secret-that-is-also-32-bytes-long!", "investment-approval", Instant.now(),
				Instant.now().plusSeconds(3600));
		String foreignIssuer = sign(TEST_SECRET, "someone-else", Instant.now(), Instant.now().plusSeconds(3600));

		for (String token : new String[] { expired, foreignKey, foreignIssuer }) {
			mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
				.andExpect(status().isUnauthorized());
		}
	}

	@Test
	void onlyRequestersCreateApplications() throws Exception {
		postAs("bob", "/api/v1/applications", application("100", "USD")).andExpect(status().isForbidden())
			.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403));
	}

	@Test
	void onlyApproversDecideAndSeeTheirQueue() throws Exception {
		String id = create("alice", "100", "USD");

		postAs("alice", "/api/v1/applications/" + id + "/decisions", decision("APPROVE", null))
			.andExpect(status().isForbidden());
		getAs("alice", "/api/v1/applications/awaiting-my-decision").andExpect(status().isForbidden());
	}

	private static String sign(String secret, String issuer, Instant issuedAt, Instant expiresAt) {
		var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(secret.getBytes(), "HmacSHA256")));
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(issuer)
			.subject("bob")
			.issuedAt(issuedAt)
			.expiresAt(expiresAt)
			.claim("role", "APPROVER")
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
	}

}
