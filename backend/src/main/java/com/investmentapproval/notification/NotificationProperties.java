package com.investmentapproval.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param topic Kafka topic that receives finalization events
 * @param batchSize most outbox rows sent per relay run
 */
@ConfigurationProperties("app.notification")
record NotificationProperties(String topic, int batchSize) {
}
