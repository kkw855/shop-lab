package com.shoplab.notification.internal

import com.shoplab.common.NotificationFailedException
import com.shoplab.notification.NotificationFacade
import com.shoplab.notification.NotificationRecord
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class NotificationService(
    private val notificationRepository: NotificationRepository,
    @Value("\${shoplab.notification.default-delay-ms:0}")
    private val defaultDelayMs: Long
) : NotificationFacade {

    /**
     * 1. `val effectiveDelay = delayMs ?: defaultDelayMs`가 0보다 크면 `Thread.sleep(effectiveDelay)`로 외부 I/O 지연 시뮬레이션
     * 2. `if (fail) throw NotificationFailedException(orderId)`로 알림 실패 시뮬레이션
     * 3. `notificationRepository.insert(orderId, message)` 저장 후 반환
     */
    override fun sendOrderConfirmation(
        orderId: Long,
        message: String,
        delayMs: Long?,
        fail: Boolean
    ): NotificationRecord {
      val effectiveDelay = delayMs ?: defaultDelayMs
      if (effectiveDelay > 0)
        Thread.sleep(effectiveDelay)
      if (fail)
        throw NotificationFailedException(orderId)
      return notificationRepository.insert(orderId, message)
    }
}
