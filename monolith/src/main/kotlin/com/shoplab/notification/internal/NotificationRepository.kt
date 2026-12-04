package com.shoplab.notification.internal

import com.shoplab.notification.NotificationRecord
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class NotificationRepository(
    private val jdbcClient: JdbcClient
) {

   /**
     * `notifications (order_id, message)`에 INSERT하고
     * `RETURNING id, order_id, message, sent_at`으로 NotificationRecord를 반환하세요.
     */
    fun insert(orderId: Long, message: String): NotificationRecord {
      val sql = """
        INSERT INTO notifications (order_id, message)
        VALUES (:orderId, :message)
        RETURNING id, order_id, message, sent_at
      """.trimIndent()

      return jdbcClient.sql(sql)
        .param("orderId", orderId)
        .param("message", message)
        .query(NotificationRecord::class.java)
        .single()
    }
}
