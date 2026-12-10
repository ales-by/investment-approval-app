package com.investmentapproval.notification;

import java.time.Clock;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Records an event in the caller's transaction, so it exists if and only if the caller's change commits. */
@Component
public class OutboxWriter {

	private final OutboxRepository outbox;

	private final JsonMapper json;

	private final Clock clock;

	OutboxWriter(OutboxRepository outbox, JsonMapper json, Clock clock) {
		this.outbox = outbox;
		this.json = json;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void append(UUID eventId, String type, UUID aggregateId, Object payload) {
		outbox.save(new OutboxEvent(eventId, type, aggregateId, json.writeValueAsString(payload), clock.instant()));
	}

}
