@file:Suppress("NonAsciiCharacters")

package com.shoplab

import com.shoplab.catalog.CreateProductRequest
import com.shoplab.catalog.ProductResponse
import com.shoplab.order.CreateOrderRequest
import com.shoplab.order.OrderResponse
import com.shoplab.order.OrderStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.web.servlet.client.RestTestClient
import org.springframework.test.web.servlet.client.expectBody
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * Step 1 인수 테스트 하네스 (Testcontainers PostgreSQL + Flyway 실제 스키마 기반).
 *
 * 사용법:
 * - 스텁을 구현하기 전에는 501 Not Implemented로 실패합니다.
 * - 각 모듈의 Repository/Service 를 구현한 뒤 `./gradlew test`가 전부 초록불이 되는 것이 Step 1 코드 완료 기준입니다.
 * - 실험 2: OrderService.createOrder에서 `@Transactional`을 잠깐 제거하고 3번 테스트를 돌려
 *   "재고만 증발하고 주문은 남지 않는 불변식 위반"을 직접 재현해 보세요.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@AutoConfigureRestTestClient
class Step1AcceptanceTest {

    companion object {
        @Container
        @ServiceConnection
        @JvmStatic
        val postgres: PostgreSQLContainer = PostgreSQLContainer("postgres:18-alpine")
    }

    @Autowired
    private lateinit var restTestClient: RestTestClient

    @Autowired
    private lateinit var jdbcClient: JdbcClient

    @Test
    fun `상품 등록 후 조회하면 상품 정보와 초기 재고 및 X-Served-By 헤더를 반환한다`() {
        val created = restTestClient.post()
            .uri("/api/products")
            .body(CreateProductRequest(name = "Mechanical Keyboard", price = 150_000, initialStock = 5))
            .exchange()
            .expectStatus().isCreated
            .expectHeader().exists("X-Served-By")
            .expectBody<ProductResponse>()
            .returnResult()
            .responseBody!!

        assertThat(created.id).isPositive()
        assertThat(created.name).isEqualTo("Mechanical Keyboard")
        assertThat(created.price).isEqualTo(150_000)
        assertThat(created.stock).isEqualTo(5)

        val fetched = restTestClient.get()
            .uri("/api/products/{id}", created.id)
            .exchange()
            .expectStatus().isOk
            .expectHeader().exists("X-Served-By")
            .expectBody<ProductResponse>()
            .returnResult()
            .responseBody!!

        assertThat(fetched.id).isEqualTo(created.id)
        assertThat(fetched.stock).isEqualTo(5)
    }

    @Test
    fun `정상 주문 시 재고가 차감되고 상태 불변식과 알림 기록이 유지된다`() {
        val initialStock = 5
        val product = createProduct(name = "4K Monitor", price = 450_000, initialStock = initialStock)

        val order = restTestClient.post()
            .uri("/api/orders")
            .body(CreateOrderRequest(productId = product.id, quantity = 2))
            .exchange()
            .expectStatus().isCreated
            .expectHeader().exists("X-Served-By")
            .expectBody<OrderResponse>()
            .returnResult()
            .responseBody!!

        assertThat(order.id).isPositive()
        assertThat(order.productId).isEqualTo(product.id)
        assertThat(order.quantity).isEqualTo(2)
        assertThat(order.unitPrice).isEqualTo(450_000)
        assertThat(order.status).isEqualTo(OrderStatus.CONFIRMED)

        // GET /api/orders/{id} 조회 검증
        val fetchedOrder = restTestClient.get()
            .uri("/api/orders/{id}", order.id)
            .exchange()
            .expectStatus().isOk
            .expectBody<OrderResponse>()
            .returnResult()
            .responseBody!!
        assertThat(fetchedOrder.id).isEqualTo(order.id)

        // 도메인 상태 불변식 검증: initial_stock == current_stock + SUM(CONFIRMED orders)
        val afterProduct = getProduct(product.id)
        val confirmedQty = sumConfirmedOrders(product.id)
        assertThat(afterProduct.stock).isEqualTo(3)
        assertThat(afterProduct.stock + confirmedQty).isEqualTo(initialStock)

        // 알림 기록 검증
        val notificationCount = jdbcClient.sql("SELECT COUNT(*) FROM notifications WHERE order_id = :orderId")
            .param("orderId", order.id)
            .query(Int::class.java)
            .single()
        assertThat(notificationCount).isEqualTo(1)
    }

    @Test
    fun `알림 단계에서 예외가 발생하면 트랜잭션이 롤백되어 재고가 증발하지 않는다`() {
        val initialStock = 5
        val product = createProduct(name = "Wireless Mouse", price = 89_000, initialStock = initialStock)

        restTestClient.post()
            .uri("/api/orders")
            .body(CreateOrderRequest(productId = product.id, quantity = 1, failNotification = true))
            .exchange()
            .expectStatus().isEqualTo(HttpStatus.BAD_GATEWAY)

        // 원자성 검증: 재고 차감과 주문 저장이 모두 롤백되어야 불변식(5 == 5 + 0)이 유지됨
        val afterProduct = getProduct(product.id)
        val confirmedQty = sumConfirmedOrders(product.id)
        assertThat(afterProduct.stock)
            .describedAs("알림 실패 시 @Transactional 롤백으로 재고가 원래 값(5)으로 유지되어야 합니다.")
            .isEqualTo(initialStock)
        assertThat(confirmedQty).isEqualTo(0)
        assertThat(afterProduct.stock + confirmedQty).isEqualTo(initialStock)
    }

    @Test
    fun `재고보다 많은 수량을 주문하면 409 Conflict를 반환하고 재고는 유지된다`() {
        val product = createProduct(name = "Limited GPU", price = 1_200_000, initialStock = 1)

        restTestClient.post()
            .uri("/api/orders")
            .body(CreateOrderRequest(productId = product.id, quantity = 2))
            .exchange()
            .expectStatus().isEqualTo(HttpStatus.CONFLICT)

        assertThat(getProduct(product.id).stock).isEqualTo(1)
        assertThat(sumConfirmedOrders(product.id)).isEqualTo(0)
    }

    private fun createProduct(name: String, price: Long, initialStock: Int): ProductResponse =
        restTestClient.post()
            .uri("/api/products")
            .body(CreateProductRequest(name = name, price = price, initialStock = initialStock))
            .exchange()
            .expectStatus().isCreated
            .expectBody<ProductResponse>()
            .returnResult()
            .responseBody!!

    private fun getProduct(productId: Long): ProductResponse =
        restTestClient.get()
            .uri("/api/products/{id}", productId)
            .exchange()
            .expectStatus().isOk
            .expectBody<ProductResponse>()
            .returnResult()
            .responseBody!!

    private fun sumConfirmedOrders(productId: Long): Int =
        jdbcClient.sql("SELECT COALESCE(SUM(quantity), 0) FROM orders WHERE product_id = :productId AND status = 'CONFIRMED'")
            .param("productId", productId)
            .query(Int::class.java)
            .single()
}
