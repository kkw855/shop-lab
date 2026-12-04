package com.shoplab.catalog.internal

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.time.Instant

data class ProductEntity(
  val id: Long,
  val name: String,
  val price: Long,
  val updatedAt: Instant
)

@Repository
class ProductRepository(
  private val jdbcClient: JdbcClient
) {

  /**
   * `products` 테이블에 상품을 INSERT하고 생성된 행(`RETURNING id, name, price, updated_at`)을 반환하세요.
   */
  fun insert(name: String, price: Long): ProductEntity {
    val sql = """
            INSERT INTO products (name, price)
            VALUES (:name, :price)
            RETURNING id, name, price, updated_at
        """.trimIndent()

    return jdbcClient.sql(sql)
      .param("name", name)
      .param("price", price)
      .query(ProductEntity::class.java)
      .single()
  }

  /**
   * `products` 테이블에서 `id`로 상품을 조회하고, 없으면 null을 반환하세요.
   */
  fun findById(id: Long): ProductEntity? {
    val sql = """
      SELECT id, name, price, updated_at
      FROM products
      WHERE id = :id
    """.trimIndent()

    return jdbcClient.sql(sql)
      .param("id", id)
      .query(ProductEntity::class.java)
      .optional()
      .orElse(null)
  }
}
