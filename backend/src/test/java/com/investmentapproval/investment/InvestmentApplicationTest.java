package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import com.investmentapproval.common.ConflictException;
import com.investmentapproval.common.InvalidRequestException;
import com.investmentapproval.fx.CurrencyRate;
import com.investmentapproval.fx.UsdQuote;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvestmentApplicationTest {

	private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

	private static final int APPROVERS = 5;

	private static InvestmentApplication submit(String amount, String currency, String usdRate) {
		UsdQuote quote = new UsdQuote(new BigDecimal(amount), new CurrencyRate(currency, new BigDecimal(usdRate)));
		return InvestmentApplication.submit("Laptop", "New laptop", quote, null, "alice", null, APPROVERS, NOW);
	}

	private static InvestmentApplication submitUsd(String amount) {
		return submit(amount, "USD", "1");
	}

	@Nested
	class RequiredApprovals {

		@ParameterizedTest(name = "{0} USD needs {1}")
		@CsvSource({ "0.01, 1", "999.99, 1", "1000.00, 1", "1000.01, 2", "2000, 2", "2000.01, 3", "3000.00, 3",
				"5000.00, 5" })
		void oneApproverPerStartedThousandUsd(String amount, int expected) {
			assertThat(submitUsd(amount).getRequiredApprovals()).isEqualTo(expected);
		}

		@Test
		void convertsToUsdBeforeCounting() {
			// 1000 EUR at 1.08 is 1080 USD: two approvers, although the nominal amount is 1000.
			assertThat(submit("1000.00", "EUR", "1.08").getRequiredApprovals()).isEqualTo(2);
		}

		@Test
		void countsOnTheExactUsdValueNotTheRoundedOne() {
			// 1000.00 at 1.000004 is 1000.004 USD. Rounded to cents first it would be 1000.00 and need only 1.
			assertThat(submit("1000.00", "EUR", "1.000004").getRequiredApprovals()).isEqualTo(2);
		}

		@Test
		void tinyRateCurrencyIsValuedPrecisely() {
			// 3,400,000 MNT at 0.0002941176 is 999.99984 USD: one approver.
			assertThat(submit("3400000.00", "MNT", "0.0002941176").getRequiredApprovals()).isEqualTo(1);
		}

	}

	@Nested
	class ApprovalCapacity {

		@Test
		void acceptsTheLargestAmountTheApproversCanApprove() {
			assertThat(submitUsd("5000.00").getRequiredApprovals()).isEqualTo(APPROVERS);
		}

		@Test
		void rejectsAnAmountNeedingMoreApprovalsThanThereAreApprovers() {
			assertThatThrownBy(() -> submitUsd("5000.01")).isInstanceOf(InvalidRequestException.class)
				.hasMessageContaining("5000.00 USD");
		}

		@Test
		void rejectsAmountsFarBeyondCapacityInsteadOfOverflowing() {
			assertThatThrownBy(() -> submitUsd("99999999999999999.99")).isInstanceOf(InvalidRequestException.class);
		}

		@Test
		void namesTheMaximumInTheEnteredCurrencyRoundedDown() {
			// 5000 USD / 1.08 = 4629.629... EUR, rounded down so that the maximum itself is accepted.
			assertThatThrownBy(() -> submit("4630.00", "EUR", "1.08")).isInstanceOf(InvalidRequestException.class)
				.hasMessageContaining("4629.62 EUR");
			assertThat(submit("4629.62", "EUR", "1.08").getRequiredApprovals()).isEqualTo(APPROVERS);
		}

	}

	@Nested
	class Decisions {

		@Test
		void startsPendingWithoutDecisions() {
			InvestmentApplication application = submitUsd("2500");
			assertThat(application.getStatus()).isEqualTo(ApplicationStatus.PENDING);
			assertThat(application.getDecisions()).isEmpty();
			assertThat(application.getFinalizedAt()).isNull();
		}

		@Test
		void isApprovedOnlyWhenTheRequiredNumberOfApprovalsIsReached() {
			InvestmentApplication application = submitUsd("2500");

			assertThat(application.decide("bob", DecisionType.APPROVE, null, NOW)).isEmpty();
			assertThat(application.decide("carol", DecisionType.APPROVE, "ok", NOW)).isEmpty();
			assertThat(application.getStatus()).isEqualTo(ApplicationStatus.PENDING);

			Optional<ApplicationFinalized> event = application.decide("dave", DecisionType.APPROVE, null, NOW);

			assertThat(application.getStatus()).isEqualTo(ApplicationStatus.APPROVED);
			assertThat(application.getFinalizedAt()).isEqualTo(NOW);
			assertThat(event).hasValueSatisfying(e -> {
				assertThat(e.status()).isEqualTo(ApplicationStatus.APPROVED);
				assertThat(e.requestedBy()).isEqualTo("alice");
				assertThat(e.amountUsd()).isEqualByComparingTo("2500");
			});
			assertThat(application.getDecisions()).extracting(Decision::getApprover)
				.containsExactly("bob", "carol", "dave");
		}

		@Test
		void aSingleRejectionRejectsEvenAfterApprovals() {
			InvestmentApplication application = submitUsd("2500");
			application.decide("bob", DecisionType.APPROVE, null, NOW);

			Optional<ApplicationFinalized> event = application.decide("carol", DecisionType.REJECT, "too expensive",
					NOW);

			assertThat(application.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
			assertThat(event).map(ApplicationFinalized::status).hasValue(ApplicationStatus.REJECTED);
		}

		@Test
		void anApproverDecidesOnlyOnce() {
			InvestmentApplication application = submitUsd("2500");
			application.decide("bob", DecisionType.APPROVE, null, NOW);

			assertThatThrownBy(() -> application.decide("bob", DecisionType.APPROVE, null, NOW))
				.isInstanceOf(ConflictException.class);
			assertThatThrownBy(() -> application.decide("bob", DecisionType.REJECT, null, NOW))
				.isInstanceOf(ConflictException.class);
			assertThat(application.approvals()).isEqualTo(1);
			assertThat(application.getStatus()).isEqualTo(ApplicationStatus.PENDING);
		}

		@Test
		void aFinalApplicationAcceptsNoFurtherDecisions() {
			InvestmentApplication approved = submitUsd("500");
			approved.decide("bob", DecisionType.APPROVE, null, NOW);
			InvestmentApplication rejected = submitUsd("500");
			rejected.decide("bob", DecisionType.REJECT, null, NOW);

			assertThatThrownBy(() -> approved.decide("carol", DecisionType.REJECT, null, NOW))
				.isInstanceOf(ConflictException.class);
			assertThatThrownBy(() -> rejected.decide("carol", DecisionType.APPROVE, null, NOW))
				.isInstanceOf(ConflictException.class);
			assertThat(approved.getStatus()).isEqualTo(ApplicationStatus.APPROVED);
			assertThat(rejected.getStatus()).isEqualTo(ApplicationStatus.REJECTED);
		}

	}

}
