package com.shoplab.order.internal

import com.shoplab.order.OrderStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

data class OrderEntity(
    val id: Long,
    val productId: Long,
    val quantity: Int,
    val unitPrice: Long,
    val status: OrderStatus,
    val createdAt: Instant
)

@Repository
class OrderRepository(
    private val jdbcClient: JdbcClient
) {

    /**
     * `orders (product_id, quantity, unit_price, status)`에 INSERT하고
     * `RETURNING id, product_id, quantity, unit_price, status, created_at`으로 OrderEntity를 반환하세요.
     */
    fun insert(productId: Long, quantity: Int, unitPrice: Long, status: OrderStatus): OrderEntity {
      val sql = """
        INSERT INTO orders (product_id, quantity, unit_price, status)
        VALUES (:productId, :quantity, :unitPrice, :status)
        RETURNING id, product_id, quantity, unit_price, status, created_at
      """.trimIndent()

      return jdbcClient.sql(sql)
        .param("productId", productId)
        .param("quantity", quantity)
        .param("unitPrice", unitPrice)
        .param("status", status.name)
        .query(OrderEntity::class.java)
        .single()
    }

    /**
     * `orders` 테이블에서 `id`로 주문을 조회하세요 (없으면 null).
     */
    fun findById(id: Long): OrderEntity? {
      val sql = """
        SELECT id, product_id, quantity, unit_price, status, created_at
        FROM orders
        WHERE id = :id
      """.trimIndent()

      return jdbcClient.sql(sql)
        .param("id", id)
        .query(OrderEntity::class.java)
        .optional()
        .orElse(null)
    }
}
