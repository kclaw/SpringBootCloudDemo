# Static UML (class diagram) — current program

Static structure only (no runtime behavior). Rendered with **Mermaid** (`classDiagram`).

## 1. Modules / bounded contexts

```mermaid
classDiagram
    direction LR

    class ApiGatewayApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class EurekaServerApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class UserServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class OrderServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class NotificationServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class DeliveryServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }

    class ApiGateway <<service>> {
        +routes()
    }
    class EurekaServer <<service>> {
        +port : int
    }
    class UserService <<service>> {
        +getUser(id) Map
        +getLegacyUser(id) LegacyUserView
    }
    class OrderService <<service>> {
        +orders()
        +cancel()
        +catalog()
    }
    class NotificationService <<service>> {
        +notifications()
    }
    class DeliveryService <<service>> {
        +sync()
        +deliveries()
    }
    class Redis <<infra>> {
        +ordersEvents : Stream
    }
    class PostgreSQL <<infra>> {
        +orders : Table
        +order_lines : Table
        +catalog_products : Table
        +outbox_events : Table
    }
    class H2 <<infra>> {
        +orders : FileDatabase
    }

    ApiGatewayApplication --> ApiGateway
    EurekaServerApplication --> EurekaServer
    UserServiceApplication --> UserService
    OrderServiceApplication --> OrderService
    NotificationServiceApplication --> NotificationService
    DeliveryServiceApplication --> DeliveryService

    ApiGateway ..> EurekaServer
    UserService ..> EurekaServer
    OrderService ..> EurekaServer
    NotificationService ..> EurekaServer
    DeliveryService ..> EurekaServer
    ApiGateway ..> UserService
    ApiGateway ..> OrderService
    ApiGateway ..> NotificationService
    ApiGateway ..> DeliveryService
    DeliveryService ..> NotificationService : HTTP GET /notifications
    OrderService ..> UserService : ACL
    OrderService ..> Redis : XADD
    OrderService ..> PostgreSQL : JPA
    OrderService ..> H2 : JPA
    NotificationService ..> Redis : XREADGROUP
```

ApiGateway routes: `/api/users/**`→lb://user-service, `/api/orders/**`→lb://order-service, `/api/catalog/**`→lb://order-service, `/api/notifications/**`→lb://notification-service, `/api/deliveries/**`→lb://delivery-service; `StripPrefix=1`; `X-Gateway` header; Spring Cloud LoadBalancer + Eureka. PostgreSQL in production, H2 local default for order-service. Redis stream `orders:events`, group `notification-group`.

---

## 2. `order-service` — e-commerce bounded context (`Ordering`)

Layering: `interfaces.rest` → `application` → `domain` ← `infrastructure`. Domain has no Spring/web/JPA/Redis.

### 2.1 Domain model

```mermaid
classDiagram
    direction LR

    class Order <<aggregate>> {
        -id : OrderId
        -customerId : CustomerId
        -lines : List~OrderLine~
        -placedAt : Instant
        -pricing : OrderPricing
        -status : OrderStatus
        -cancelledAt : Instant
        -events : List~DomainEvent~
        -notes : List~OrderNote~
        +place(CustomerId, List~OrderLine~, OrderPricing) Order
        +restore(OrderId, CustomerId, List~OrderLine~, Instant, OrderPricing, OrderStatus, Instant) Order
        +cancel(String reason) void
        +pullEvents() List~DomainEvent~
        +total() Money
        +id() OrderId
        +customerId() CustomerId
        +lines() List~OrderLine~
        +pricing() OrderPricing
        +status() OrderStatus
        +placedAt() Instant
        +cancelledAt() Instant
        +notes() List~OrderNote~
        +addNote(String) OrderNote
        +rewordNote(OrderNoteId, String) void
        +removeNote(OrderNoteId) boolean
    }

    class OrderNote <<entity>> {
        -id : OrderNoteId
        -text : String
        -createdAt : Instant
        +create(String) OrderNote
        +restore(OrderNoteId, String, Instant) OrderNote
        +id() OrderNoteId
        +text() String
        +createdAt() Instant
    }

    class OrderNoteId <<ValueObject>> {
        +value : String
        +newId() OrderNoteId
    }

    class OrderLine <<ValueObject>> {
        +productId : ProductId
        +productName : String
        +quantity : Quantity
        +unitPrice : Money
        +lineTotal() Money
    }

    class Product <<aggregate>> {
        -id : ProductId
        -name : String
        -price : Money
        -available : int
        +create(ProductId, String, Money, int) Product
        +restore(ProductId, String, Money, int) Product
        +reserve(Quantity) void
        +release(Quantity) void
        +hasStockFor(Quantity) boolean
        +id() ProductId
        +name() String
        +price() Money
        +available() int
    }

    class Customer <<ValueObject>> {
        +id : CustomerId
        +displayName : String
        +level : MembershipLevel
        +active : boolean
    }

    class Money <<ValueObject>> {
        +amount : BigDecimal
        +currency : String
        +zero(String) Money
        +multiply(int) Money
        +add(Money) Money
        +subtract(Money) Money
        +percent(BigDecimal) Money
        +isZero() boolean
        +atLeast(Money) boolean
        +compareTo(Money) int
    }

    class OrderPricing <<ValueObject>> {
        +subtotal : Money
        +discount : Money
        +shipping : Money
        +tax : Money
        +total() Money
        +currency() String
    }

    class PricingPolicy <<ValueObject>> {
        +membershipDiscountRates : Map~MembershipLevel,BigDecimal~
        +bulkQuantityThreshold : int
        +bulkDiscountRate : BigDecimal
        +freeShippingThreshold : Money
        +shippingFee : Money
        +taxRate : BigDecimal
        +standardUsd() PricingPolicy
        +membershipRateFor(MembershipLevel) BigDecimal
    }

    class OrderId <<ValueObject>> {
        +value : String
        +newId() OrderId
    }
    class CustomerId <<ValueObject>> {
        +value : long
    }
    class ProductId <<ValueObject>> {
        +value : String
    }
    class Quantity <<ValueObject>> {
        +value : int
        +plus(Quantity) Quantity
    }
    class OrderStatus <<enum>> {
        PLACED
        CANCELLED
    }
    class MembershipLevel <<enum>> {
        BASIC
        PLUS
        PREMIUM
    }

    Order "1" *-- "1..*" OrderLine
    Order "1" *-- "1" OrderPricing
    Order "1" *-- "1" OrderStatus
    Order "1" *-- "1" OrderId
    Order "1" *-- "1" CustomerId
    Order "1" *-- "0..*" DomainEvent : raises
    Order "1" *-- "0..*" OrderNote : owns child entity
    Order ..> OrderPlacedEvent
    Order ..> OrderCancelledEvent
    OrderLine "1" *-- "1" ProductId
    OrderLine "1" *-- "1" Quantity
    OrderLine "1" *-- "1" Money : unitPrice
    OrderPricing "1" *-- "1" Money : subtotal
    OrderPricing "1" *-- "1" Money : discount
    OrderPricing "1" *-- "1" Money : shipping
    OrderPricing "1" *-- "1" Money : tax
    Product "1" *-- "1" ProductId
    Product "1" *-- "1" Money : price
    Customer "1" *-- "1" CustomerId
    Customer "1" *-- "1" MembershipLevel
    PricingPolicy "1" o-- "1" Money : freeShippingThreshold
    PricingPolicy "1" o-- "1" Money : shippingFee
    PricingPolicy "1" o-- "*" MembershipLevel
```

### 2.2 Domain services

```mermaid
classDiagram
    direction LR

    class OrderPricingService <<DomainService>> {
        -policy : PricingPolicy
        +OrderPricingService(PricingPolicy)
        +price(Customer, List~OrderLine~) OrderPricing
    }

    class StockAllocationService <<DomainService>> {
        -products : ProductRepository
        +StockAllocationService(ProductRepository)
        +reserveAll(List~OrderLine~) void
        +releaseAll(List~OrderLine~) void
    }

    OrderPricingService ..> PricingPolicy
    OrderPricingService ..> Customer
    OrderPricingService ..> OrderLine
    OrderPricingService ..> OrderPricing
    OrderPricingService ..> MembershipLevel
    StockAllocationService ..> ProductRepository
    StockAllocationService ..> Product
    StockAllocationService ..> OrderLine
    StockAllocationService ..> UnknownProductException
    StockAllocationService ..> InsufficientStockException
```

Pricing (`PricingPolicy.standardUsd()`): `BASIC` 0% / `PLUS` 5% / `PREMIUM` 10% membership; extra 3% bulk from 10 units; free shipping when net ≥ 100 USD else 9.99; 8% tax; USD. Order = subtotal − discount + shipping + tax.

### 2.3 Domain events

```mermaid
classDiagram
    direction LR

    class DomainEvent <<interface>> {
        +eventType() String
        +aggregateType() String
        +aggregateId() String
        +occurredAt() Instant
    }

    class OrderPlacedEvent <<event>> {
        +orderId : String
        +customerId : long
        +lines : List~OrderPlacedLine~
        +pricing : PricingBreakdown
        +occurredAt : Instant
        +eventType() String
        +from(Order) OrderPlacedEvent
    }

    class OrderCancelledEvent <<event>> {
        +orderId : String
        +customerId : long
        +reason : String
        +occurredAt : Instant
        +eventType() String
        +from(Order, String) OrderCancelledEvent
    }

    class OrderPlacedLine <<record>> {
        +productId : String
        +productName : String
        +quantity : int
        +unitPrice : BigDecimal
    }

    class PricingBreakdown <<record>> {
        +subtotal : BigDecimal
        +discount : BigDecimal
        +shipping : BigDecimal
        +tax : BigDecimal
        +total : BigDecimal
        +currency : String
    }

    DomainEvent <|.. OrderPlacedEvent
    DomainEvent <|.. OrderCancelledEvent
    OrderPlacedEvent "1" *-- "*" OrderPlacedLine
    OrderPlacedEvent "1" *-- "1" PricingBreakdown
    OrderPlacedEvent ..> Order
    OrderCancelledEvent ..> Order
```

`OrderPlaced.eventType=OrderPlaced`, `OrderCancelled.eventType=OrderCancelled`, `aggregateType=Order`, `aggregateId=orderId`.

### 2.4 Domain exceptions

```mermaid
classDiagram
    class RuntimeException
    class CustomerNotFoundException
    class CustomerDirectoryUnavailableException
    class InactiveCustomerException
    class OrderNotFoundException
    class UnknownProductException
    class InsufficientStockException
    class PriceMismatchException
    class InvalidOrderStateException

    RuntimeException <|-- CustomerNotFoundException
    RuntimeException <|-- CustomerDirectoryUnavailableException
    RuntimeException <|-- InactiveCustomerException
    RuntimeException <|-- OrderNotFoundException
    RuntimeException <|-- UnknownProductException
    RuntimeException <|-- InsufficientStockException
    RuntimeException <|-- PriceMismatchException
    RuntimeException <|-- InvalidOrderStateException
```

### 2.5 Domain ports

```mermaid
classDiagram
    class CustomerDirectory <<port>> {
        +findById(CustomerId id) Customer
    }
    class OrderRepository <<port>> {
        +save(Order order) Order
        +findById(OrderId id) Optional~Order~
    }
    class ProductRepository <<port>> {
        +findById(ProductId id) Optional~Product~
        +findAll() List~Product~
        +save(Product product) Product
    }
```

### 2.6 Application layer

```mermaid
classDiagram
    direction TB

    class PlaceOrderService <<service>> {
        +PlaceOrderService(CustomerDirectory, ProductRepository, OrderPricingService, StockAllocationService, OrderRepository, OrderEventOutbox)
        +place(PlaceOrderCommand) Order
        +find(String orderId) Order
    }

    class CancelOrderService <<service>> {
        +CancelOrderService(OrderRepository, StockAllocationService, OrderEventOutbox)
        +cancel(String orderId, String reason) Order
    }

    class CatalogQueryService <<service>> {
        +CatalogQueryService(ProductRepository)
        +findAll() List~CatalogItem~
    }

    class OrderEventOutbox <<component>> {
        +OrderEventOutbox(EventOutbox)
        +publish(Order order) void
    }

    class EventOutbox <<port>> {
        +append(String aggregateType, String aggregateId, String eventType, Object payload, Instant occurredAt) void
    }

    class PlaceOrderCommand <<record>> {
        +customerId : long
        +items : List~Item~
    }
    class PlaceOrderCommandItem <<record>> {
        +productId : String
        +quantity : int
        +unitPrice : BigDecimal
    }
    class CatalogItem <<record>> {
        +productId : String
        +name : String
        +unitPrice : Money
        +available : int
    }

    PlaceOrderService ..> CustomerDirectory
    PlaceOrderService ..> ProductRepository
    PlaceOrderService ..> OrderPricingService
    PlaceOrderService ..> StockAllocationService
    PlaceOrderService ..> OrderRepository
    PlaceOrderService ..> OrderEventOutbox
    PlaceOrderService ..> PlaceOrderCommand
    PlaceOrderService ..> Order
    CancelOrderService ..> OrderRepository
    CancelOrderService ..> StockAllocationService
    CancelOrderService ..> OrderEventOutbox
    CatalogQueryService ..> ProductRepository
    CatalogQueryService ..> CatalogItem
    OrderEventOutbox ..> EventOutbox
    OrderEventOutbox ..> DomainEvent
    OrderEventOutbox ..> Order
    PlaceOrderCommand "1" *-- "*" PlaceOrderCommandItem
```

`place` / `cancel` are `@Transactional`; `CatalogQueryService.findAll` is `@Transactional(readOnly=true)`. `unitPrice` optional in `PlaceOrderCommand.Item`; if present must equal catalog. Server-side pricing; `Product` reservation inside the same tx.

### 2.7 Infrastructure — persistence adapters

```mermaid
classDiagram
    direction TB

    class OrderRepository <<port>>
    class JpaOrderRepository <<RepositoryAdapter>> {
        -jpa : OrderJpaRepository
        +save(Order) Order
        +findById(OrderId) Optional~Order~
    }
    class OrderJpaRepository <<SpringData>> {
        +save(OrderJpaEntity) OrderJpaEntity
        +findById(String) Optional~OrderJpaEntity~
    }
    class OrderJpaEntity <<JpaEntity>> {
        -id : String
        -customerId : long
        -placedAt : Instant
        -status : String
        -subtotalAmount : BigDecimal
        -discountAmount : BigDecimal
        -shippingAmount : BigDecimal
        -taxAmount : BigDecimal
        -currency : String
        -cancelledAt : Instant
        -lines : List~OrderLineEmbeddable~
        +OrderJpaEntity(Order)
        +toDomain() Order
    }
    class OrderLineEmbeddable <<JpaEmbeddable>> {
        -productId : String
        -productName : String
        -quantity : int
        -unitPrice : BigDecimal
        -currency : String
        +OrderLineEmbeddable(OrderLine)
        +toDomain() OrderLine
    }

    class ProductRepository <<port>>
    class JpaProductRepository <<RepositoryAdapter>> {
        -jpa : ProductJpaRepository
        +findById(ProductId) Optional~Product~
        +findAll() List~Product~
        +save(Product) Product
    }
    class ProductJpaRepository <<SpringData>> {
        +findAll(Sort) List~ProductJpaEntity~
        +save(ProductJpaEntity) ProductJpaEntity
    }
    class ProductJpaEntity <<JpaEntity>> {
        -productId : String
        -name : String
        -priceAmount : BigDecimal
        -currency : String
        -available : int
        -version : long
        +ProductJpaEntity(Product)
        +updateFrom(Product) void
        +toDomain() Product
    }

    class CatalogSeeder <<component>> {
        +run(ApplicationArguments) void
    }
    class DomainConfig <<configuration>> {
        +pricingPolicy() PricingPolicy
        +orderPricingService(PricingPolicy) OrderPricingService
        +stockAllocationService(ProductRepository) StockAllocationService
    }

    OrderRepository <|.. JpaOrderRepository
    JpaOrderRepository --> OrderJpaRepository
    JpaOrderRepository ..> OrderJpaEntity
    JpaOrderRepository ..> Order
    OrderJpaEntity "1" *-- "*" OrderLineEmbeddable
    OrderJpaEntity ..> Order
    ProductRepository <|.. JpaProductRepository
    JpaProductRepository --> ProductJpaRepository
    JpaProductRepository ..> ProductJpaEntity
    ProductJpaEntity ..> Product
    CatalogSeeder ..> ProductRepository
    DomainConfig ..> PricingPolicy
    DomainConfig ..> OrderPricingService
    DomainConfig ..> StockAllocationService
```

Tables: `orders`, `order_lines`, `catalog_products`, `outbox_events`. `OrderLineEmbeddable` has a product snapshot. `OrderJpaEntity` maps nullable legacy pricing. `ProductJpaEntity.version` optimistic lock → `OptimisticLockingFailureException` → 409. `CatalogSeeder` idempotent.

### 2.8 Infrastructure — Anti-Corruption Layer (ACL) to `user-service`

```mermaid
classDiagram
    direction TB

    class CustomerDirectory <<port>>
    class UserServiceCustomerDirectory <<AclAdapter>> {
        -client : UserServiceClient
        -translator : UserAclTranslator
        +findById(CustomerId id) Customer
    }
    class UserServiceClient <<AclHttp>> {
        -restClient : RestClient
        +fetch(long userId) LegacyUserResponse
    }
    class UserAclTranslator <<AclTranslator>> {
        +translate(LegacyUserResponse response) Customer
    }
    class LegacyUserResponse <<AclDto>> {
        +userId : long
        +fullName : String
        +accountStatus : String
        +subscriptionCode : String
    }
    class RestClientConfig <<configuration>> {
        +loadBalancedRestClientBuilder() RestClient.Builder
    }

    CustomerDirectory <|.. UserServiceCustomerDirectory
    UserServiceCustomerDirectory --> UserServiceClient
    UserServiceCustomerDirectory --> UserAclTranslator
    UserServiceClient ..> LegacyUserResponse
    UserServiceClient ..> RestClientConfig
    UserAclTranslator ..> LegacyUserResponse
    UserAclTranslator ..> Customer
    UserAclTranslator ..> CustomerId
    UserAclTranslator ..> MembershipLevel
    UserAclTranslator ..> CustomerNotFoundException
    UserAclTranslator ..> CustomerDirectoryUnavailableException
```

ACL mapping: `user_id`→CustomerId; `full_name`→displayName; `account_status` `A`/`I`→active true/false; `subscription_code` `N`/`S`/`G`→BASIC/PLUS/PREMIUM; unknown→BASIC + log; HTTP 404→CustomerNotFound; timeout/5xx→CustomerDirectoryUnavailable. `RestClient` `@LoadBalanced` → `http://user-service`. `LegacyUserResponse` never leaves `infrastructure.acl`.

### 2.9 Infrastructure — transactional outbox

```mermaid
classDiagram
    direction TB

    class EventOutbox <<port>>
    class JpaEventOutbox <<component>> {
        -repository : OutboxEventJpaRepository
        -objectMapper : ObjectMapper
        +append(String, String, String, Object, Instant) void
    }
    class OutboxEventJpaRepository <<SpringData>> {
        +save(OutboxEventEntity) OutboxEventEntity
        +findPending(Pageable) List~OutboxEventEntity~
    }
    class OutboxEventEntity <<JpaEntity>> {
        -id : String
        -aggregateType : String
        -aggregateId : String
        -eventType : String
        -payload : String
        -occurredAt : Instant
        -publishedAt : Instant
        -attempts : int
        +markPublished(Instant) void
        +recordFailure() void
    }
    class OutboxPublisher <<ScheduledComponent>> {
        -outbox : OutboxEventJpaRepository
        -redis : StringRedisTemplate
        -stream : String
        -batchSize : int
        +publishPending() void
    }

    EventOutbox <|.. JpaEventOutbox
    JpaEventOutbox --> OutboxEventJpaRepository
    JpaEventOutbox ..> OutboxEventEntity
    OutboxEventJpaRepository ..> OutboxEventEntity
    OutboxPublisher --> OutboxEventJpaRepository
    OutboxPublisher ..> OutboxEventEntity
```

`payload` `TEXT`; `publishedAt` null = pending; `publishPending` `@Scheduled(fixedDelay=1000ms)`, batch 50, `XADD`, then `markPublished`, `recordFailure` + retry; **at-least-once**; same local tx as `Order`+stock+outbox. `OrderEventOutbox` → `JpaEventOutbox`. Redis stream `orders:events`.

### 2.10 Interfaces / REST

```mermaid
classDiagram
    direction TB

    class OrderController <<RestController>> {
        +place(PlaceOrderRequest) OrderResponse
        +get(String orderId) OrderResponse
        +cancel(String orderId, CancelOrderRequest) OrderResponse
    }
    class CatalogController <<RestController>> {
        +list() List~CatalogItemResponse~
    }
    class ApiExceptionHandler <<ControllerAdvice>> {
        +notFound()
        +inactive()
        +insufficientStock()
        +priceMismatch()
        +invalidState()
        +concurrentUpdate()
        +unavailable()
        +badRequest()
    }
    class PlaceOrderRequest <<dto>> {
        +customerId : long
        +items : List~Item~
    }
    class PlaceOrderRequestItem <<dto>> {
        +productId : String
        +quantity : int
        +unitPrice : BigDecimal
    }
    class CancelOrderRequest <<dto>> {
        +reason : String
    }
    class OrderResponse <<dto>> {
        +orderId : String
        +customerId : long
        +status : String
        +lines : List~Line~
        +subtotal : BigDecimal
        +discount : BigDecimal
        +shipping : BigDecimal
        +tax : BigDecimal
        +total : BigDecimal
        +currency : String
        +placedAt : Instant
        +cancelledAt : Instant
    }
    class OrderResponseLine <<dto>> {
        +productId : String
        +productName : String
        +quantity : int
        +unitPrice : BigDecimal
        +lineTotal : BigDecimal
    }
    class CatalogItemResponse <<dto>> {
        +productId : String
        +name : String
        +unitPrice : BigDecimal
        +currency : String
        +available : int
    }

    OrderController ..> PlaceOrderService
    OrderController ..> CancelOrderService
    OrderController ..> PlaceOrderRequest
    OrderController ..> CancelOrderRequest
    OrderController ..> OrderResponse
    CatalogController ..> CatalogQueryService
    CatalogController ..> CatalogItemResponse
    OrderResponse ..> Order
    OrderResponse "1" *-- "*" OrderResponseLine
    PlaceOrderRequest "1" *-- "*" PlaceOrderRequestItem
    CatalogItemResponse ..> CatalogItem
```

`POST /orders`→201; `GET /orders/{id}`; `POST /orders/{id}/cancel`; `GET /catalog`. `@RequestMapping /orders`, `/catalog`. `CancelOrderRequest` optional body. `OrderResponse.from(Order)`. `ApiExceptionHandler` `@RestControllerAdvice` → `ProblemDetail`: 404 (customer/order/product), 409 (inactive/insufficient/price/state/concurrent), 503 (customer directory), 400. Gateway re-exposes under `/api/...`. `OrderController`/`CatalogController` are interfaces layer; `OrderServiceApplication` `@SpringBootApplication @EnableScheduling`.

---

## 3. `user-service`

```mermaid
classDiagram
    direction TB
    class UserServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class UserController <<RestController>> {
        -port : String
        +getUser(Long id) Map~String,Object~
    }
    class LegacyUserController <<RestController>> {
        +get(long id) LegacyUserView
    }
    class LegacyUserView <<record>> {
        +userId : long
        +fullName : String
        +accountStatus : String
        +subscriptionCode : String
    }
    LegacyUserController ..> LegacyUserView
```

`GET /users/{id}` → `{id,name,servedBy}`. `GET /legacy/users/{id}` → `LegacyUserView` (`@JsonProperty` snake_case); `id>1000`→404; `id%10==9`→`I`; `id%3`→`0=G,1=S,else=N`; `accountStatus` `A`. (Order-service uses `/legacy/users`.)

## 4. `notification-service`

```mermaid
classDiagram
    direction TB
    class NotificationServiceApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class OrderEventsConsumerLifecycle <<component>> {
        -connectionFactory : RedisConnectionFactory
        -redis : StringRedisTemplate
        -listener : OrderPlacedListener
        -stream : String
        -group : String
        -container : StreamMessageListenerContainer
        -restartRequested : boolean
        +ensureRunning() void
    }
    class OrderPlacedListener <<component>> {
        -processedEventIds : Set~String~
        -received : List~Map~
        +onMessage(MapRecord record) void
        +received() List~Map~
    }
    class NotificationController <<RestController>> {
        +received() List~Map~
    }
    OrderEventsConsumerLifecycle --> OrderPlacedListener
    NotificationController --> OrderPlacedListener
```

`ensureRunning` `@Scheduled(fixedDelay=5000ms)`; `XGROUP CREATE ... MKSTREAM`; `XREADGROUP` `Consumer.from(group, ...)` `autoAck`; stream `orders:events`; group `notification-group`; in-memory `eventId` dedupe; `GET /notifications`. Consumes `OrderPlaced`, `OrderCancelled`, any `eventType`. `OrderPlacedListener` name is historical.

### 4a. `delivery-service` — HTTP consumer of the notification feed

```mermaid
classDiagram
    class NotificationServiceClient <<Component>> {
        +fetch(String authorization) List~Notification~
    }
    class Notification <<record>> {
        +eventId : String
        +eventType : String
        +aggregateId : String
        +payload : String
    }
    class DeliveryService <<Service>> {
        +sync(String authorization) List~Delivery~
        +findAll() List~Delivery~
        +findById(String id) Optional~Delivery~
        -ledger : Map~String,Delivery~
    }
    class Delivery <<record>> {
        +id : String
        +eventId : String
        +recipient : String
        +channel : DeliveryChannel
        +status : DeliveryStatus
    }
    class DeliveryController <<RestController>> {
        +all() List~Delivery~
        +one(String id) Delivery
        +sync(String authorization) List~Delivery~
    }
    class DeliveryServiceSecurityConfig <<Configuration>> {
        +securityFilterChain() SecurityFilterChain
    }

    DeliveryController --> DeliveryService
    DeliveryService --> NotificationServiceClient
    NotificationServiceClient ..> Notification
    DeliveryService ..> Delivery
    DeliveryServiceSecurityConfig ..> DeliveryController : SCOPE_notifications.read
```

`NotificationServiceClient` uses a `@LoadBalanced RestClient` with base URL
`http://notification-service` and forwards the caller's `Authorization` header.
`sync` is idempotent by upstream `eventId`; the ledger is in-memory per pod, so
the Deployment is pinned to one replica. Delivery is simulated (log + record),
`OrderCancelled` maps to `PUSH`, other events to `EMAIL`; recipient is derived
from the `customerId` in the event payload.

## 5. `api-gateway` & `eureka-server`

```mermaid
classDiagram
    class ApiGatewayApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
    class EurekaServerApplication <<SpringBootApplication>> {
        +main(String[] args) void
    }
```

`ApiGateway` configured in `api-gateway/application.yml` (routes/`lb://`/`StripPrefix=1`, discovery locator disabled, `AddResponseHeader`, Eureka, `X-Gateway`); `EurekaServerApplication` `@EnableEurekaServer`. Config-only classes omitted.

---

## Legend

- `<<aggregate>>`, `<<ValueObject>>`, `<<record>>`, `<<event>>`, `<<enum>>`, `<<interface>>`
- `<<DomainService>>`, `<<service>>`, `<<component>>`, `<<port>>`, `<<SpringData>>`, `<<RepositoryAdapter>>`, `<<AclAdapter>>`, `<<AclTranslator>>`, `<<AclHttp>>`, `<<AclDto>>`, `<<JpaEntity>>`, `<<JpaEmbeddable>>`, `<<RestController>>`, `<<ControllerAdvice>>`, `<<dto>>`, `<<configuration>>`, `<<scheduled>>`, `<<Transactional>>`, `<<infra>>`, `<<SpringBootApplication>>`
- `*--` composition, `o--` aggregation, `<|..` implements, `<|--` extends, `-->` association, `..>` dependency

Generated static view; runtime (`@Transactional`, `@Scheduled`, Eureka discovery, outbox relay, Redis, Kubernetes `k8s/*.yaml`) noted in text.
