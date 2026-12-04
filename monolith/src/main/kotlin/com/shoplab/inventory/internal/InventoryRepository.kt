package com.shoplab.inventory.internal

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

@Repository
class InventoryRepository(
    private val jdbcClient: JdbcClient
) {

    /**
     * `inventories (product_id, stock)`에 초기 재고를 INSERT하세요.
     */
    fun insert(productId: Long, initialStock: Int) {
      val sql = """
        INSERT INTO inventories (product_id, stock)
        VALUES (:productId, :initialStock)
      """.trimIndent()

      jdbcClient.sql(sql)
        .param("productId", productId)
        .param("initialStock", initialStock)
        .update()
    }


    /**
     * `inventories` 테이블에서 `product_id`의 현재 `stock`을 조회하세요 (없으면 null).
     */
    fun findStockByProductId(productId: Long): Int? {
      val sql = """
        SELECT stock
        FROM inventories
        WHERE product_id = :productId
      """.trimIndent()

      return jdbcClient.sql(sql)
        .param("productId", productId)
        .query(Int::class.java)
        .optional()
        .orElse(null)
    }


    /**
     * `UPDATE inventories SET stock = :newStock WHERE product_id = :productId` 실행.
     * (Step 1에서는 의도적으로 단순 SET UPDATE를 사용해 두고, Step 2에서 동시성 Overselling을 재현한 뒤
     *  조건부 원자적 UPDATE로 개선합니다.)
     */
    fun updateStock(productId: Long, newStock: Int): Int {
      val sql = """
        UPDATE inventories
        SET stock = :newStock
        WHERE product_id = :productId
      """.trimIndent()

      return jdbcClient.sql(sql)
        .param("productId", productId)
        .param("newStock", newStock)
        .update()
    }
}
