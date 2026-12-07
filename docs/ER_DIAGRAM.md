# ER diagram — `order-service` persistence

**Physical ER** of the SQL database used by `order-service`. In production this is **PostgreSQL**; locally it can be **H2**. The schema is created/updated by Hibernate `ddl-auto=update`. 

Only **one real foreign key** exists in the database: `order_lines.order_id → orders.id`. Several relationships are **logical/soft** and have **no DB FK** (noted).

## Physical ER diagram

```mermaid
erDiagram
    orders ||--o{ order_lines : order_id
    orders ||--o{ order_notes : order_id
    orders {
        string id PK "varchar(36), UUID"
        bigint customer_id "NOT NULL, no FK (external user-service user_id)"
        timestamptz placed_at "NOT NULL"
        string status "NOT NULL, varchar(20): PLACED|CANCELLED"
        numeric subtotal_amount "numeric(19,2), pricing snapshot"
        numeric discount_amount "numeric(19,2)"
        numeric shipping_amount "numeric(19,2)"
        numeric tax_amount "numeric(19,2)"
        string currency "varchar(3)"
        timestamptz cancelled_at "NULL unless CANCELLED"
    }

    order_lines {
        string order_id PK,FK "varchar(36), REFERENCES orders(id)"
        int line_no PK "line index"
        string product_id "varchar(64), NOT NULL, soft ref catalog_products.product_id, NO FK"
        string product_name "varchar(120), product snapshot"
        int quantity "NOT NULL"
        numeric unit_price "numeric(19,2), NOT NULL, price snapshot"
        string currency "varchar(3), NOT NULL"
    }

    order_notes {
        string order_id PK,FK ""orders.id""
        string note_id PK ""varchar(36)""
        text text ""NOT NULL""
        timestamptz created_at ""NOT NULL""
    }

    catalog_products {
        string product_id PK "varchar(64)"
        string name "varchar(120), NOT NULL"
        numeric price_amount "numeric(19,2), NOT NULL"
        string currency "varchar(3), NOT NULL"
        int available "stock, NOT NULL"
        bigint version "optimistic lock, NOT NULL"
    }

    outbox_events {
        string id PK "varchar(36), UUID"
        string aggregate_type "varchar(64), NOT NULL, e.g. Order"
        string aggregate_id "varchar(64), NOT NULL, soft ref orders.id, NO FK"
        string event_type "varchar(64), NOT NULL, OrderPlaced|OrderCancelled"
        text payload "JSON string, NOT NULL"
        timestamptz occurred_at "NOT NULL"
        timestamptz published_at "NULL = pending"
        int attempts "NOT NULL, retry count"
    }
```

## What's not in the SQL ER

- **`orders.customer_id`** has no table/FK in this DB. It references `user-service` `/legacy/users/{id}` `user_id`, translated by the **ACL**. `user-service` has **no persistence** in this project. `Customer`/`CustomerId` is a domain snapshot.
- **`order_lines.product_id`** has no DB FK to `catalog_products`. Order lines snapshot `product_name` + `unit_price` at order time; later catalog changes don't rewrite order history. Stock `available` in `catalog_products` is managed by the app in the same tx, not by an FK.
- **`outbox_events.aggregate_id`** has no FK. `aggregate_type=Order`, `aggregate_id=orders.id`, `event_type=OrderPlaced/OrderCancelled`; `payload` JSON carries order/cancellation. No link to `order_lines`/`catalog_products`.
- **Redis** is not part of the SQL ER: stream `orders:events`, consumer group `notification-group`, used for events; **notification-service** keeps in-memory `processedEventIds` + `received`, no DB. 
- **user-service** `/users` + `/legacy/users` are stateless; **api-gateway** and **eureka-server** have no business DB (Eureka has in-memory registry; no tables here).

## Indexes / keys

- `orders_pkey (id)`
- `order_lines_pkey (order_id, line_no)`; `fk...order_lines FK (order_id) → orders(id)`
- `order_notes_pkey (order_id, note_id)`; `order_notes FK (order_id) → orders(id)` (child `OrderNote` entity, no independent repo)
- `catalog_products_pkey (product_id)`
- `outbox_events_pkey (id)`; `idx_outbox_pending (published_at, occurred_at)`

## Logical relationships (not DB FKs)

- `orders.customer_id` ⇄ `user-service.user_id`
- `order_lines.product_id` ⇄ `catalog_products.product_id`
- `outbox_events.aggregate_id` ⇄ `orders.id` (when `aggregate_type='Order'`)
- Redis stream event `aggregateId` ⇄ `orders.id`, `eventId` = `outbox_events.id` (at-least-once; consumer dedupes)

## JPA mapping note

`OrderJpaEntity` `orders`; `OrderLineEmbeddable` `@ElementCollection @CollectionTable(order_lines) @OrderColumn(line_no)`; `ProductJpaEntity` `catalog_products`; `OutboxEventEntity` `outbox_events`. `@Version` only on `catalog_products.version`. `order_lines` has no independent domain identity.
