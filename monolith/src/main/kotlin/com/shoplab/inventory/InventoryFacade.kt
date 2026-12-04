package com.shoplab.inventory

/**
 * Inventory 모듈의 외부 공개 진입점(Public Facade).
 * 다른 모듈은 `inventories` 테이블이나 Repository에 직접 접근하지 않고 이 인터페이스만 호출합니다.
 */
interface InventoryFacade {
    fun initializeStock(productId: Long, initialStock: Int): InventoryView
    fun getStock(productId: Long): Int
    fun decreaseStock(productId: Long, quantity: Int): InventoryView
}
