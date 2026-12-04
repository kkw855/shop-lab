package com.shoplab.catalog

/**
 * Catalog 모듈의 외부 공개 진입점(Public Facade).
 * 다른 모듈(order 등)은 `com.shoplab.catalog.internal`을 직접 참조하지 않고 이 인터페이스만 호출합니다.
 */
interface CatalogFacade {
    fun getProductSnapshot(productId: Long): ProductSnapshot
}
