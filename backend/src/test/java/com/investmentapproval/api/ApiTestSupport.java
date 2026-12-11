package com.investmentapproval.api;

import java.util.HashMap;
import java.util.Map;

import com.investmentapproval.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Drives the real HTTP API, with real security, PostgreSQL and Kafka. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class ApiTestSupport {

	static final long IT = 1;

	static final long IT_OPS = 11;

	static final long FAC_HQ = 21;

	private static final Map<String, String> TOKENS = new HashMap<>();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	String token(String username) throws Exception {
		synchronized (TOKENS) {
			String token = TOKENS.get(username);
			if (token == null) {
				String body = mvc
					.perform(post("/api/v1/auth/token").contentType(MediaType.APPLICATION_JSON)
						.content("{\"username\":\"%s\",\"password\":\"password\"}".formatted(username)))
					.andExpect(status().isOk())
					.andReturn()
					.getResponse()
					.getContentAsString();
				token = JsonPath.read(body, "$.accessToken");
				TOKENS.put(username, token);
			}
			return token;
		}
	}

	ResultActions as(String username, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header("Authorization", "Bearer " + token(username)));
	}

	ResultActions getAs(String username, String path) throws Exception {
		return as(username, get(path));
	}

	ResultActions postAs(String username, String path, String json) throws Exception {
		return as(username, post(path).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	ResultActions submitAs(String username, String idempotencyKey, String json) throws Exception {
		return as(username, post("/api/v1/applications").header("Idempotency-Key", idempotencyKey)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	static String application(String amount, String currency) {
		return application("Server rack", amount, currency, IT, IT_OPS);
	}

	static String application(String title, String amount, String currency, long categoryId, long costCenterId) {
		return """
				{"title":"%s","description":"Replacement for the old rack","amount":%s,"currency":"%s",
				 "categoryId":%d,"costCenterId":%d}""".formatted(title, amount, currency, categoryId, costCenterId);
	}

	static String decision(String type, String comment) {
		return comment == null ? "{\"type\":\"%s\"}".formatted(type)
				: "{\"type\":\"%s\",\"comment\":\"%s\"}".formatted(type, comment);
	}

	/** Creates an application as {@code requester} and returns its id. */
	String create(String requester, String amount, String currency) throws Exception {
		String body = postAs(requester, "/api/v1/applications", application(amount, currency))
			.andExpect(status().isCreated())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	ResultActions decide(String approver, String id, String type) throws Exception {
		return postAs(approver, "/api/v1/applications/" + id + "/decisions", decision(type, null));
	}

	int outboxEventsFor(String applicationId) {
		return jdbc.queryForObject("select count(*) from outbox_event where aggregate_id = ?::uuid", Integer.class,
				applicationId);
	}

}
