package com.shoplab.notification

/**
 * Notification 모듈의 외부 공개 진입점(Public Facade).
 * Step 1에서는 동기 호출 + 지연/장애 주입 파라미터로 리틀의 법칙 및 트랜잭션 롤백을 실험합니다.
 * Step 8에서는 이 경계가 Kafka/Redpanda 비동기 이벤트로 대체됩니다.
 */
interface NotificationFacade {
    fun sendOrderConfirmation(
        orderId: Long,
        message: String,
        delayMs: Long? = null,
        fail: Boolean = false
    ): NotificationRecord
}
