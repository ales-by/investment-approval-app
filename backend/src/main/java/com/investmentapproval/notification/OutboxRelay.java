package com.investmentapproval.notification;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends unpublished outbox rows to Kafka and marks them published. Delivery is at least once: a crash
 * between the broker ack and the commit resends a row, so consumers deduplicate by the eventId header.
 */
@Component
class OutboxRelay {

	private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

	private static final long SEND_TIMEOUT_SECONDS = 10;

	private final OutboxRepository outbox;

	private final KafkaTemplate<String, String> kafka;

	private final NotificationProperties properties;

	private final Clock clock;

	OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka, NotificationProperties properties,
			Clock clock, MeterRegistry meters) {
		this.outbox = outbox;
		this.kafka = kafka;
		this.properties = properties;
		this.clock = clock;
		Gauge.builder("ia.outbox.backlog", outbox, OutboxRepository::countByPublishedAtIsNull)
			.description("Outbox events not yet sent to Kafka")
			.register(meters);
	}

	@Scheduled(fixedDelayString = "${app.notification.relay-delay-ms}")
	@Transactional
	public void relay() {
		for (OutboxEvent event : outbox.lockUnpublished(properties.batchSize())) {
			try {
				send(event);
			}
			catch (Exception ex) {
				log.warn("Kafka send failed, outbox event {} stays pending: {}", event.getId(), ex.toString());
				return;
			}
			event.markPublished(clock.instant());
			log.info("Published {} event {} for application {}", event.getType(), event.getId(),
					event.getAggregateId());
		}
	}

	private void send(OutboxEvent event) throws Exception {
		ProducerRecord<String, String> record = new ProducerRecord<>(properties.topic(),
				event.getAggregateId().toString(), event.getPayload());
		record.headers().add("eventId", event.getId().toString().getBytes(StandardCharsets.UTF_8));
		record.headers().add("eventType", event.getType().getBytes(StandardCharsets.UTF_8));
		kafka.send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
	}

}
