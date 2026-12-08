package com.example.orderservice.infrastructure.outbox;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

import java.util.List;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, String> {

    /**
     * Claims a batch of unpublished rows for this publisher instance.
     *
     * <p>{@link LockModeType#PESSIMISTIC_WRITE} plus a lock timeout of
     * {@code -2} (Jakarta Persistence "skip locked") makes concurrent
     * order-service replicas pick disjoint batches instead of publishing the
     * same row twice. Callers must run inside a transaction so the locks live
     * until the rows are marked published and committed.</p>
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
            select e from OutboxEventEntity e
            where e.publishedAt is null
            order by e.occurredAt asc
            """)
    List<OutboxEventEntity> findPending(Pageable pageable);
}
