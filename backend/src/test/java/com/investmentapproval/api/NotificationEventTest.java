package com.investmentapproval.api;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.testcontainers.kafka.KafkaContainer;

import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationEventTest extends ApiTestSupport {

	@Autowired
	KafkaContainer kafka;

	@Test
	void finalizationIsPublishedToKafkaOnceKeyedByApplication() throws Exception {
		String approved = create("alice", "1500", "USD");
		decide("bob", approved, "APPROVE");
		decide("carol", approved, "APPROVE");
		String rejected = create("frank", "100", "GBP");
		decide("dave", rejected, "REJECT");

		List<ConsumerRecord<String, String>> records = consume(List.of(approved, rejected), Duration.ofSeconds(30));

		assertThat(records).extracting(ConsumerRecord::key).containsExactlyInAnyOrder(approved, rejected);
		ConsumerRecord<String, String> approvedEvent = records.stream()
			.filter(r -> r.key().equals(approved))
			.findFirst()
			.orElseThrow();
		assertThat((String) JsonPath.read(approvedEvent.value(), "$.status")).isEqualTo("APPROVED");
		assertThat((String) JsonPath.read(approvedEvent.value(), "$.requestedBy")).isEqualTo("alice");
		assertThat(new String(approvedEvent.headers().lastHeader("eventId").value()))
			.isEqualTo(JsonPath.read(approvedEvent.value(), "$.eventId"));
		ConsumerRecord<String, String> rejectedEvent = records.stream()
			.filter(r -> r.key().equals(rejected))
			.findFirst()
			.orElseThrow();
		assertThat((String) JsonPath.read(rejectedEvent.value(), "$.status")).isEqualTo("REJECTED");
		assertThat(jdbc.queryForObject(
				"select count(*) from outbox_event where aggregate_id in (?::uuid, ?::uuid) and published_at is not null",
				Integer.class, approved, rejected))
			.isEqualTo(2);
	}

	/** Reads the topic from the start until every key has been seen or the timeout passes. */
	private List<ConsumerRecord<String, String>> consume(List<String> keys, Duration timeout) {
		Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
				ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(), ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
				"earliest");
		List<ConsumerRecord<String, String>> matching = new java.util.ArrayList<>();
		try (var consumer = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
			consumer.subscribe(List.of("ia.finalized"));
			long deadline = System.nanoTime() + timeout.toNanos();
			while (System.nanoTime() < deadline
					&& !matching.stream().map(ConsumerRecord::key).toList().containsAll(keys)) {
				consumer.poll(Duration.ofMillis(500)).forEach(record -> {
					if (keys.contains(record.key())) {
						matching.add(record);
					}
				});
			}
		}
		return matching;
	}

}
