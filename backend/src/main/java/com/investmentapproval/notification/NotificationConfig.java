package com.investmentapproval.notification;

import org.apache.kafka.clients.admin.NewTopic;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(NotificationProperties.class)
class NotificationConfig {

	@Bean
	NewTopic finalizedTopic(NotificationProperties properties) {
		return TopicBuilder.name(properties.topic()).partitions(3).replicas(1).build();
	}

}
