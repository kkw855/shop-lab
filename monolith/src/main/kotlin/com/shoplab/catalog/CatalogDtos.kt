package com.shoplab.catalog

import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import java.time.Instant

data class CreateProductRequest(
    @field:NotBlank
    val name: String,
    @field:Min(0)
    val price: Long,
    @field:Min(0)
    val initialStock: Int
)

data class ProductResponse(
    val id: Long,
    val name: String,
    val price: Long,
    val stock: Int,
    val updatedAt: Instant
)

/**
 * 다른 Bounded Context(예: order)가 상품 정보를 참조할 때 사용하는 읽기 전용 스냅샷.
 * Phase 2(Step 6)에서 catalog-service 분리 시 그대로 HTTP/gRPC 응답 계약이 됩니다.
 */
data class ProductSnapshot(
    val id: Long,
    val name: String,
    val price: Long
)
