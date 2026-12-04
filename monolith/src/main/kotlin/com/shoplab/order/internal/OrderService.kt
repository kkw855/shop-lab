package com.shoplab.order.internal

import com.shoplab.catalog.CatalogFacade
import com.shoplab.common.OrderNotFoundException
import com.shoplab.inventory.InventoryFacade
import com.shoplab.notification.NotificationFacade
import com.shoplab.order.CreateOrderRequest
import com.shoplab.order.OrderResponse
import com.shoplab.order.OrderStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class OrderService(
    private val catalogFacade: CatalogFacade,
    private val inventoryFacade: InventoryFacade,
    private val notificationFacade: NotificationFacade,
    private val orderRepository: OrderRepository
) {

    /**
     * 핵심 트랜잭션 실험 지점!:
     * 1. `catalogFacade.getProductSnapshot(request.productId)`로 상품 가격 스냅샷 조회
     * 2. `inventoryFacade.decreaseStock(request.productId, request.quantity)`로 재고 차감
     * 3. `orderRepository.insert(productId, quantity, snapshot.price, OrderStatus.CONFIRMED)`로 주문 저장
     * 4. `notificationFacade.sendOrderConfirmation(...)` 동기 호출
     *    (`delayMs = request.notificationDelayMs`, `fail = request.failNotification`)
     * 5. `OrderResponse` 반환
     *
     * 실험 팁:
     * - 먼저 `@Transactional`을 잠깐 주석 처리하고 `harness/fault/step1-tx-rollback.sh` 또는
     *   `Step1AcceptanceTest`를 실행해 "재고만 증발하는 불변식 위반"을 직접 눈으로 확인해 보세요!
     * - 그 다음 `@Transactional`을 다시 켜고 재고가 정확히 롤백되는지 확인하세요.
     */
    @Transactional
    fun createOrder(request: CreateOrderRequest): OrderResponse {
      val snapshot = catalogFacade.getProductSnapshot(request.productId)
      inventoryFacade.decreaseStock(request.productId, request.quantity)
      val order = orderRepository.insert(request.productId, request.quantity, snapshot.price,
        OrderStatus.CONFIRMED)
      notificationFacade.sendOrderConfirmation(order.id,
        "Order #${order.id} confirmed (${snapshot.name} x${request.quantity})",
        request.notificationDelayMs, request.failNotification)
      return OrderResponse(order.id, order.productId, request.quantity, snapshot.price,
        order.status, order.createdAt)
    }

    /**
     * `orderRepository.findById(id)` 조회 후 없으면 `OrderNotFoundException(id)` 발생,
     * 있으면 `OrderResponse`로 변환해 반환하세요.
     */
    @Transactional(readOnly = true)
    fun getOrder(id: Long): OrderResponse {
      val order = orderRepository.findById(id) ?: throw OrderNotFoundException(id)
      return OrderResponse(order.id, order.productId, order.quantity, order.unitPrice, order.status, order.createdAt)
    }
}
