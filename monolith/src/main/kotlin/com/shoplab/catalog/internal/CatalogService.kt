package com.shoplab.catalog.internal

import com.shoplab.catalog.CatalogFacade
import com.shoplab.catalog.CreateProductRequest
import com.shoplab.catalog.ProductResponse
import com.shoplab.catalog.ProductSnapshot
import com.shoplab.common.ProductNotFoundException
import com.shoplab.inventory.InventoryFacade
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class CatalogService(
    private val productRepository: ProductRepository,
    private val inventoryFacade: InventoryFacade
) : CatalogFacade {

    /**
     * 1. `productRepository.insert(request.name, request.price)`로 상품 저장
     * 2. `inventoryFacade.initializeStock(product.id, request.initialStock)`로 초기 재고 등록
     *    (주의: InventoryRepository를 직접 주입하지 말고 반드시 InventoryFacade 경계를 통과할 것!)
     * 3. ProductResponse 반환
     */
    @Transactional
    fun createProduct(request: CreateProductRequest): ProductResponse {
      val product = productRepository.insert(request.name, request.price)
      val inventory = inventoryFacade.initializeStock(product.id, request.initialStock)
      return ProductResponse(
        product.id,
        product.name,
        product.price,
        inventory.stock,
        product.updatedAt
      )
    }

    /**
     * 1. `productRepository.findById(id)` 조회 — 없으면 `ProductNotFoundException(id)` 발생
     * 2. `inventoryFacade.getStock(id)`로 현재 재고 조회
     * 3. ProductResponse 반환
     */
    @Transactional(readOnly = true)
    fun getProduct(id: Long): ProductResponse {
      val product = productRepository.findById(id) ?: throw ProductNotFoundException(id)
      val stock = inventoryFacade.getStock(id)
      return ProductResponse(
        product.id,
        product.name,
        product.price,
        stock,
        product.updatedAt
      )
    }

    /**
     * 다른 모듈(`order`)이 호출하는 Public Facade 구현.
     * `productRepository.findById(productId)` 조회 후 없으면 `ProductNotFoundException(productId)` 발생,
     * 있으면 `ProductSnapshot`으로 변환해 반환하세요.
     */
    @Transactional(readOnly = true)
    override fun getProductSnapshot(productId: Long): ProductSnapshot {
      val product = productRepository.findById(productId) ?: throw ProductNotFoundException(productId)
      return ProductSnapshot(product.id, product.name, product.price)
    }
}
