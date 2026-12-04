package com.shoplab.catalog.internal

import com.shoplab.catalog.CreateProductRequest
import com.shoplab.catalog.ProductResponse
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/products")
class CatalogController(
    private val catalogService: CatalogService
) {

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun createProduct(@Valid @RequestBody request: CreateProductRequest): ProductResponse =
        catalogService.createProduct(request)

    @GetMapping("/{id}")
    fun getProduct(@PathVariable id: Long): ProductResponse =
        catalogService.getProduct(id)
}
