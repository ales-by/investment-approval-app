package com.investmentapproval.notification;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox_event")
class OutboxEvent {

	@Id
	private UUID id;

	@Column(nullable = false)
	private String type;

	@Column(name = "aggregate_id", nullable = false)
	private UUID aggregateId;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(nullable = false)
	private String payload;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	@Column(name = "published_at")
	private Instant publishedAt;

	protected OutboxEvent() {
	}

	OutboxEvent(UUID id, String type, UUID aggregateId, String payload, Instant createdAt) {
		this.id = id;
		this.type = type;
		this.aggregateId = aggregateId;
		this.payload = payload;
		this.createdAt = createdAt;
	}

	UUID getId() {
		return id;
	}

	String getType() {
		return type;
	}

	UUID getAggregateId() {
		return aggregateId;
	}

	String getPayload() {
		return payload;
	}

	void markPublished(Instant at) {
		this.publishedAt = at;
	}

}
