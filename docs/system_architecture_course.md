# 시스템 아키텍처 실전 코스 · Monolith에서 Microservices까지 (`shop-lab`)

이 코스는 **미니 이커머스(`shop-lab`)** 서비스를 직접 만들면서, **Modular Monolith → 고가용성/캐시/읽기·쓰기 확장 → Strangler Fig 기반 MSA 점진적 분리 → 비동기 이벤트·분산 트랜잭션·분산 관측성**까지 아키텍처의 진화 과정을 몸으로 익히는 10단계 핸즈온 가이드입니다.

> [!IMPORTANT]
> **학습 원칙**: 모든 단계는 **① 기존 구조의 한계·장애를 먼저 재현 → ② 아키텍처 변경 구현 → ③ 부하/장애 실험으로 개선 수치와 새로운 비용(트레이드오프) 확인** 순서로 진행합니다. "왜 이 구조를 도입했는가"를 숫자와 장애 로그로 직접 확인하는 것이 목표입니다.
>
> **실습 분업 방식 (채택: 추천 방법 1 · 2026-12-03)**:
> - **AI**: 프로젝트 보일러플레이트, 모듈 인터페이스/DTO 골격, **테스트(ArchUnit·Testcontainers)·부하(k6)·장애 주입 하네스**, K8s 매니페스트 초안, `docs/`·`study/` 문서 업데이트
> - **사용자**: 각 단계의 핵심 도메인·동시성·트랜잭션·분산 아키텍처 로직 직접 구현, 실험 실행, Obsidian ADR/Troubleshooting 기록

---

## 0. 실습 전제 조건과 `infra-k3s` 인프라 맵

### 기술 스택 & 도메인
- **애플리케이션**: Kotlin + Spring Boot 3.x (Java 21, Gradle Kotlin DSL)
- **도메인 (`shop-lab`)**: 조회/쓰기 비대칭과 정합성·비동기 경계가 뚜렷한 4개 바운디드 컨텍스트
  - **Catalog (`catalog`)**: 상품 목록·상세 조회, 가격 관리 (Read-heavy)
  - **Inventory (`inventory`)**: 상품 재고 수량 관리, 차감·복구 (Write-heavy, 강한 동시성 제어)
  - **Order (`order`)**: 주문 생성, 상태 관리(`PENDING → CONFIRMED / CANCELLED`), 주문 내역 (핵심 트랜잭션, 멱등성)
  - **Notification (`notification`)**: 주문 확정 알림 발송 (느린 외부 I/O 시뮬레이션, 비동기 분리 대상)
- **부하/검증 도구**: `k6`(부하·동시성 테스트), `curl`, `kubectl`, `telepresence`

### 이미 구축된 `infra-k3s` 활용 지도
[`infra-k3s`](file:///Users/kkw855/IdeaProjects/infra-k3s) 클러스터의 리소스를 단계별로 그대로 연결합니다.

| 인프라 계층 | 현재 `infra-k3s` 구성 | 코스에서의 활용 |
| --- | --- | --- |
| **K3s 3노드 클러스터** | `k3s-server-1~3` (`10.10.60.101~103`) | 다중 Pod 분산 배치(`podAntiAffinity`), 노드/Pod 장애 실험 |
| **MetalLB + Traefik** | [`values-traefik.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/traefik/values-traefik.yaml), `10.10.60.200~210`, `*.end-soul.com` TLS | L7 리버스 프록시, Rate Limit 미들웨어, Strangler Fig 경로 라우팅(API Gateway) |
| **CloudNativePG (PostgreSQL 18.4)** | [`cluster.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/postgres/manifests/cluster.yaml), 3인스턴스 HA (`postgres` 네임스페이스) | `postgres-rw` / `postgres-ro` 읽기·쓰기 분리, Primary Failover 실험, 서비스별 `Database` CR 분리 |
| **Redis Replication + Sentinel** | [`redis-replication.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/redis/manifests/redis-replication.yaml), 3+3 HA (`redis` 네임스페이스) | Cache-Aside 읽기 가속, Master 장애 시 Sentinel Failover 확인 |
| **Telepresence** | [`telepresence-app.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/telepresence/telepresence-app.yaml) (`ambassador` 네임스페이스) | 로컬 IDE에서 앱을 실행하면서 클러스터 내부 ClusterIP(CNPG·Redis·Kafka) 직접 접속 |
| **ArgoCD (`root-app`)** | [`root-app.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/bootstrap/root-app.yaml) (`apps/**/*-app.yaml` 자동 인식) | 후반부 Kafka/Redpanda, OpenTelemetry/Tempo/Grafana 선언적 추가 |

---

## 전체 아키텍처 진화 로드맵

```mermaid
flowchart LR
    P1["Phase 1: Modular Monolith (Step 1~4)"] --> P2["Phase 2: Strangler Fig MSA 분리 (Step 5~7)"]
    P2 --> P3["Phase 3: Event-Driven & Observability (Step 8~10)"]

    subgraph Phase1["단일 앱 한계까지 확장"]
        direction TB
        S1["1. 모듈러 모놀리스 · K3s 배포"]
        S2["2. 동시성 · 멱등성"]
        S3["3. Scale-out · HA · RW 분리"]
        S4["4. Redis 캐시 · Rate Limit"]
        S1 --> S2 --> S3 --> S4
    end

    subgraph Phase2["서비스·DB 분리와 복원력"]
        direction TB
        S5["5. 장애 전파 재현 · API Gateway 분리"]
        S6["6. DB per Service · REST vs gRPC"]
        S7["7. Timeout · Retry · Circuit Breaker"]
        S5 --> S6 --> S7
    end

    subgraph Phase3["비동기 일관성과 관측성"]
        direction TB
        S8["8. Outbox · Kafka/Redpanda · DLQ"]
        S9["9. Saga 보상 트랜잭션 · CQRS"]
        S10["10. OpenTelemetry · Tempo · SLO"]
        S8 --> S9 --> S10
    end
```

### 한눈에 보는 10단계 커리큘럼

| Phase | Step | 주제 | 핵심 아키텍처 개념 | 스스로 답할 질문 |
| --- | --- | --- | --- | --- |
| **Phase 1** | **Step 1** | Modular Monolith & K3s 첫 배포 | Bounded Context, 패키지 경계, Stateless 기초 | 나중에 쪼갤 수 있는 모놀리스 구조는 무엇이 다른가? |
| **Phase 1** | **Step 2** | 동시성과 멱등성 | Lost Update, 조건부 UPDATE / 락, `Idempotency-Key` | 재고 1개에 20명이 동시 주문하면 정확히 1명만 성공하는가? |
| **Phase 1** | **Step 3** | 가용성(HA)과 Read/Write 분리 | Scale-out, Graceful Shutdown, CNPG Failover, RW/RO 분리 | Pod나 DB Primary가 죽을 때 요청 성공률은 얼마인가? |
| **Phase 1** | **Step 4** | 캐싱과 트래픽 보호 | Cache-Aside, 무효화, Redis Sentinel, Rate Limiting | 캐시 도입 시 DB 부하와 p95는 얼마나 줄고, 일관성 비용은 무엇인가? |
| **Phase 2** | **Step 5** | Strangler Fig & API Gateway | 장애 전파(Blast Radius), Traefik 경로 라우팅, 독립 배포 | 클라이언트 주소 변경 없이 Catalog만 별도 서비스로 떼어낼 수 있나? |
| **Phase 2** | **Step 6** | Database per Service & REST vs gRPC | 데이터 소유권, JOIN 제거, HTTP/JSON vs gRPC/Protobuf | DB를 쪼갠 뒤 내부 통신 프로토콜에 따라 지연과 결합도는 어떻게 다른가? |
| **Phase 2** | **Step 7** | 분산 복원력(Resilience) | Cascading Failure, Timeout, Retry+Jitter, Circuit Breaker, Bulkhead | 하위 서비스가 5초 지연될 때 주문 서비스는 스스로를 지킬 수 있나? |
| **Phase 3** | **Step 8** | 비동기 이벤트와 Transactional Outbox | Dual Write 문제, Outbox 패턴, Kafka/Redpanda, 멱등 컨슈머, DLQ | 알림 서비스가 꺼져 있어도 주문은 성공하고, 복구 후 중복 없이 발송되나? |
| **Phase 3** | **Step 9** | 분산 트랜잭션과 Saga · CQRS | 최종 일관성, Saga 보상 트랜잭션, 멱등 보상, CQRS 프로젝션 | 결제가 실패했을 때 이미 차감된 재고는 자동으로 원복되는가? |
| **Phase 3** | **Step 10** | 분산 관측성과 SLI/SLO | OpenTelemetry, Distributed Tracing, RED 메트릭, Error Budget | Kafka를 넘어간 요청 하나의 병목 Span을 1분 안에 찾을 수 있나? |

---

## Phase 0 · 실습 베이스라인 준비

본격적인 Step 1 전에 개발 루프(로컬 빠른 실행 ↔ K3s 클러스터 검증)를 깔끔하게 세팅합니다.

1. **실습 네임스페이스 & 단일 DB 준비**
   - K3s에 `shop-lab` 네임스페이스를 생성합니다.
   - [`infra-k3s`](file:///Users/kkw855/IdeaProjects/infra-k3s)의 [`database-books-catalog-kotlin.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/postgres/manifests/database-books-catalog-kotlin.yaml) 패턴을 참고해 [`database-shop-monolith.yaml`](file:///Users/kkw855/IdeaProjects/infra-k3s/apps/postgres/manifests/database-shop-monolith.yaml)을 추가하고 ArgoCD로 동기화해 `shop_monolith` DB를 생성합니다 (`owner: admin`, `cluster.name: postgres`, `sync-wave: "2"`).
2. **로컬 ↔ K3s 연결 확인 (`Telepresence`)**
   - `telepresence connect` 실행 후 로컬 터미널에서 `postgres-rw.postgres.svc.cluster.local:5432` 접속과 `kubectl get svc -n redis`로 Redis 서비스명을 확인합니다.
3. **도구 준비**
   - 부하 테스트용 `k6`(`brew install k6`) 설치, 이미지 푸시할 컨테이너 레지스트리(예: `ghcr.io/<계정>/shop-*` 또는 로컬 레지스트리) 결정.

#### ✅ Phase 0 확인 기록 (`2026-11-26`)
- [x] `shop-lab` 네임스페이스 생성 (`Active`)
- [x] CNPG `Database` CR 배포 및 동기화 (`shop-monolith-db` → PG DB `shop_monolith`, `APPLIED: true`)
- [x] Telepresence 연결 (`v2.32.3`, Traffic Manager `v2.31.1`) 및 `postgres-rw.postgres.svc.cluster.local:5432` TCP 연결 성공
- [x] Postgres / Redis 클러스터 내부 서비스명 확인
- [x] `k6` 설치 확인 (`v2.4.0`, `darwin/arm64`)
- [x] 컨테이너 레지스트리 경로 확정 (`ghcr.io/kkw855/shop-lab/<이름>`, 1단계 구조)

| 항목 | 확인된 실제 값 | 비고 |
| --- | --- | --- |
| **K3s 네임스페이스** | `shop-lab` | 현재 Service 0개 → 배포 후 Telepresence 자동 매핑 예정 |
| **PostgreSQL (RW / RO / R)** | `postgres-rw.postgres.svc.cluster.local:5432`<br>`postgres-ro.postgres.svc.cluster.local:5432`<br>`postgres-r.postgres.svc.cluster.local:5432` | DB: `shop_monolith`, Owner: `admin`, Secret: `postgres/postgres-auth` |
| **Redis (Master / Replica / All)** | `redis-master.redis.svc.cluster.local:6379`<br>`redis-replica.redis.svc.cluster.local:6379`<br>`redis.redis.svc.cluster.local:6379` | Secret: `redis/redis-auth` (`password` 키) |
| **Redis Sentinel** | `redis-s-hl.redis.svc.cluster.local:26379` | Headless Service (Step 4 Sentinel 연동용) |
| **로컬 CLI 도구** | `k6 v2.4.0`, `telepresence v2.32.3`, `kubectl`, `docker`, `helm`, `gh` | 준비 완료 |
| **컨테이너 레지스트리** | `ghcr.io/kkw855/shop-lab/<이름>` (`monolith`, `catalog-service`, `inventory-service`, `order-service`, `notification-service`, 선택 `payment-mock`) | 로컬(macOS `arm64`) → K3s(MS-A2 `amd64`) 크로스 빌드(`--platform linux/amd64`) 필요 |

---

## Phase 1 · Modular Monolith로 기초 아키텍처 다지기

> [!TIP]
> **왜 모놀리스부터 시작할까?**
> 단일 프로세스 안에서도 **트랜잭션 정합성 · 동시성 · 무중단 스케일아웃 · DB 복제 · 캐싱 · Rate Limit**을 먼저 해결하지 못하면, MSA로 쪼갠 뒤에는 네트워크 장애까지 겹쳐 원인을 추적할 수 없습니다. 모놀리스의 한계를 직접 부딪쳐 본 뒤에야 MSA의 효용이 선명해집니다.

---

### Step 1 · Modular Monolith & 첫 K3s 배포

#### 🎯 핵심 개념
- **Modular Monolith**: 배포 단위는 하나지만 코드 내부는 도메인 경계(Bounded Context)로 엄격히 분리한 구조.
- **경계 설계 규칙**: `order` 모듈이 `catalog`나 `inventory`의 Repository/테이블에 직접 접근(SQL JOIN 포함)하지 않고, 반드시 해당 모듈의 **Public Facade/Service 인터페이스**를 통해서만 호출합니다. (이 인터페이스가 Phase 2에서 그대로 네트워크 API 경계가 됩니다.)
- **Stateless 기초**: 앱 메모리에 세션/상태를 두지 않고 모든 영속 상태는 DB에 저장합니다.

#### 🛠️ 직접 만들기
1. **프로젝트 생성**: Gradle(Kotlin DSL, `9.9.2`), Kotlin(`2.4.21`), Java `25`, Spring Boot `4.2.0` (`spring-boot-starter-webmvc`, `spring-boot-starter-jdbc`, `spring-boot-starter-flyway`, `postgresql`, `spring-boot-starter-actuator`).
2. **패키지 경계 분리**:
   - `com.shoplab.catalog` (`products` 테이블: `id`, `name`, `price`, `updated_at`)
   - `com.shoplab.inventory` (`inventories` 테이블: `product_id`, `stock`)
   - `com.shoplab.order` (`orders` 테이블: `id`, `product_id`, `quantity`, `unit_price`, `status`, `created_at`)
   - `com.shoplab.notification` (`notifications` 테이블: `id`, `order_id`, `message`, `sent_at` — 외부 API 호출을 흉내 내기 위해 설정 가능한 지연 `delayMs` 파라미터 포함)
3. **API 구현**:
   - `POST /api/products`, `GET /api/products/{id}`
   - `POST /api/orders` → 하나의 흐름에서 상품 가격 조회 → 재고 차감 → 주문 저장 → 알림 기록(동기 호출) 수행.
   - 응답 헤더에 처리 Pod 이름(`X-Served-By: $HOSTNAME`)을 추가합니다.
4. **K3s 배포**:
   - `Dockerfile` 작성 및 빌드 후 `shop-lab` 네임스페이스에 `Deployment(replicas: 1)` + `Service` + Traefik `Ingress`(예: `shop.end-soul.com` 또는 로컬 `/etc/hosts` 매핑) 배포.
   - DB 접속 정보는 `postgres-rw.postgres.svc.cluster.local:5432/shop_monolith` 연결.

#### 🧰 준비된 하네스 & 구현 진입점 (`2026-12-03`)
- **보일러플레이트 & 스키마**: [`build.gradle.kts`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/build.gradle.kts), [`application.yml`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/resources/application.yml), [`V1__init_schema.sql`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/resources/db/migration/V1__init_schema.sql), [`ServedByHeaderFilter.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/common/ServedByHeaderFilter.kt)
- **직접 구현할 `TODO` 파일 (8개)**:
  - `catalog/internal`: [`ProductRepository.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/catalog/internal/ProductRepository.kt), [`CatalogService.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/catalog/internal/CatalogService.kt)
  - `inventory/internal`: [`InventoryRepository.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/inventory/internal/InventoryRepository.kt), [`InventoryService.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/inventory/internal/InventoryService.kt)
  - `notification/internal`: [`NotificationRepository.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/notification/internal/NotificationRepository.kt), [`NotificationService.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/notification/internal/NotificationService.kt)
  - `order/internal`: [`OrderRepository.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/order/internal/OrderRepository.kt), [`OrderService.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/main/kotlin/com/shoplab/order/internal/OrderService.kt)
- **테스트·부하·장애 하네스**:
  - 아키텍처 경계 검증(ArchUnit): [`ModuleBoundaryArchTest.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/test/kotlin/com/shoplab/ModuleBoundaryArchTest.kt)
  - 인수 테스트(Testcontainers PG 18): [`Step1AcceptanceTest.kt`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/src/test/kotlin/com/shoplab/Step1AcceptanceTest.kt)
  - 부하·지연(k6): [`step1-smoke.js`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/harness/k6/step1-smoke.js)
  - 장애·원자성 스크립트: [`step1-pod-restart.sh`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/harness/fault/step1-pod-restart.sh), [`step1-tx-rollback.sh`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/harness/fault/step1-tx-rollback.sh)
- **컨테이너 & K3s 배포 템플릿**: [`Dockerfile`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/monolith/Dockerfile), [`k8s/step1/`](file:///Users/kkw855/IdeaProjects/Projects/system_architectures/shop-lab/k8s/step1)

#### 🔬 검증 실험
- 상품(재고 5개) 등록 → 주문 1건 생성 → `kubectl delete pod -n shop-lab -l app=shop-monolith`로 Pod 재생성 후 `GET` 조회 시 주문/재고(4개)가 그대로 유지되는지 확인.
- 주문 생성 도중 알림 단계에서 의도적 예외를 던졌을 때, `@Transactional` 유무에 따라 "재고만 줄고 주문은 없는 상태"가 어떻게 방지되는지 확인.

#### ✅ 완료 기준
- [ ] Traefik Ingress를 통해 외부에서 상품 등록/조회 및 주문 API가 정상 동작한다. *(집에서 `docker push` → K3s 배포 후 확인 예정)*
- [x] `order` 패키지가 `catalog`/`inventory`의 내부 Repository를 직접 참조하지 않는다. *(2026-12-04 `ModuleBoundaryArchTest` 6/6 통과)*
- [ ] Pod 삭제·재생성 후에도 데이터와 `초기 재고 = 현재 재고 + 확정 주문 수량` 불변식이 유지된다. *(2026-12-04 로컬 `Step1AcceptanceTest` 4/4 포함 **전체 10/10 통과** — 집에서 K3s `step1-pod-restart.sh` 검증만 남음)*

---

### Step 2 · 동시성과 멱등성 (Overselling & 중복 주문 방어)

#### 🎯 핵심 개념
- **Lost Update (갱신 분실)**: PostgreSQL 기본 격리 수준(`Read Committed`)에서 두 트랜잭션이 동시에 같은 `stock = 1`을 읽고 각각 `stock = 0`을 쓰면, 재고는 0인데 주문은 2건이 생깁니다.
- **동시성 제어 전략 비교**:
  - **조건부 원자적 UPDATE** (`UPDATE inventories SET stock = stock - ? WHERE product_id = ? AND stock >= ?`)
  - **비관적 락** (`SELECT ... FOR UPDATE`)
  - **낙관적 락** (`version` 컬럼 + 재시도)
- **멱등성(Idempotency)**: 네트워크 타임아웃으로 클라이언트가 같은 주문 요청을 재전송해도 주문이 한 번만 생성되고 동일한 결과를 반환하는 성질(`Idempotency-Key` 헤더 + DB `UNIQUE` 제약).

#### 💥 먼저 겪어볼 문제
1. 재고 1개짜리 상품을 만들고, 현재의 `SELECT stock → if (stock >= qty) UPDATE stock = stock - qty` 구현에 `k6`로 20명의 동시 주문 요청을 보냅니다.
2. 결과: `201 Created`가 2건 이상 발생하거나 `orders` 합계가 초기 재고를 초과하는 **초과 판매(Overselling)** 를 직접 확인합니다.
3. 같은 주문 요청을 두 번 연속 보내면 주문이 2건 생성되는 것도 확인합니다.

#### 🛠️ 직접 만들기
1. **재고 차감 원자화**: `inventory` 모듈의 차감 로직을 조건부 원자적 `UPDATE`로 교체하고, 영향 행 수(`updatedRows`)가 `0`이면 `409 Conflict`(재고 부족)를 반환합니다.
2. **멱등 주문 API**:
   - `orders` 테이블에 `idempotency_key TEXT NOT NULL UNIQUE` 컬럼(또는 별도 `idempotency_records` 테이블) 추가.
   - `POST /api/orders`에서 `Idempotency-Key` 헤더를 필수로 받도록 변경(누락 시 `400`).
   - 동일 키로 **같은 요청 본문**이 재전송되면 재고를 다시 차감하지 않고 기존 `orderId`와 `200 OK` 반환; **다른 본문**이면 `409 Conflict` 반환.
   - 동시 중복 요청(같은 키가 밀리초 단위로 2건 동시 도착) 시 DB `UNIQUE` 제약 위반을 잡아 기존 결과를 안전하게 반환하도록 처리.

#### 🔬 검증 실험
- 재고 1개 상품에 서로 다른 `Idempotency-Key`로 20건 동시 주문 → `201` 1건, `409` 19건, DB에서 `stock = 0` & `COUNT(orders) = 1` 확인.
- 새 상품(재고 5개)에 **동일한 `Idempotency-Key`** 로 5건 동시 주문 → 모두 같은 `orderId`를 돌려받고, DB 재고는 정확히 `4`, 주문은 `1`건만 존재 확인.

#### ✅ 완료 기준
- [ ] 동시 주문 20건 테스트에서 초과 판매가 0건이다.
- [ ] 동일 `Idempotency-Key` 순차 재전송과 동시 재전송 모두 재고가 1회만 차감된다.
- [ ] 조건부 `UPDATE` vs `SELECT ... FOR UPDATE` vs 낙관적 락 각각의 장단점과 경합 시 동작 차이를 자신의 말로 정리했다.

---

### Step 3 · 고가용성(HA), Scale-out, Read/Write 분리

#### 🎯 핵심 개념
- **가용성(Availability) & SPOF 제거**: 단일 Pod/단일 노드가 죽어도 서비스가 중단되지 않도록 다중 인스턴스 + 노드 분산(`podAntiAffinity`) + Probe(`readinessProbe`/`livenessProbe`) + `Graceful Shutdown` 조합.
- **Replication 기반 Read/Write 분리**: CNPG가 제공하는 `postgres-rw`(Primary)와 `postgres-ro`(Read Replicas) 서비스로 쓰기와 읽기를 분리해 읽기 처리량을 수평 확장.
- **Replication Lag(복제 지연)**: 비동기 스트리밍 복제에서 Primary 커밋 직후 Replica를 읽으면 방금 쓴 데이터가 아직 안 보일 수 있음(**Read-your-own-writes** 트레이드오프).

```mermaid
flowchart LR
    C["Client / k6"] --> T["Traefik Ingress"]
    T --> P1["shop-monolith Pod 1 (node-1)"]
    T --> P2["shop-monolith Pod 2 (node-2)"]
    T --> P3["shop-monolith Pod 3 (node-3)"]
    P1 -- "Write" --> RW["CNPG postgres-rw (Primary)"]
    P2 -- "Write" --> RW
    P3 -- "Write" --> RW
    P1 -. "ReadOnly" .-> RO["CNPG postgres-ro (Replicas)"]
    P2 -. "ReadOnly" .-> RO
    P3 -. "ReadOnly" .-> RO
    RW == "Streaming Replication" ==> RO
```

#### 💥 먼저 겪어볼 문제
- `replicas: 1` 상태에서 `k6`로 초당 10회 `GET /api/products/1`을 보내는 도중 `kubectl delete pod` 또는 이미지 재배포 실행 → 실패 요청 수와 다운타임(초)을 측정해 기준선으로 기록합니다.

#### 🛠️ 직접 만들기
1. **다중 인스턴스 & 무중단 배포 설정**:
   - `Deployment`의 `replicas: 3`, `podAntiAffinity`로 3개 K3s 노드에 분산 배치.
   - Spring Boot `server.shutdown=graceful`, `spring.lifecycle.timeout-per-shutdown-phase=20s` + K8s `preStop` sleep(예: 5초) + `/actuator/health/readiness` & `/liveness` 프로브 설정.
2. **CNPG Read/Write DataSource 라우팅**:
   - Write DataSource(`postgres-rw.postgres.svc.cluster.local`)와 Read DataSource(`postgres-ro.postgres.svc.cluster.local`)를 `AbstractRoutingDataSource` + `LazyConnectionDataSourceProxy`로 묶어 `@Transactional(readOnly = true)`는 `ro`, 일반 트랜잭션은 `rw`로 라우팅.
   - 조회 응답 헤더 또는 로그에 실제 연결된 PostgreSQL 인스턴스(`SELECT inet_server_addr()` 또는 `pg_is_in_recovery()`)를 확인 가능하게 구성.

#### 🔬 검증 실험
1. **앱 Pod 장애 & 롤링 배포 실험**: `k6` 부하 중 Pod 1대 강제 삭제 및 롤링 업데이트 실행 → `X-Served-By`가 여러 Pod로 분산되고 요청 성공률(가용성)이 99.9%~100% 유지되는지 확인.
2. **CNPG Primary Failover 실험**: `kubectl get pods -n postgres -L role`로 현재 Primary를 찾은 뒤 해당 Pod를 강제 삭제 → 읽기(`ro`)와 쓰기(`rw`) 요청이 각각 몇 초 동안 실패했다가 자동 복구되는지(RTO) 측정.
3. **RW/RO 검증**: `GET /api/products/1` 호출 시 `pg_is_in_recovery() = true`(Replica), `POST /api/orders` 시 `false`(Primary)로 분기되는지 확인.

#### ✅ 완료 기준
- [ ] 앱 롤링 배포 및 단일 Pod 종료 중 `k6` 조회 에러율 `0%` 달성.
- [ ] CNPG Primary 강제 종료 실험의 복구 시간(초)과 에러 건수를 실험 로그에 기록했다.
- [ ] "주문 생성 직후 방금 만든 주문을 조회할 때 `postgres-ro`를 쓰면 어떤 문제가 생길 수 있는가?"에 대한 해결 전략을 정리했다.

---

### Step 4 · 캐싱(Redis Sentinel) & 트래픽 보호(Rate Limiting)

#### 🎯 핵심 개념
- **Cache-Aside (Look-Aside) 패턴**: 조회 시 Redis 먼저 확인 → Miss면 DB 조회 후 TTL과 함께 캐시 적재 → 상품 수정 시 캐시 무효화(`DEL`).
- **캐시 함정**: Cache Stampede(TTL 동시 만료 시 DB 폭주), Cache Penetration(존재하지 않는 ID 반복 조회), Stale Data(무효화 지연/실패).
- **Redis HA (Replication + Sentinel)**: `infra-k3s`의 Opstree Redis 3노드 + Sentinel 3노드 구조에서 Master 장애 시 Sentinel 쿼럼(2/3)이 새 Master를 자동 선출.
- **Rate Limiting**: 특정 클라이언트/경로의 트래픽 폭주가 전체 백엔드(특히 DB)를 마비시키지 않도록 진입점(Traefik) 또는 앱 단에서 요청률 제한.

#### 💥 먼저 겪어볼 문제
- `k6`로 인기 상품 10개에 대해 초당 높은 읽기 부하(예: 100~300 RPS)를 걸어 캐시 전 `p50 / p95 / p99` 지연과 PostgreSQL 부하를 측정해 기준선을 남깁니다.

#### 🛠️ 직접 만들기
1. **Redis Sentinel 연동**:
   - `spring-boot-starter-data-redis` 추가, Lettuce 클라이언트를 Sentinel 모드로 설정(`redis` 네임스페이스 Sentinel 서비스 + `redis-auth` 비밀번호 참조).
2. **Catalog Cache-Aside 구현**:
   - `GET /api/products/{id}` 조회에 Redis 캐시 적용(TTL 60초 + 약간의 랜덤 Jitter로 동시 만료 완화).
   - `PATCH /api/products/{id}`(가격/이름 수정 API 추가) 시 DB 커밋 후 해당 상품 캐시 키를 삭제(`@TransactionalEventListener(AFTER_COMMIT)` 활용!).
   - 응답 헤더에 `X-Cache: HIT | MISS` 추가.
3. **Traefik Rate Limiting 적용**:
   - Traefik `Middleware`(`kind: Middleware`, `spec.rateLimit` — `average`, `burst`)를 생성해 주문 API 또는 상품 API에 연결.

#### 🔬 검증 실험
1. **성능 비교**: 캐시 도입 전/후 동일 `k6` 스크립트 실행 → `p95` 지연 시간, 처리량(RPS), `X-Cache: HIT` 비율 비교.
2. **Redis Master Failover 실험**: `k6` 읽기 부하를 주면서 Redis Master Pod를 강제 삭제 → Sentinel이 새 Master를 승격하는 동안 앱이 에러를 내는지(Fallback으로 DB 조회로 우회하도록 만들면 더 좋음!) 관찰.
3. **Rate Limit 검증**: 허용치를 넘는 버스트 요청 시 Traefik이 백엔드에 도달하기 전에 `429 Too Many Requests`를 반환하는지 확인.

#### ✅ 완료 기준
- [ ] 캐시 도입 전/후 `p95`와 처리량 비교 표를 기록했다.
- [ ] 상품 가격 수정 후 즉시 조회 시 구버전 가격이 아닌 새 가격이 반환된다.
- [ ] Redis 장애 시에도 조회 API가 완전히 죽지 않고 DB로 Fallback 되거나, 그 트레이드오프(DB 부하 급증)를 확인했다.
- [ ] Rate Limit 초과 시 `429` 응답이 정상 동작한다.

---

## Phase 2 · Monolith → Microservices 점진적 분리

> [!WARNING]
> **MSA의 첫 번째 함정: "분산 모놀리스(Distributed Monolith)"**
> 서비스를 쪼갰는데 여전히 같은 DB를 공유하거나, 서비스 A를 배포할 때 B도 같이 배포해야 하거나, B가 느려지면 A도 같이 죽는다면 — 모놀리스의 장점만 버리고 분산 시스템의 복잡도만 떠안은 상태입니다. Phase 2의 3단계는 이 함정을 피하는 핵심 장치들입니다.

---

### Step 5 · 장애 전파 체험 & Strangler Fig로 첫 서비스 분리 (`catalog-service`)

#### 🎯 핵심 개념
- **왜 쪼개는가?**:
  - **장애 격리(Blast Radius)**: 알림/검색 등 비핵심·고부하 기능의 문제가 핵심 주문 기능을 끌어내리지 않도록 프로세스 경계 분리.
  - **독립 확장과 독립 배포**: 읽기 트래픽이 10배인 `catalog`만 5개 Pod로 늘리고, `order`는 배포하지 않아도 됨.
- **Strangler Fig 패턴**: 기존 모놀리스를 한 번에 폐기하지 않고, 앞단의 프록시/API Gateway(Traefik)에서 경로 단위로 트래픽을 새 서비스로 하나씩 넘기며 점진적으로 대체하는 전략.

```mermaid
flowchart LR
    C["Client (동일 도메인)"] --> GW["Traefik (API Gateway)"]
    GW -- "/api/products/**" --> CAT["catalog-service (독립 배포 · Scale-out)"]
    GW -- "/api/orders/**" --> MONO["shop-monolith (잔여 도메인)"]
    CAT --> R["Redis Sentinel"]
```

#### 💥 먼저 겪어볼 문제 (모놀리스의 Blast Radius 재현)
1. 모놀리스의 `GET /api/products` 또는 `notification`에 의도적 지연(예: 3초 sleep) 또는 CPU/스레드 점유 부하를 걸고, Tomcat 최대 스레드 수(`server.tomcat.threads.max=20`)를 작게 잡아둡니다.
2. `GET /api/products`에 30개의 동시 요청이 몰린 상태에서 `POST /api/orders`를 호출 → **상품 조회/알림 문제가 주문 API의 스레드풀까지 고갈시켜 전체 장애로 번지는 현상**을 확인합니다.

#### 🛠️ 직접 만들기
1. **`catalog-service` 분리**:
   - 별도 Gradle 모듈(또는 별도 앱)로 `catalog-service` 생성, 상품 API + Redis 캐시 로직 이관.
   - K3s에 `catalog-service` Deployment + Service 배포 (응답 헤더 `X-Service: catalog-service` 추가).
2. **Traefik API Gateway 경로 분기**:
   - 기존 단일 Ingress(또는 Traefik `IngressRoute`)에서 `/api/products` 경로만 `catalog-service`로 라우팅하고, `/api/orders`는 기존 `shop-monolith`로 유지.
   - 클라이언트는 **URL·도메인 변경 없이** 동일 주소로 호출.
3. (이 단계에서는 먼저 트래픽/배포 경계 분리에 집중하고, 다음 Step 6에서 DB 물리 분리를 완수합니다.)

#### 🔬 검증 실험
- 동일 도메인으로 `/api/products/1` 호출 시 `X-Service: catalog-service`, `/api/orders` 호출 시 `X-Service: shop-monolith` 확인.
- `catalog-service`에 고부하/지연을 주입하거나 Pod를 모두 중단시켜도 `shop-monolith`의 기존 주문 조회 API는 정상 응답하는지(Blast Radius 격리) 확인.
- `catalog-service`만 단독 스케일(`replicas: 3`) 및 단독 재배포 실행.

#### ✅ 완료 기준
- [ ] 클라이언트가 호출하는 엔드포인트 변경 없이 Strangler Fig 라우팅 전환이 완료됐다.
- [ ] `catalog-service` 장애/부하가 `shop-monolith` 스레드풀에 영향을 주지 않는다.

---

### Step 6 · Database per Service & 서비스 간 동기 통신 (REST vs gRPC)

#### 🎯 핵심 개념
- **Database per Service**: 각 마이크로서비스는 자신의 데이터를 독점 소유합니다. 다른 서비스의 DB에 직접 접속하거나 SQL JOIN 하지 않고, 반드시 상대 서비스의 API(또는 이벤트)를 통해서만 데이터를 얻습니다.
- **JOIN을 잃었을 때의 설계 변화**: 주문 테이블에는 `product_id`만 참조하는 대신 주문 시점의 `product_name`, `unit_price` **스냅샷**을 저장합니다(실무 이커머스에서도 상품 가격이 나중에 바뀌어도 과거 주문 가격은 유지되어야 함).
- **동기 통신 규격 비교 (REST/HTTP1.1+JSON vs gRPC/HTTP2+Protobuf)**:
  - 외부 클라이언트 ↔ Gateway는 **REST**가 범용적, 내부 서비스 간 고빈도 통신에서는 **gRPC**(강타입 계약 `.proto`, 바이너리 직렬화, HTTP/2 멀티플렉싱)가 강점.

```mermaid
flowchart LR
    GW["Traefik"] --> CAT["catalog-service"]
    GW --> ORD["order-service"]
    CAT --> DB1[("CNPG: shop_catalog")]
    ORD --> DB2[("CNPG: shop_order")]
    INV["inventory-service"] --> DB3[("CNPG: shop_inventory")]
    ORD -- "1차 REST / 2차 gRPC" --> CAT
    ORD -- "1차 REST / 2차 gRPC" --> INV
```

#### 🛠️ 직접 만들기
1. **서비스별 DB 분리 (`infra-k3s` CNPG `Database` CR 추가)**:
   - `apps/postgres/manifests/`에 3개 DB CR 추가: `shop_catalog`, `shop_order`, `shop_inventory`.
   - 각 서비스는 자기 DB만 연결하도록 설정(더 엄격히 하려면 서비스별 DB Role을 분리해 권한 레벨에서 타 DB 접근 차단).
2. **나머지 서비스 분리**:
   - `inventory-service`: 재고 조회/차감/복구 API 제공 (내부 전용 ClusterIP Service, 외부 Ingress 미노출!).
   - `order-service`: 주문 시 `catalog-service`에서 상품 가격 스냅샷을 조회하고, `inventory-service`에 재고 차감을 요청한 뒤 `shop_order` DB에 저장. (재고 차감 API에도 `orderId` 기반 **멱등키**를 전달해 재시도 시 이중 차감 방지!)
3. **REST vs gRPC 직접 비교 구현**:
   - 1차: `order-service → inventory-service` 통신을 Spring `RestClient`(HTTP/JSON)로 구현.
   - 2차: 동일한 재고 차감 계약을 `inventory.proto`로 정의해 gRPC 서버/클라이언트 추가 후 환경변수 토글(`INVENTORY_CLIENT=rest|grpc`)로 전환 가능하게 구성.

#### 🔬 검증 실험
- 각 서비스 Pod에서 타 서비스 DB 접속/JOIN이 코드상 완전히 제거되었는지 확인.
- `k6`로 주문 부하를 걸어 `REST` 모드 vs `gRPC` 모드의 `p50 / p95 / p99` 지연 시간, 초당 처리량, 네트워크 페이로드 크기를 비교 기록.

#### ✅ 완료 기준
- [ ] `catalog-service`, `inventory-service`, `order-service`가 각각 독립된 DB(`shop_catalog`, `shop_inventory`, `shop_order`)를 소유한다.
- [ ] `order → inventory` 재고 차감이 멱등키를 받아 중복 호출 시 재고가 두 번 줄지 않는다.
- [ ] REST vs gRPC 비교 실험 수치와 "우리 팀에서 언제 gRPC를 택하고 언제 REST를 유지할지" 기준을 정리했다.

---

### Step 7 · 분산 환경의 장애 격리: 복원력(Resilience) 패턴

#### 🎯 핵심 개념
- **동기 체인의 가용성 수학**: 세 서비스가 직렬로 동기 호출되고 각 가용성이 99%라면, 전체 가용성은 \(0.99^3 \approx 97.0\%\) 로 떨어집니다.
- **Cascading Failure (연쇄 장애)**: 하위 서비스가 즉시 에러를 내는 것보다 **응답 없이 10초씩 매달려 있는(Slow Failure)** 경우가 훨씬 치명적입니다.
- **5대 복원력 패턴**:
  - **Timeout**: Connect/Read 타임아웃을 반드시 짧고 명시적으로 설정.
  - **Retry (+ Exponential Backoff & Jitter)**: 일시적 오류에만, **멱등한 연산**에만, 제한된 횟수로 재시도(Retry Storm 방지!).
  - **Circuit Breaker**: 실패율/지연 비율이 임계치를 넘으면 회로를 열어(`OPEN`) 하위 서비스 호출 자체를 막고 즉시 실패(`Fast Fail`) → 일정 시간 후 `HALF_OPEN`으로 복구 탐지.
  - **Bulkhead**: 특정 하위 서비스 호출이 사용할 수 있는 동시 실행 수(세마포어/스레드풀)를 제한해 다른 기능 보호.
  - **Fallback**: 필수 아닌 기능(예: 추천 상품, 캐시된 상품 요약)은 대체 응답 반환.

#### 💥 먼저 겪어볼 문제
- `inventory-service`에 장애 주입 엔드포인트(또는 환경변수 `INJECT_DELAY_MS=5000`)를 추가해 5초 지연을 켭니다.
- 복원력 설정 없이 `order-service`에 동시 요청 30건을 보내면 `order-service`의 다른 엔드포인트(`GET /api/orders`)까지 전부 응답 불능에 빠지는 **연쇄 장애**를 확인합니다.

#### 🛠️ 직접 만들기
1. `order-service`에 **Resilience4j**(`resilience4j-spring-boot3`) 도입.
2. `catalog-service` 및 `inventory-service` 클라이언트 호출에 아래 정책 적용:
   - **TimeLimiter / HTTP Timeout**: Connect 1s, Read 2s.
   - **Retry**: 최대 2회, Exponential Backoff + Random Jitter (`inventory` 차감은 Step 6에서 멱등키를 붙였기 때문에 안전하게 재시도 가능!).
   - **Circuit Breaker**: 최근 10건 중 실패율 50% 이상 또는 느린 호출(1.5s 초과) 50% 이상 시 15초간 `OPEN`.
   - **Bulkhead**: `inventory` 호출 동시성 상한 설정 → `GET /api/orders`가 스레드를 빼앗기지 않도록 격리.
3. Actuator `/actuator/circuitbreakers`로 상태(`CLOSED / OPEN / HALF_OPEN`) 노출.

#### 🔬 검증 실험
1. `inventory-service`에 5초 지연 주입 → 처음 몇 건은 2초 타임아웃 후 실패하다가 Circuit Breaker가 `OPEN`되면 이후 요청은 **수 ms 내에 `503 Service Unavailable`** 로 빠르게 실패하고, `GET /api/orders`는 정상 응답(200) 유지 확인!
2. 지연을 0ms로 원복 → 15초 뒤 `HALF_OPEN` 테스트 호출 성공 후 자동으로 `CLOSED` 복귀 확인.

#### ✅ 완료 기준
- [ ] 하위 서비스 지연 시 Circuit Breaker 상태 전이(`CLOSED → OPEN → HALF_OPEN → CLOSED`) 로그와 응답 시간 변화를 기록했다.
- [ ] `inventory-service` 장애 중에도 `order-service`의 주문 목록 조회(`GET /api/orders`)가 정상 동작한다.
- [ ] "멱등하지 않은 API에 Retry를 걸면 왜 위험한가?"와 "Jitter 없이 Retry하면 어떤 일이 벌어지는가?"를 정리했다.

---

## Phase 3 · 이벤트 기반 MSA & 분산 관측성

> [!IMPORTANT]
> **인프라 확장 시점**
> Phase 1~2는 기존 `infra-k3s`(CNPG · Redis · Traefik)만으로 완주했습니다. 이제 Phase 3에서는 실무형 이벤트 기반 아키텍처와 관측성을 위해 `infra-k3s`의 ArgoCD(`apps/`)에 **메시지 브로커(Redpanda 또는 Kafka)** 와 **관측성 스택(OpenTelemetry · Tempo · Prometheus · Grafana)** 을 선언적으로 추가합니다.

---

### Step 8 · 비동기 분리 & Transactional Outbox + Kafka(Redpanda)

#### 🎯 핵심 개념
- **동기 vs 비동기 경계**: 주문 생성 응답을 기다리는 사용자에게 "알림 발송 완료"까지 동기적으로 기다리게 할 필요는 없습니다.
- **Dual Write 문제**: `order-service`가 DB에 주문을 커밋한 직후, Kafka에 이벤트를 발행하기 전에 Pod가 죽으면? 주문은 있는데 알림(또는 후속 처리) 이벤트는 영영 유실됩니다.
- **Transactional Outbox 패턴**: 주문 행과 `outbox_events` 행을 **같은 PostgreSQL 트랜잭션**에 함께 커밋 → 별도 Relay(Poller 또는 CDC)가 미발행 이벤트를 브로커로 전송.
- **At-Least-Once 전달 & Idempotent Consumer**: Outbox Relay는 네트워크 오류 시 같은 이벤트를 두 번 발행할 수 있으므로, Consumer는 반드시 `event_id` 중복 체크로 **멱등하게** 소비해야 합니다.
- **DLQ (Dead Letter Queue)**: 역직렬화 오류나 영구 실패 메시지를 무한 재시도하며 파티션을 막지 않도록 별도 토픽으로 격리.

```mermaid
sequenceDiagram
    participant C as Client
    participant O as order-service
    participant DB as shop_order DB
    participant R as Outbox Relay
    participant K as Redpanda / Kafka
    participant N as notification-service

    C->>O: POST /api/orders
    rect rgb(235, 245, 255)
        O->>DB: BEGIN TX
        O->>DB: INSERT orders
        O->>DB: INSERT outbox_events (status=PENDING)
        O->>DB: COMMIT TX
    end
    O-->>C: 201 Created (즉시 응답)
    R->>DB: SELECT PENDING outbox_events (SKIP LOCKED)
    R->>K: Publish order.created (event_id)
    R->>DB: UPDATE outbox_events SET status=PUBLISHED
    K->>N: Consume order.created
    N->>N: processed_events 중복 확인 후 알림 처리
```

#### 🛠️ 직접 만들기
1. **`infra-k3s`에 메시지 브로커 추가**:
   - `apps/redpanda/`(가볍고 Kafka API 100% 호환, 3노드 K3s 홈랩에 리소스 효율적) 또는 `apps/kafka/`(Strimzi Operator)를 ArgoCD Application으로 배포.
   - 토픽 생성: `order.created`, `order.created.dlq`.
2. **`order-service` Outbox 구현**:
   - `outbox_events(event_id UUID PK, aggregate_id, event_type, payload JSONB, status, created_at, published_at)` 테이블 생성.
   - 주문 저장과 같은 트랜잭션에 `OrderCreated` 이벤트 적재.
   - 스케줄러 Relay가 `FOR UPDATE SKIP LOCKED`로 미발행 이벤트를 읽어 Kafka에 발행 후 `PUBLISHED` 갱신 (다중 Pod 환경에서도 중복 조회 최소화).
3. **`notification-service` 분리 및 Consumer 구현**:
   - `notification-service`를 독립 서비스 + 별도 DB(`shop_notification`)로 분리.
   - `processed_events(event_id UUID PK, processed_at)` 테이블로 멱등 처리 (`INSERT ... ON CONFLICT DO NOTHING`).
   - 의도적 실패(독 메시지) 발생 시 3회 재시도 후 `order.created.dlq`로 전송.

#### 🔬 검증 실험
1. **장애 독립성 실험**: `notification-service`의 `replicas`를 `0`으로 내린 상태에서 주문 5건 생성 → 주문 API는 지연 없이 모두 `201` 성공, 브로커에 메시지 적재 확인 → 다시 `replicas: 1`로 올리면 밀린 5건이 모두 발송 완료됨을 확인.
2. **중복 발행 방어 실험**: Relay가 브로커 발행 직후 `PUBLISHED` 업데이트 전에 중단된 상황을 시뮬레이션(또는 동일 `event_id` 수동 재발행) → Consumer 로그에 소비 시도는 2번 찍혀도 실제 알림 저장은 1건만 남는지 확인.
3. **DLQ 실험**: 잘못된 payload 이벤트를 발행해 메인 컨슈머가 멈추지 않고 DLQ로 격리된 뒤 후속 정상 메시지를 계속 처리하는지 확인.

#### ✅ 완료 기준
- [ ] `notification-service`가 중단되어도 주문 API의 응답 시간과 성공률에 영향이 없다.
- [ ] 동일 `event_id` 중복 전달 시 부수효과가 정확히 1회만 실행된다.
- [ ] Outbox Poller 방식과 Debezium CDC(WAL 기반) 방식의 장단점을 비교해 정리했다.

---

### Step 9 · 분산 트랜잭션: Saga 패턴(보상 트랜잭션) & CQRS 맛보기

#### 🎯 핵심 개념
- **왜 MSA에서 2PC(분산 락 트랜잭션)를 피하는가?**: 여러 서비스 DB에 걸친 2PC는 코디네이터 장애 시 블로킹되고 처리량·가용성이 급락합니다.
- **Eventual Consistency (최종 일관성)**: 모든 서비스가 매 밀리초 일치하지는 않지만, 정상 흐름 또는 보상 흐름을 거쳐 결국 일관된 상태에 수렴합니다.
- **Saga 패턴 (Choreography vs Orchestration)**:
  - 긴 트랜잭션을 각 서비스의 로컬 트랜잭션 연쇄로 쪼개고, 중간 단계가 실패하면 앞서 성공한 단계를 **보상 트랜잭션(Compensating Transaction)** 으로 되돌립니다.
  - **Pivot Transaction**과 **보상 트랜잭션의 멱등성**(재고 복구 이벤트가 2번 와도 1번만 복구!)이 핵심입니다.
- **CQRS (Command Query Responsibility Segregation)** 맛보기:
  - 서비스가 쪼개져 `주문 상세 + 현재 상품명 + 배송/알림 상태`를 한 화면에서 조회해야 할 때, 매번 3개 서비스에 API Fan-out 하는 대신 이벤트를 구독해 읽기 전용 프로젝션 뷰(`order_summary_view`)를 유지하는 패턴.

```mermaid
sequenceDiagram
    participant O as order-service
    participant I as inventory-service
    participant P as payment-mock
    participant K as Kafka / Redpanda

    O->>K: 1. OrderCreated (status=PENDING)
    K->>I: Consume OrderCreated
    I->>I: 재고 차감 (성공)
    I->>K: 2. InventoryReserved
    K->>P: Consume InventoryReserved
    P->>P: 결제 승인 시도 (실패!)
    P->>K: 3. PaymentFailed
    K->>I: Consume PaymentFailed
    I->>I: 보상 트랜잭션: 재고 원복 (멱등)
    K->>O: Consume PaymentFailed
    O->>O: 주문 상태 CANCELLED로 전이
```

#### 💥 먼저 겪어볼 문제
- Step 6의 동기 구조에서 "재고 차감 성공 → 외부 결제 승인 실패" 상황을 만들었을 때, 보상 로직이 없으면 재고가 영구히 사라져 `초기 재고 ≠ 현재 재고 + 확정 주문` 불변식이 깨지는 것을 확인합니다.

#### 🛠️ 직접 만들기
1. **비동기 주문 Saga 흐름 전환 (Choreography 방식 권장, Orchestration과 비교 정리)**:
   - `POST /api/orders`는 주문을 `PENDING` 상태로 생성하고 Outbox로 `OrderCreated` 발행(`202 Accepted` 반환, 클라이언트는 `GET /api/orders/{id}`로 상태 확인).
   - `inventory-service`: `OrderCreated` 수신 → 재고 차감 성공 시 `InventoryReserved`, 재고 부족 시 `InventoryRejected` 발행.
   - `payment` 처리(모의 결제 모듈 또는 경량 서비스): `InventoryReserved` 수신 → 특정 금액/조건(예: `failPayment=true` 또는 금액 끝자리 `999`)이면 `PaymentFailed`, 아니면 `PaymentCompleted` 발행.
   - **보상 처리**:
     - `PaymentFailed` 수신 시 `inventory-service`는 차감했던 `orderId`의 재고를 정확히 1회만 복구(`inventory_reservations(order_id PK, status)` 테이블로 멱등 보장!).
     - `order-service`는 `PaymentCompleted` → `CONFIRMED`, `InventoryRejected` / `PaymentFailed` → `CANCELLED`로 상태 전이.
2. **(선택 확장) 미니 CQRS Read Model**:
   - `order-service`(또는 별도 `query-service`)가 `ProductUpdated` + `OrderConfirmed` 이벤트를 구독해 읽기 전용 `order_views` 테이블을 갱신 → 조회 시 타 서비스 호출 없이 단일 쿼리로 응답.

#### 🔬 검증 실험
1. **정상 흐름**: 주문 생성 → `PENDING` → 잠시 후 `CONFIRMED`, 재고 차감 유지.
2. **결제 실패 보상 흐름**: 결제 실패 조건으로 주문 생성 → 재고가 일시적으로 줄었다가 자동으로 원복되고 주문은 `CANCELLED`로 수렴 확인.
3. **보상 이벤트 중복 전달 실험**: 동일한 `PaymentFailed` 이벤트를 2번 발행해도 재고가 초기 수량 이상으로 불어나지 않음을 검증.

#### ✅ 완료 기준
- [ ] 정상 주문과 결제 실패 주문 모두 최종적으로 `초기 재고 = 현재 재고 + CONFIRMED 주문 수량`이 일치한다.
- [ ] 보상 이벤트 중복 수신 시에도 재고가 1회만 원복된다.
- [ ] Choreography Saga vs Orchestration Saga의 장단점과, Saga에서 "주문 생성 직후 `PENDING` 상태가 보이는 UX(최종 일관성)"를 실무에서 어떻게 다루는지 정리했다.

---

### Step 10 · 분산 관측성(Observability) & SLI/SLO로 아키텍처 완성하기

#### 🎯 핵심 개념
- **MSA의 마지막 난제**: 요청 하나가 `Traefik → order-service → PostgreSQL → Kafka → inventory-service → notification-service`를 거칠 때, "왜 100건 중 3건이 2초 넘게 걸렸는가?"는 단일 서버 로그(`grep`)로는 절대 못 찾습니다.
- **Observability 3기둥**:
  - **Traces (분산 추적)**: W3C `traceparent` 헤더(HTTP · gRPC · Kafka 메시지 헤더)로 전파되는 하나의 `trace_id`와 각 구간별 `span`.
  - **Metrics (RED 메트릭)**: Rate(초당 요청), Errors(에러율), Duration(지연 분포 `p50/p95/p99`).
  - **Structured Logs**: JSON 로그에 `trace_id`, `span_id`를 자동 삽입해 트레이스 ↔ 로그 즉시 연결.
- **SLI / SLO / Error Budget**: "가용성 99.9%"를 막연한 목표가 아니라 실제 측정 지표(SLI)와 허용 장애 예산(Error Budget)으로 정의.

#### 🛠️ 직접 만들기
1. **`infra-k3s`에 관측성 스택 추가**:
   - ArgoCD(`apps/`)로 **OpenTelemetry Collector + Grafana Tempo(Traces) + Prometheus(Metrics) + Grafana**(선택: Loki) 배포.
   - Traefik에도 OTel Tracing 활성화(`tracing.otlp`)해 진입점부터 트레이스 시작.
2. **전 서비스 계측(Instrumentation)**:
   - 모든 Spring Boot 서비스에 `opentelemetry-javaagent` 또는 `micrometer-tracing-bridge-otel` + `opentelemetry-exporter-otlp` + `micrometer-registry-prometheus` 적용.
   - 로그 패턴에 `%X{traceId:-} %X{spanId:-}` 추가.
   - **Kafka 헤더 전파**가 끊기지 않는지 확인(Spring Kafka Observation 활성화).
3. **SLI/SLO 대시보드 구성**:
   - Grafana에 `shop-lab` 대시보드 생성: 서비스별 RPS, 5xx 비율, p95 Latency, Circuit Breaker 상태, Kafka Consumer Lag.
   - 나만의 SLO 선언 (예: `조회 p95 < 100ms`, `주문 API 성공률 >= 99.5%`).

#### 🔬 검증 실험
1. **End-to-End Trace 추적**: 주문 1건을 보내고 Grafana Tempo에서 `trace_id`를 검색 → `Traefik → order-service → DB → Outbox/Kafka → inventory-service → notification-service`까지 하나의 워터폴로 이어지는지 확인.
2. **블라인드 병목 탐지 실험**: 임의의 서비스(예: `inventory-service` DB 쿼리 또는 `catalog-service` 캐시 미스)에 800ms 지연을 넣고, `k6` 부하를 건 뒤 Grafana 대시보드 → 느린 Trace 워터폴 → 로그 상관관계만으로 원인을 특정.

#### ✅ 완료 기준
- [ ] HTTP, gRPC, Kafka 비동기 경계를 넘어 하나의 `trace_id`로 전체 요청 흐름이 연결된다.
- [ ] Grafana에서 서비스별 RED 메트릭과 느린 Span을 직접 조회할 수 있다.
- [ ] Step 1(단일 모놀리스)에서 Step 10(이벤트 기반 관측 가능 MSA)까지의 아키텍처 진화와 각 단계에서 얻은 것·치른 비용을 한 장의 회고로 정리했다.

---

## 부록 · 실습 기록 템플릿 & Obsidian 노트 분리 가이드

### 1. 매 Step 완료 시 남길 실험 회고 템플릿
각 단계를 마칠 때마다 아래 4줄을 채워 두면, 나중에 면접·설계 리뷰에서 가장 강력한 자산이 됩니다.

```markdown
#### 🧪 Step N 실습 기록
- **실험 가설 vs 실제 결과**: (예: Pod 1대 종료 시 0% 실패를 예상했으나 preStop 없이는 3건 502 발생)
- **핵심 설계 결정**: (예: Readiness Probe + preStop 5s + Graceful Shutdown 조합 적용)
- **치른 비용(트레이드오프)**: (예: 배포 시간이 Pod당 최소 5~10초 늘어남)
- **재검토 조건**: (예: 초당 수천 건 트래픽에서 Drain 시간이 부족해질 때)
```

### 2. 내용이 많아졌을 때 추천 볼트 분리 구조
처음에는 새 볼트 파일 하나에 로드맵과 실험 기록을 쌓다가, 길어지면 아래처럼 MOC(Map of Content) 구조로 자연스럽게 나누면 좋습니다.

```text
02_Computer_Science/System_Architecture/
├── System_Architecture.md                  # 전체 개념 허브 (기존 노트)
├── ShopLab_Architecture_Course.md          # 실습 코스 허브 (로드맵 + 체크리스트)
└── ShopLab_Labs/
    ├── Phase1_Modular_Monolith_HA.md       # Step 1~4 개념 + 실험 수치/로그
    ├── Phase2_Strangler_MSA_Resilience.md  # Step 5~7 분리 기록 + REST vs gRPC 벤치마크
    └── Phase3_EventDriven_Observability.md # Step 8~10 Outbox/Saga/OTel 트러블슈팅
```

### 3. 완주 후 선택 심화 주제 (Bonus)
- **인증 경계(JWT / OAuth2 + OIDC)**: Traefik ForwardAuth 또는 Spring Cloud Gateway에서 토큰 검증 후 내부 서비스에 사용자 컨텍스트 전달.
- **CI/CD & 점진적 배포**: `infra-k3s`의 기존 **ARC(GitHub Actions Runner) + ArgoCD**로 이미지 자동 빌드·배포 파이프라인 구축 → Traefik Weighted Routing 또는 **Argo Rollouts**로 Canary 배포.
- **데이터 확장 심화**: PostgreSQL 파티셔닝, 해시/범위 기반 샤딩, Debezium CDC 기반 Outbox 대체.
