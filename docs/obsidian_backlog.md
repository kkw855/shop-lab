# Obsidian 기록 백로그 (`shop-lab`)

이 문서는 `shop-lab` 실습을 진행하면서 Obsidian 볼트(`/Users/kkw855/Obsidian/obsidian-llm-wiki`)에 직접 기록할 **ADR**과 **Troubleshooting** 항목을 단계별로 정리한 목록입니다.

- **ADR 저장 위치**: `20_Architecture_ADR/Backend_Services/` *(현재 비어 있어 `ADR-001`부터 바로 시작 가능)*
  - 기존 형식 참고: `type: adr`, `status: Accepted`, `📌 1. Context → ⚖️ 2. Alternatives → 🎯 3. Decision → 🚀 4. Consequences → 🔗 관련 노트`
- **Troubleshooting 저장 위치**: `50_Troubleshooting/`
  - 기존 형식 참고: `type: troubleshooting`, `status: Resolved`, `🐛 문제 상황 → 🔍 원인 분석 → ✅ 해결 방법`

---

## 1. `20_Architecture_ADR/Backend_Services/` — 추천 ADR 목록

> **원칙**: "되돌리기 어렵거나, 트레이드오프가 뚜렷하고, 나중에 면접/설계 리뷰에서 왜 그렇게 결정했는지 설명할 가치가 있는 선택"만 ADR로 남깁니다.

| 권장 파일명 | 작성 시점 | 핵심 결정 (Decision) | 비교할 대안 (Alternatives) | 연결할 기존/관련 노트 |
| --- | :---: | --- | --- | --- |
| `ADR-001_Modular_Monolith_First_And_Module_Boundaries.md` | **Step 1 (지금!)** | MSA를 바로 쪼개지 않고 단일 배포 단위에서 `public Facade` + `internal` 패키지 + **DB Cross-FK 금지** + **ArchUnit 강제**로 Modular Monolith 선구축 | A: 처음부터 4개 MSA 분리 / B: 전통적 Layered Monolith (JPA 연관관계 + Cross-JOIN) / C: Modular Monolith + ArchUnit | `[[ADR-001_ArgoCD_Access_Model]]` (내부 전용 Ingress 정책) |
| `ADR-002_Shared_CNPG_Logical_DB_And_Container_Resource_Budget.md` | **Phase 0~1 (지금!)** | 별도 PG 클러스터 대신 기존 3인스턴스 CNPG에 `Database` CR로 논리 DB 분리 + 모든 워크로드에 명시적 CPU/RAM Limit & JVM `MaxRAMPercentage=50` 적용 | A: 서비스별 별도 CNPG Cluster 배포 / B: CPU Limit 생략 / C: 단일 CNPG 논리 DB + 엄격한 리소스·커넥션 예산 | `[[K3s_Workload_Without_CPU_Limit_Starves_Control_Plane]]` |
| `ADR-003_Inventory_Concurrency_And_Order_Idempotency.md` | **Step 2** | 재고 차감은 **조건부 원자적 UPDATE**(`WHERE stock >= :qty`), 주문 중복 방지는 **`Idempotency-Key` + DB `UNIQUE`** 채택 | A: 애플리케이션 락 / B: 비관적 락(`FOR UPDATE`) / C: 낙관적 락(`version`+재시도) / D: 조건부 원자적 UPDATE | Step 2 `k6` 동시성 실험 수치 |
| `ADR-004_Read_Write_Splitting_And_Graceful_Shutdown.md` | **Step 3** | CNPG `postgres-rw` / `postgres-ro` 분리(`@Transactional(readOnly=true)` 라우팅) + `preStop` + Spring Graceful Shutdown + `podAntiAffinity` | A: 단일 RW 엔드포인트 유지 / B: 애플리케이션 라우팅 DataSource / C: Pgpool-II 프록시 | 복제 지연(Replication Lag) 트레이드오프 |
| `ADR-005_Catalog_Cache_Aside_With_After_Commit_Eviction.md` | **Step 4** | Redis Sentinel 기반 Cache-Aside + TTL Jitter + `@TransactionalEventListener(AFTER_COMMIT)` 무효화 + Redis 장애 시 DB Fallback + Traefik Rate Limit | A: Write-Through / B: TTL-only / C: Cache-Aside + AFTER_COMMIT Eviction | 캐시 스탬피드·일관성 창(window) |
| `ADR-006_Strangler_Fig_Migration_Via_Traefik_Gateway.md` | **Step 5** | 클라이언트 URL 변경 없이 Traefik 경로 라우팅(`/api/products` → `catalog-service`)으로 점진적 분리 | A: Big-Bang 재작성 / B: 별도 API Gateway(Spring Cloud Gateway) 도입 / C: 기존 Traefik 재활용 Strangler Fig | `[[Traefik]]` |
| `ADR-007_Database_Per_Service_And_REST_vs_gRPC.md` | **Step 6** | 물리적 DB 소유권 분리 + 주문 시 상품 가격 스냅샷 저장 + 외부 REST / 내부 고빈도 호출 프로토콜 선택 기준(실측 p95·복잡도 비교) | A: Shared DB 유지 / B: 내부 전면 REST / C: 내부 선택적 gRPC(Protobuf) | Step 6 REST vs gRPC 벤치마크 |
| `ADR-008_Resilience_Policy_For_Sync_Service_Calls.md` | **Step 7** | Resilience4j 조합(짧은 Timeout + 멱등 연산 한정 Exponential Backoff/Jitter Retry + Circuit Breaker + Bulkhead) | A: 기본 무제한 타임아웃 / B: 단순 고정 Retry / C: 조합형 Resilience 정책 | 직렬 가용성 $0.99^3$ 수학 근거 |
| `ADR-009_Transactional_Outbox_And_Choreography_Saga.md` | **Step 8~9** | Dual Write 제거를 위한 Transactional Outbox(`SKIP LOCKED`) + Idempotent Consumer + DLQ, 분산 트랜잭션은 Choreography Saga + 멱등 보상 채택 | A: 2PC(XA) / B: Best-effort Dual Write / C: Outbox + Choreography Saga vs Orchestration Saga | `[[ADR-001_Modular_Monolith_First_And_Module_Boundaries]]` |

---

## 2. `50_Troubleshooting/` — 추천 Troubleshooting 목록

> **원칙**: 실제 환경에서 겪었거나, 의도적 장애 주입(Chaos/Fault Harness)으로 **재현 → 원인 로그 추적 → 수치로 해결 검증**한 사건을 기록합니다. (추측이나 교과서 요약이 아니라 실제 출력/에러 로그가 근거!)

### 지금~Phase 1 (Step 1~4)에서 나올 핵심 Troubleshooting
1. **`Spring_Transaction_Missing_Causes_Phantom_Stock_Loss.md`** *(Step 1 — 의도적 재현)*
   - **현상**: `POST /api/orders` (`failNotification=true`) 요청이 `502`로 실패했는데, `GET /api/products/{id}` 재고가 5 → 4로 영구 증발 (`초기 재고 ≠ 현재 재고 + 확정 주문`).
   - **원인**: `@Transactional` 부재(또는 Checked Exception / self-invocation)로 재고 차감 SQL이 별도 커밋된 뒤 후속 단계 예외 발생.
   - **해결**: 트랜잭션 경계 통합 + `Step1AcceptanceTest` / `step1-tx-rollback.sh`로 불변식 자동 검증.
2. **`Docker_Apple_Silicon_Image_Exec_Format_Error_On_K3s.md`** *(Step 1 배포 시 자주 마주치는 실전 이슈)*
   - **현상**: macOS(`arm64`)에서 빌드·푸시한 이미지를 MS-A2(`amd64`) K3s에 띄울 때 `CrashLoopBackOff` + `exec /bin/sh: exec format error`.
   - **원인**: Docker 기본 타깃 플랫폼이 호스트(`linux/arm64`)로 빌드됨.
   - **해결**: `docker buildx build --platform linux/amd64` 명시 (또는 multi-arch 빌드).
3. **`Lost_Update_Overselling_Under_Read_Committed.md`** *(Step 2 — `k6` 재현)*
   - **현상**: 재고 1개 상품에 20명 동시 주문 시 `201 Created` 2건 이상 발생(초과 판매).
   - **원인**: PostgreSQL 기본 `Read Committed`에서 `SELECT stock` → 앱 분기 → `UPDATE SET stock = :next` 사이의 Race Condition(Lost Update).
   - **해결**: 조건부 원자적 `UPDATE ... WHERE stock >= :qty` (영향 행 수 0 → `409 Conflict`) + `Idempotency-Key` UNIQUE 제약.
4. **`Rolling_Update_502_Without_PreStop_And_Graceful_Shutdown.md`** *(Step 3 — 무중단 배포 장애 재현)*
   - **현상**: `k6` 부하 중 `kubectl rollout restart` 또는 `kubectl delete pod` 시 502/Connection Reset 발생.
   - **원인**: kube-proxy/Traefik 엔드포인트 제거 전파보다 Pod `SIGTERM` 종료가 먼저 진행되는 비동기 레이스 컨디션.
   - **해결**: `lifecycle.preStop(sleep 5)` + Spring `server.shutdown=graceful` + `terminationGracePeriodSeconds` 조합으로 0% 실패 달성.
5. **`Stale_Cache_After_DB_Update_Before_Transaction_Commit.md`** *(Step 4)*
   - **현상**: 상품 가격 수정 직후 조회 시 구버전 가격이 캐시에 다시 채워져(Stale Cache) TTL 만료 전까지 남는 현상.
   - **원인**: DB 트랜잭션 커밋 **이전**에 캐시를 삭제하면, 동시 읽기 요청이 커밋 전 스냅샷을 DB에서 읽어 구버전 값을 캐시에 재적재.
   - **해결**: `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` 시점으로 캐시 무효화 이동.

### Phase 2~3 (Step 5~10)에서 나올 핵심 Troubleshooting
6. **`Monolith_Slow_Endpoint_Starves_Unrelated_Order_API.md`** *(Step 5 — Blast Radius 실측)*
   - 느린 상품/알림 요청이 Tomcat 스레드풀과 HikariCP 커넥션 풀을 고갈시켜 무관한 주문 API까지 전면 마비 → `catalog-service` 분리·격리로 해결.
7. **`Slow_Downstream_Cascading_Failure_Across_MSA.md`** *(Step 7 — Slow Failure)*
   - `inventory-service` 5초 지연이 `order-service`의 `GET /api/orders`까지 마비시키는 현상 → Timeout + Circuit Breaker + Bulkhead로 `OPEN` 시 수 ms Fast Fail 확인.
8. **`CNPG_Max_Connections_Exhausted_After_MSA_Split.md`** *(Step 6~8 — 실제 `infra-k3s` 8개+ DB 공존 환경 이슈)*
   - 서비스·Pod 증가로 공유 CNPG `max_connections=100` 포화 → `FATAL: sorry, too many clients already` → HikariCP 풀 사이징 및 CNPG `Pooler(PgBouncer)` 적용.
9. **`Dual_Write_Event_Loss_And_Duplicate_Consumer_Delivery.md`** *(Step 8~9)*
   - DB 커밋 후 브로커 발행 실패로 이벤트 유실, 반대로 Outbox Relay 재전송으로 중복 소비 발생 → Transactional Outbox + `processed_events` 멱등 소비 + 보상 트랜잭션 멱등화.
10. **`Broken_Trace_Context_Across_Kafka_Async_Boundary.md`** *(Step 10)*
    - HTTP 구간은 이어지는데 Kafka Producer → Consumer 구간에서 `trace_id`가 끊어지는 문제 → Spring Kafka Observation / W3C `traceparent` 헤더 전파 활성화로 해결.
