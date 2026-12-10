package com.investmentapproval.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface OutboxRepository extends JpaRepository<OutboxEvent, UUID> {

	/** Locks the batch so that several relay instances never send the same rows concurrently. */
	@Query(value = """
			SELECT * FROM outbox_event
			WHERE published_at IS NULL
			ORDER BY created_at
			LIMIT :limit
			FOR UPDATE SKIP LOCKED""", nativeQuery = true)
	List<OutboxEvent> lockUnpublished(int limit);

	long countByPublishedAtIsNull();

}
