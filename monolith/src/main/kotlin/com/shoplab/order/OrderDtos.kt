package com.shoplab.order

import jakarta.validation.constraints.Min
import java.time.Instant

enum class OrderStatus {
    PENDING,
    CONFIRMED,
    CANCELLED
}

data class CreateOrderRequest(
    @field:Min(1)
    val productId: Long,
    @field:Min(1)
    val quantity: Int,
    /**
     * Step 1/5 지연 주입 하네스: 알림 처리 시 의도적 지연(ms). null이면 application.yml 기본값 사용.
     */
    @field:Min(0)
    val notificationDelayMs: Long? = null,
    /**
     * Step 1 장애 주입 하네스: true면 알림 단계에서 NotificationFailedException을 발생시켜
     * @Transactional 유무에 따른 재고 롤백/증발 여부를 재현합니다.
     */
    val failNotification: Boolean = false
)

data class OrderResponse(
    val id: Long,
    val productId: Long,
    val quantity: Int,
    val unitPrice: Long,
    val status: OrderStatus,
    val createdAt: Instant
)
