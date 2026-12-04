package com.shoplab.inventory.internal

import com.shoplab.common.InsufficientStockException
import com.shoplab.common.ProductNotFoundException
import com.shoplab.inventory.InventoryFacade
import com.shoplab.inventory.InventoryView
import org.springframework.stereotype.Service

@Service
class InventoryService(
    private val inventoryRepository: InventoryRepository
) : InventoryFacade {

    /**
     * `inventoryRepository.insert(productId, initialStock)` 호출 후 InventoryView 반환.
     */
    override fun initializeStock(productId: Long, initialStock: Int): InventoryView {
      inventoryRepository.insert(productId, initialStock)
      return InventoryView(productId, initialStock)
    }

    /**
     * 현재 재고 조회. 없으면 `ProductNotFoundException(productId)` 발생.
     */
    override fun getStock(productId: Long): Int {
      return inventoryRepository.findStockByProductId(productId) ?: throw ProductNotFoundException(productId)
    }

    /**
     * 1. 현재 재고 조회 (없으면 `ProductNotFoundException`)
     * 2. `currentStock < quantity`이면 `InsufficientStockException(productId, quantity, currentStock)` 발생
     * 3. `val nextStock = currentStock - quantity` 계산 후 `inventoryRepository.updateStock(productId, nextStock)`
     *    (의도적 Step 1 단순 구현 — Step 2에서 k6 20 동시 요청으로 Lost Update/Overselling을 직접 재현!)
     * 4. `InventoryView(productId, nextStock)` 반환
     */
    override fun decreaseStock(productId: Long, quantity: Int): InventoryView {
      val currentStock = inventoryRepository.findStockByProductId(productId) ?: throw ProductNotFoundException(productId)
      val nextStock = currentStock - quantity
      if (nextStock < 0)
        throw InsufficientStockException(productId, quantity, currentStock)
      inventoryRepository.updateStock(productId, nextStock)
      return InventoryView(productId, nextStock)
    }
}
