# CQRS in `order-service`

Implemented **full command/query separation (CQRS), not event sourcing**.

## Command side (write)

Commands mutate aggregates + stock + outbox in **one local transaction**. They do **not** return read models.

- `PlaceOrderService.place(PlaceOrderCommand) -> OrderId`
- `CancelOrderService.cancel(orderId, reason) -> OrderCancelledInfo`
- Order command REST: `POST /orders`, `POST /orders/{orderId}/cancel`
- `POST /orders` returns `OrderCreatedResponse(orderId,status,location)`, **201**; `POST cancel` returns `OrderCancelledResponse`, not `OrderResponse`.
- Domain writes: `OrderWrite...` currently `OrderRepository.save`, `OrderRepository.findById` for command rehydration; `ProductRepository` write; `OrderNote`; `CatalogSeeder`; stock.
- `OrderEventOutbox` writes `outbox_events` same tx; `OutboxPublisher` async to Redis `orders:events`.
- Write tables: `orders`, `order_lines`, `order_notes`, `catalog_products`, `outbox_events`.

## Query side (read)

Queries read **only denormalized read models**, not write tables.

- `OrderQueryService.findById/findAll` (`GET /orders/{id}`, `GET /orders`) reads `OrderReadModelRepository` → `order_read_model` + `OrderLineReadModel` + `OrderNoteReadModel`.
- `CatalogQueryService.findAll` (`GET /catalog`) reads `CatalogReadModelRepository` → `catalog_read_model`, **not** `catalog_products`.
- `notification-service` reads Redis stream read model separately (`/notifications`).
- `delivery-service` is a downstream HTTP consumer of that feed: it calls `GET /notifications` (forwarding the caller's Bearer token) and keeps its own in-memory delivery ledger, exposed as `/api/deliveries/**`.
- `OrderResponse.from(OrderReadModel)`; `CatalogItem.from(CatalogReadModel)`. `OrderResponse.from(Order)` kept for compatibility/tests, but controller reads read model.

Read tables:
- `order_read_model(order_id,customer_id,status,placed_at,cancelled_at,subtotal,discount,shipping,tax,total,currency)` + embedded line/note read rows.
- `catalog_read_model(product_id,name,price_amount,currency,available)`.

## Projection

Separate projectors update read models; commands never read through projectors; queries never read write tables.

- `OrderProjector.project(Order)` → `OrderReadModel.from(order)`.
- `CatalogProjector.project(Product)` → `CatalogReadModel.from(product)`.
- In this demo projection is **synchronous in the same transaction** (simple + consistent). **CQRS does not require async read model; event sourcing not used.**
- Integration events are **async** via **transactional outbox** + Redis (`OrderPlaced`,`OrderCancelled`) to `notification-service`; `delivery-service` then consumes the notification feed **synchronously** over HTTP.
- Separate read model != separate database; same DB OK. Could use a separate read DB/store in production.

## What's NOT done

- **No event sourcing.** Write tables are source of truth; read model is projection; `Order.restore` from write tables.
- No async Redis consumer inside order-service updating `order_read_model`; projection is in-tx. (notification-service independently consumes events.)
- No separate read database; no read-side caching.
- `OrderNote` commands/events are domain-level; not REST-exposed in read API.
