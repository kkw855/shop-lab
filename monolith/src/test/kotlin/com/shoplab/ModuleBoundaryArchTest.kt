package com.shoplab

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

/**
 * Step 1 Modular Monolith 경계 검증 하네스 (ArchUnit).
 *
 * 규칙:
 * 1. 어떤 모듈도 다른 모듈의 `..internal..` 패키지(Repository, Service 구현체, Controller)를 직접 참조할 수 없다.
 * 2. 모듈 간 호출은 반드시 각 모듈의 최상위 Public Facade/DTO 패키지를 통해서만 이뤄진다.
 * 3. 의존 방향은 비순환(DAG)을 유지한다: order -> catalog/inventory/notification, catalog -> inventory.
 */
@AnalyzeClasses(
    packages = ["com.shoplab"],
    importOptions = [ImportOption.DoNotIncludeTests::class]
)
class ModuleBoundaryArchTest {

    @ArchTest
    fun `다른 모듈은 catalog 내부 구현에 직접 접근할 수 없다`(classes: JavaClasses) {
        noClasses()
            .that().resideOutsideOfPackage("com.shoplab.catalog..")
            .should().dependOnClassesThat().resideInAPackage("com.shoplab.catalog.internal..")
            .because("다른 모듈은 CatalogFacade/DTO만 참조해야 합니다 (Step 5~6 MSA 분리 대비).")
            .check(classes)
    }

    @ArchTest
    fun `다른 모듈은 inventory 내부 구현에 직접 접근할 수 없다`(classes: JavaClasses) {
        noClasses()
            .that().resideOutsideOfPackage("com.shoplab.inventory..")
            .should().dependOnClassesThat().resideInAPackage("com.shoplab.inventory.internal..")
            .because("다른 모듈은 InventoryFacade/DTO만 참조해야 합니다 (Step 6 Database per Service 대비).")
            .check(classes)
    }

    @ArchTest
    fun `다른 모듈은 order 내부 구현에 직접 접근할 수 없다`(classes: JavaClasses) {
        noClasses()
            .that().resideOutsideOfPackage("com.shoplab.order..")
            .should().dependOnClassesThat().resideInAPackage("com.shoplab.order.internal..")
            .because("order 모듈의 내부 구현은 외부 모듈에 노출하지 않습니다.")
            .check(classes)
    }

    @ArchTest
    fun `다른 모듈은 notification 내부 구현에 직접 접근할 수 없다`(classes: JavaClasses) {
        noClasses()
            .that().resideOutsideOfPackage("com.shoplab.notification..")
            .should().dependOnClassesThat().resideInAPackage("com.shoplab.notification.internal..")
            .because("다른 모듈은 NotificationFacade만 참조해야 합니다 (Step 8 Kafka 비동기 분리 대비).")
            .check(classes)
    }

    @ArchTest
    fun `catalog 모듈은 order나 notification 모듈에 의존하지 않는다`(classes: JavaClasses) {
        noClasses()
            .that().resideInAPackage("com.shoplab.catalog..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("com.shoplab.order..", "com.shoplab.notification..")
            .because("모듈 간 순환 의존을 방지하고 catalog-service 독립 분리를 보장합니다.")
            .check(classes)
    }

    @ArchTest
    fun `inventory와 notification은 다른 도메인 모듈에 의존하지 않는 말단 모듈이다`(classes: JavaClasses) {
        noClasses()
            .that().resideInAPackage("com.shoplab.inventory..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("com.shoplab.catalog..", "com.shoplab.order..", "com.shoplab.notification..")
            .check(classes)

        noClasses()
            .that().resideInAPackage("com.shoplab.notification..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("com.shoplab.catalog..", "com.shoplab.inventory..", "com.shoplab.order..")
            .check(classes)
    }
}
