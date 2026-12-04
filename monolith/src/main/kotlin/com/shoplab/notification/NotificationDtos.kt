package com.shoplab.notification

import java.time.Instant

data class NotificationRecord(
    val id: Long,
    val orderId: Long,
    val message: String,
    val sentAt: Instant
)
