package com.investmentapproval.investment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.investmentapproval.catalog.CostCenter;
import com.investmentapproval.common.ConflictException;
import com.investmentapproval.common.InvalidRequestException;
import com.investmentapproval.fx.CurrencyRate;
import com.investmentapproval.fx.UsdQuote;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.UuidGenerator;

/**
 * Aggregate root of an investment application. {@link #submit} and {@link #decide} are the only ways to create
 * one and to change its status, so every approval rule lives here.
 */
@Entity
@Table(name = "investment_application")
public class InvestmentApplication {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@Column(nullable = false)
	private String title;

	@Column(nullable = false)
	private String description;

	@Column(nullable = false)
	private BigDecimal amount;

	@Column(nullable = false)
	private String currency;

	@Column(name = "usd_rate", nullable = false)
	private BigDecimal usdRate;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "cost_center_id")
	private CostCenter costCenter;

	@Column(name = "requested_by", nullable = false)
	private String requestedBy;

	/** Chosen by the client, unique per requester, so a retried create does not make a second application. */
	@Column(name = "idempotency_key")
	private UUID idempotencyKey;

	@Column(name = "required_approvals", nullable = false)
	private int requiredApprovals;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ApplicationStatus status;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "finalized_at")
	private Instant finalizedAt;

	@OneToMany(mappedBy = "application", cascade = CascadeType.PERSIST)
	@OrderBy("createdAt")
	private List<Decision> decisions = new ArrayList<>();

	protected InvestmentApplication() {
	}

	/**
	 * Creates a pending application. Rejects it when it would need more approvals than there are approvers, so
	 * every accepted application can actually be approved.
	 */
	static InvestmentApplication submit(String title, String description, UsdQuote quote, CostCenter costCenter,
			String requester, UUID idempotencyKey, int approverCount, Instant now) {
		BigDecimal capacityUsd = ApprovalPolicy.capacityUsd(approverCount);
		if (quote.amountUsd().compareTo(capacityUsd) > 0) {
			CurrencyRate rate = quote.rate();
			throw new InvalidRequestException("Amount exceeds approval capacity: the maximum is "
					+ rate.fromUsdRoundedDown(capacityUsd).toPlainString() + " " + rate.currency());
		}
		int required = ApprovalPolicy.requiredApprovals(quote.amountUsd());
		InvestmentApplication application = new InvestmentApplication();
		application.title = title;
		application.description = description;
		application.amount = quote.amount();
		application.currency = quote.rate().currency();
		application.usdRate = quote.rate().usdRate();
		application.costCenter = costCenter;
		application.requestedBy = requester;
		application.idempotencyKey = idempotencyKey;
		application.requiredApprovals = required;
		application.status = ApplicationStatus.PENDING;
		application.createdAt = now;
		return application;
	}

	/**
	 * Records an approver's decision. A single rejection rejects the application; it is approved once it has the
	 * required number of approvals.
	 * @return the finalization event when this decision finalized the application, else empty
	 */
	Optional<ApplicationFinalized> decide(String approver, DecisionType type, String comment, Instant now) {
		if (status != ApplicationStatus.PENDING) {
			throw new ConflictException("Application is already " + status);
		}
		if (decisions.stream().anyMatch(decision -> decision.getApprover().equals(approver))) {
			throw new ConflictException("Approver " + approver + " has already decided this application");
		}
		decisions.add(new Decision(this, approver, type, comment, now));
		if (type == DecisionType.REJECT) {
			return Optional.of(finalizeAs(ApplicationStatus.REJECTED, now));
		}
		if (approvals() == requiredApprovals) {
			return Optional.of(finalizeAs(ApplicationStatus.APPROVED, now));
		}
		return Optional.empty();
	}

	private ApplicationFinalized finalizeAs(ApplicationStatus finalStatus, Instant now) {
		status = finalStatus;
		finalizedAt = now;
		return new ApplicationFinalized(UUID.randomUUID(), id, status, requestedBy, amount, currency, amountUsd(),
				finalizedAt);
	}

	public int approvals() {
		return (int) decisions.stream().filter(decision -> decision.getType() == DecisionType.APPROVE).count();
	}

	/** USD value at the rate fixed on creation, rounded to cents for display. */
	public BigDecimal amountUsd() {
		return new CurrencyRate(currency, usdRate).toUsd(amount).setScale(2, RoundingMode.HALF_UP);
	}

	public UUID getId() {
		return id;
	}

	public String getTitle() {
		return title;
	}

	public String getDescription() {
		return description;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public String getCurrency() {
		return currency;
	}

	public BigDecimal getUsdRate() {
		return usdRate;
	}

	public CostCenter getCostCenter() {
		return costCenter;
	}

	public String getRequestedBy() {
		return requestedBy;
	}

	public int getRequiredApprovals() {
		return requiredApprovals;
	}

	public ApplicationStatus getStatus() {
		return status;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getFinalizedAt() {
		return finalizedAt;
	}

	public List<Decision> getDecisions() {
		return Collections.unmodifiableList(decisions);
	}

}
