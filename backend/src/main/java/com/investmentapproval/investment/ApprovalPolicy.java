package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** One approver is required for every started 1,000 USD. */
final class ApprovalPolicy {

	static final BigDecimal USD_PER_APPROVER = new BigDecimal("1000");

	private ApprovalPolicy() {
	}

	/** {@code ceil(amountUsd / 1000)}, on the exact amount; rounding it first could lower the result. */
	static int requiredApprovals(BigDecimal amountUsd) {
		return amountUsd.divide(USD_PER_APPROVER, 0, RoundingMode.CEILING).intValueExact();
	}

	/** Largest USD amount that the given number of approvers can approve. */
	static BigDecimal capacityUsd(int approvers) {
		return USD_PER_APPROVER.multiply(BigDecimal.valueOf(approvers));
	}

}
