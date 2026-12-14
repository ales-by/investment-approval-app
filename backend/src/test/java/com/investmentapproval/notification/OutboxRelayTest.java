package com.investmentapproval.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.KafkaException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.kafka.core.KafkaTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The outbox keeps events while Kafka is down and sends them, in order, once it is back. */
class OutboxRelayTest {

	private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

	@SuppressWarnings("unchecked")
	private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);

	private final OutboxRepository outbox = mock(OutboxRepository.class);

	private final OutboxRelay relay = new OutboxRelay(outbox, kafka, new NotificationProperties("ia.finalized", 10),
			Clock.fixed(NOW, ZoneOffset.UTC), new SimpleMeterRegistry());

	private static OutboxEvent event() {
		return new OutboxEvent(UUID.randomUUID(), "ApplicationFinalized", UUID.randomUUID(), "{}", NOW);
	}

	@Test
	@SuppressWarnings("unchecked")
	void keepsEventsWhileKafkaIsDownAndSendsThemInOrderWhenItIsBack() {
		OutboxEvent first = event();
		OutboxEvent second = event();
		when(outbox.lockUnpublished(10)).thenReturn(List.of(first, second));
		when(kafka.send(any(ProducerRecord.class)))
			.thenReturn(CompletableFuture.failedFuture(new KafkaException("broker down")))
			.thenReturn(CompletableFuture.completedFuture(null));

		relay.relay();

		assertThat(List.of(first, second)).extracting("publishedAt").containsOnlyNulls();
		verify(kafka, times(1)).send(any(ProducerRecord.class));

		relay.relay();

		assertThat(List.of(first, second)).extracting("publishedAt").containsOnly(NOW);
		ArgumentCaptor<ProducerRecord<String, String>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
		verify(kafka, times(3)).send(sent.capture());
		assertThat(sent.getAllValues()).extracting(ProducerRecord::key)
			.containsExactly(first.getAggregateId().toString(), first.getAggregateId().toString(),
					second.getAggregateId().toString());
	}

}
