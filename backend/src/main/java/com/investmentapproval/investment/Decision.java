package com.investmentapproval.investment;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.UuidGenerator;

/** One approver's final decision on an application. Immutable once written. */
@Entity
@Table(name = "decision")
public class Decision {

	@Id
	@GeneratedValue
	@UuidGenerator(style = UuidGenerator.Style.VERSION_7)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "application_id")
	private InvestmentApplication application;

	@Column(nullable = false)
	private String approver;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private DecisionType type;

	private String comment;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	protected Decision() {
	}

	Decision(InvestmentApplication application, String approver, DecisionType type, String comment,
			Instant createdAt) {
		this.application = application;
		this.approver = approver;
		this.type = type;
		this.comment = comment;
		this.createdAt = createdAt;
	}

	public String getApprover() {
		return approver;
	}

	public DecisionType getType() {
		return type;
	}

	public String getComment() {
		return comment;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
