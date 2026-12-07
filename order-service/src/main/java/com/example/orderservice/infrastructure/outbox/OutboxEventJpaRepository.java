package com.example.orderservice.infrastructure.outbox;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, String> {

    @Query("""
            select e from OutboxEventEntity e
            where e.publishedAt is null
            order by e.occurredAt asc
            """)
    List<OutboxEventEntity> findPending(Pageable pageable);
}
