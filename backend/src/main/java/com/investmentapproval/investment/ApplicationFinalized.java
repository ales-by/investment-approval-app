package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Emitted once, when an application reaches APPROVED or REJECTED. */
public record ApplicationFinalized(UUID eventId, UUID applicationId, ApplicationStatus status, String requestedBy,
		BigDecimal amount, String currency, BigDecimal amountUsd, Instant finalizedAt) {

	static final String TYPE = "ApplicationFinalized";

}
