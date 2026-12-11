package com.investmentapproval.api;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApplicationApiTest extends ApiTestSupport {

	@Nested
	class Create {

		@Test
		void createsAPendingApplicationNeedingApproversForEveryStartedThousandUsd() throws Exception {
			// 2000 EUR at 1.08 is 2160 USD: three approvers.
			postAs("alice", "/api/v1/applications", application("2000.00", "EUR"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", containsString("/api/v1/applications/")))
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.requestedBy").value("alice"))
				.andExpect(jsonPath("$.amountUsd").value(2160.00))
				.andExpect(jsonPath("$.requiredApprovals").value(3))
				.andExpect(jsonPath("$.approvals").value(0))
				.andExpect(jsonPath("$.category.code").value("IT"))
				.andExpect(jsonPath("$.costCenter.code").value("IT-OPS"))
				.andExpect(jsonPath("$.decisions", hasSize(0)));
		}

		@Test
		void rejectsInvalidInput() throws Exception {
			String[] invalid = { application("", "100", "USD", IT, IT_OPS), application("-5", "USD"),
					application("0", "USD"), application("10.005", "USD"), application("100", "usd"),
					"{\"title\":\"x\"}", "not json" };
			for (String body : invalid) {
				postAs("alice", "/api/v1/applications", body).andExpect(status().isBadRequest());
			}
		}

		@Test
		void rejectsUnsupportedCurrency() throws Exception {
			postAs("alice", "/api/v1/applications", application("100", "CHF")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail", containsString("CHF")));
		}

		@Test
		void rejectsCostCenterOutsideTheCategory() throws Exception {
			postAs("alice", "/api/v1/applications", application("Desk", "100", "USD", IT, FAC_HQ))
				.andExpect(status().isBadRequest());
			postAs("alice", "/api/v1/applications", application("Desk", "100", "USD", IT, 999))
				.andExpect(status().isBadRequest());
		}

		@Test
		void rejectsHugeAmountsAsBeyondCapacity() throws Exception {
			postAs("alice", "/api/v1/applications", application("99999999999999.99", "USD"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail", containsString("5000.00 USD")));
		}

		@Test
		void rejectsAmountsBeyondApprovalCapacityNamingTheMaximum() throws Exception {
			// Five seeded approvers can approve at most 5000 USD = 4629.62 EUR.
			postAs("alice", "/api/v1/applications", application("4629.63", "EUR")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail", containsString("4629.62 EUR")));
			postAs("alice", "/api/v1/applications", application("4629.62", "EUR")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.requiredApprovals").value(5));
		}

	}

	@Nested
	class RepeatedSubmission {

		private final String key = UUID.randomUUID().toString();

		@Test
		void theSameKeyReturnsTheOriginalApplication() throws Exception {
			String first = id(submitAs("alice", key, application("100", "USD")).andExpect(status().isCreated()));
			decide("bob", first, "APPROVE");

			submitAs("alice", key, application("100.00", "USD")).andExpect(status().isCreated())
				.andExpect(header().string("Location", endsWith(first)))
				.andExpect(jsonPath("$.id").value(first))
				.andExpect(jsonPath("$.status").value("APPROVED"));
			assertThat(applicationsWithKey()).isEqualTo(1);
		}

		@Test
		void differentKeysOrNoKeyCreateSeparateApplications() throws Exception {
			String json = application("100", "USD");
			String first = id(submitAs("alice", key, json));

			assertThat(id(submitAs("alice", UUID.randomUUID().toString(), json))).isNotEqualTo(first);
			assertThat(create("alice", "100", "USD")).isNotEqualTo(create("alice", "100", "USD"));
		}

		@Test
		void keysOfDifferentRequestersAreIndependent() throws Exception {
			String json = application("100", "USD");
			String alices = id(submitAs("alice", key, json));

			submitAs("frank", key, json).andExpect(status().isCreated())
				.andExpect(jsonPath("$.id", not(is(alices))))
				.andExpect(jsonPath("$.requestedBy").value("frank"));
		}

		@Test
		void reusingAKeyForDifferentContentConflicts() throws Exception {
			submitAs("alice", key, application("100", "USD"));

			submitAs("alice", key, application("200", "USD")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail", containsString("Idempotency-Key")));
			assertThat(applicationsWithKey()).isEqualTo(1);
		}

		@Test
		void aRejectedRequestDoesNotUseUpItsKey() throws Exception {
			submitAs("alice", key, application("9000", "USD")).andExpect(status().isBadRequest());
			submitAs("alice", key, application("100", "USD")).andExpect(status().isCreated());
		}

		@Test
		void malformedKeysAreRejected() throws Exception {
			submitAs("alice", "not-a-uuid", application("100", "USD")).andExpect(status().isBadRequest());
		}

		@Test
		void simultaneousRequestsCreateOneApplication() throws Exception {
			token("alice");
			for (int round = 0; round < 5; round++) {
				String raceKey = UUID.randomUUID().toString();
				CountDownLatch start = new CountDownLatch(1);
				ExecutorService pool = Executors.newFixedThreadPool(4);
				try {
					Callable<String> call = () -> {
						start.await();
						return id(submitAs("alice", raceKey, application("100", "USD"))
							.andExpect(status().isCreated()));
					};
					List<Future<String>> futures = Stream.generate(() -> pool.submit(call)).limit(4).toList();
					start.countDown();
					Set<String> ids = new HashSet<>();
					for (Future<String> future : futures) {
						ids.add(future.get());
					}
					assertThat(ids).hasSize(1);
				}
				finally {
					pool.shutdownNow();
				}
			}
		}

		private int applicationsWithKey() {
			return jdbc.queryForObject("select count(*) from investment_application where idempotency_key = ?::uuid",
					Integer.class, key);
		}

		private static String id(ResultActions result) throws Exception {
			return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
		}

	}

	@Nested
	class ReferenceData {

		@Test
		void listsCategoriesWithTheirCostCenters() throws Exception {
			getAs("alice", "/api/v1/categories").andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.code == 'IT')].costCenters[*].code", hasItem("IT-OPS")))
				.andExpect(jsonPath("$[?(@.code == 'IT')].costCenters[*].code", not(hasItem("FAC-HQ"))));
		}

		@Test
		void listsCurrenciesWithTheirApprovalCapacity() throws Exception {
			getAs("alice", "/api/v1/currencies").andExpect(status().isOk())
				.andExpect(jsonPath("$[*].code", is(List.of("EUR", "GBP", "MNT", "USD"))))
				.andExpect(jsonPath("$[?(@.code == 'USD')].maxAmount", hasItem(5000.00)))
				.andExpect(jsonPath("$[?(@.code == 'EUR')].maxAmount", hasItem(4629.62)));
		}

	}

	@Nested
	class Visibility {

		@Test
		void requestersSeeOnlyTheirOwnApplications() throws Exception {
			String alices = create("alice", "100", "USD");
			create("frank", "100", "USD");

			getAs("frank", "/api/v1/applications/" + alices).andExpect(status().isNotFound());
			getAs("frank", "/api/v1/applications?size=100").andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].requestedBy", everyItem(is("frank"))))
				.andExpect(jsonPath("$.items[*].id", not(hasItem(alices))));
		}

		@Test
		void approversSeeAllApplications() throws Exception {
			String alices = create("alice", "100", "USD");
			String franks = create("frank", "100", "USD");

			getAs("bob", "/api/v1/applications/" + alices).andExpect(status().isOk());
			getAs("bob", "/api/v1/applications?size=100").andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].id", hasItem(alices)))
				.andExpect(jsonPath("$.items[*].id", hasItem(franks)));
		}

		@Test
		void unknownOrMalformedIdsAreNotFoundOrBadRequest() throws Exception {
			getAs("bob", "/api/v1/applications/0190a1b2-0000-7000-8000-000000000000").andExpect(status().isNotFound());
			getAs("bob", "/api/v1/applications/not-a-uuid").andExpect(status().isBadRequest());
			decide("bob", "0190a1b2-0000-7000-8000-000000000000", "APPROVE").andExpect(status().isNotFound());
		}

	}

	@Nested
	class Decisions {

		@Test
		void approvedOnceTheRequiredApprovalsAreReached() throws Exception {
			String id = create("alice", "2500", "USD");

			decide("bob", id, "APPROVE").andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING"))
				.andExpect(jsonPath("$.approvals").value(1));
			decide("carol", id, "APPROVE").andExpect(jsonPath("$.status").value("PENDING"));
			decide("dave", id, "APPROVE").andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.finalizedAt").isNotEmpty());

			getAs("alice", "/api/v1/applications/" + id).andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.decisions[*].approver", is(List.of("bob", "carol", "dave"))));
			assertThat(outboxEventsFor(id)).isEqualTo(1);
		}

		@Test
		void aSingleRejectionRejectsAndKeepsTheComment() throws Exception {
			String id = create("alice", "2500", "USD");
			decide("bob", id, "APPROVE");

			postAs("carol", "/api/v1/applications/" + id + "/decisions", decision("REJECT", "Too expensive"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("REJECTED"))
				.andExpect(jsonPath("$.decisions[1].comment").value("Too expensive"));
			assertThat(outboxEventsFor(id)).isEqualTo(1);
		}

		@Test
		void finalApplicationsAndRepeatedDecisionsConflict() throws Exception {
			String pending = create("alice", "2500", "USD");
			decide("bob", pending, "APPROVE");
			decide("bob", pending, "REJECT").andExpect(status().isConflict());

			String approved = create("alice", "100", "USD");
			decide("bob", approved, "APPROVE").andExpect(jsonPath("$.status").value("APPROVED"));
			decide("carol", approved, "REJECT").andExpect(status().isConflict());

			getAs("bob", "/api/v1/applications/" + approved).andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.decisions", hasSize(1)));
			assertThat(outboxEventsFor(pending)).isZero();
			assertThat(outboxEventsFor(approved)).isEqualTo(1);
		}

		@Test
		void rejectsInvalidDecisions() throws Exception {
			String id = create("alice", "100", "USD");
			postAs("bob", "/api/v1/applications/" + id + "/decisions", "{\"type\":\"MAYBE\"}")
				.andExpect(status().isBadRequest());
			postAs("bob", "/api/v1/applications/" + id + "/decisions", decision("APPROVE", "x".repeat(1001)))
				.andExpect(status().isBadRequest());
		}

		@Test
		void concurrentLastApprovalsFinalizeOnlyOnce() throws Exception {
			for (int round = 0; round < 5; round++) {
				String id = create("alice", "100", "USD");
				List<Integer> statuses = raceDecisions(id, "bob", "carol", "dave");

				assertThat(statuses).containsExactlyInAnyOrder(201, 409, 409);
				assertThat(outboxEventsFor(id)).isEqualTo(1);
				getAs("bob", "/api/v1/applications/" + id).andExpect(jsonPath("$.decisions", hasSize(1)));
			}
		}

		private List<Integer> raceDecisions(String id, String... approvers) throws Exception {
			for (String approver : approvers) {
				token(approver);
			}
			CountDownLatch start = new CountDownLatch(1);
			ExecutorService pool = Executors.newFixedThreadPool(approvers.length);
			try {
				List<Callable<Integer>> calls = java.util.Arrays.stream(approvers).<Callable<Integer>>map(a -> () -> {
					start.await();
					return decide(a, id, "APPROVE").andReturn().getResponse().getStatus();
				}).toList();
				List<Future<Integer>> futures = calls.stream().map(pool::submit).toList();
				start.countDown();
				List<Integer> statuses = new java.util.ArrayList<>();
				for (Future<Integer> future : futures) {
					statuses.add(future.get());
				}
				return statuses;
			}
			finally {
				pool.shutdownNow();
			}
		}

	}

	@Nested
	class Listing {

		@Test
		void filtersByStatusAndPages() throws Exception {
			String rejected = create("frank", "100", "USD");
			decide("bob", rejected, "REJECT");
			create("frank", "100", "USD");

			getAs("bob", "/api/v1/applications?status=REJECTED&size=100").andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].status", everyItem(is("REJECTED"))))
				.andExpect(jsonPath("$.items[*].id", hasItem(rejected)));

			String firstPage = getAs("frank", "/api/v1/applications?size=1&page=0").andExpect(status().isOk())
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.size").value(1))
				.andReturn()
				.getResponse()
				.getContentAsString();
			int total = JsonPath.read(firstPage, "$.totalElements");
			assertThat(total).isGreaterThanOrEqualTo(2);
			assertThat((int) JsonPath.read(firstPage, "$.totalPages")).isEqualTo(total);
			String firstId = JsonPath.read(firstPage, "$.items[0].id");
			getAs("frank", "/api/v1/applications?size=1&page=1").andExpect(jsonPath("$.page").value(1))
				.andExpect(jsonPath("$.items", hasSize(1)))
				.andExpect(jsonPath("$.items[0].id", not(is(firstId))));
		}

		@Test
		void listsNewestFirst() throws Exception {
			String older = create("frank", "100", "USD");
			String newer = create("frank", "100", "USD");

			getAs("frank", "/api/v1/applications?size=2").andExpect(jsonPath("$.items[0].id").value(newer))
				.andExpect(jsonPath("$.items[1].id").value(older));
		}

		@Test
		void rejectsInvalidPaging() throws Exception {
			getAs("bob", "/api/v1/applications?size=101").andExpect(status().isBadRequest());
			getAs("bob", "/api/v1/applications?page=-1").andExpect(status().isBadRequest());
			getAs("bob", "/api/v1/applications?status=UNKNOWN").andExpect(status().isBadRequest());
			getAs("bob", "/api/v1/applications?page=30000000&size=100").andExpect(status().isBadRequest());
			getAs("bob", "/api/v1/applications/awaiting-my-decision?page=30000000&size=100")
				.andExpect(status().isBadRequest());
		}

		@Test
		void awaitingMyDecisionHidesApplicationsIAlreadyDecided() throws Exception {
			String id = create("alice", "2500", "USD");
			decide("bob", id, "APPROVE");

			getAs("bob", "/api/v1/applications/awaiting-my-decision?size=100").andExpect(status().isOk())
				.andExpect(jsonPath("$.items[*].id", not(hasItem(id))));
			getAs("carol", "/api/v1/applications/awaiting-my-decision?size=100")
				.andExpect(jsonPath("$.items[*].id", hasItem(id)))
				.andExpect(jsonPath("$.items[*].status", everyItem(is("PENDING"))));
		}

	}

}
