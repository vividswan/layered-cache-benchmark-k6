package com.example.layeredcache

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class ProductController(
    private val productFacade: ProductFacade,
) {
    @GetMapping("/products/{id}")
    fun getProduct(@PathVariable id: Long): ProductDetailDto {
        return productFacade.getProduct(id)
    }

    @GetMapping("/products")
    fun getProducts(
        @RequestParam(defaultValue = "1") brandId: Long,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): ProductListPageDto {
        return productFacade.getProducts(brandId, page, size)
    }

    @GetMapping("/mode")
    fun getMode(): Map<String, String> {
        return mapOf("mode" to productFacade.cacheMode)
    }

    @GetMapping("/stats")
    fun getStats(): Map<String, Any> {
        return productFacade.getStats()
    }

    @PostMapping("/stats/reset")
    fun resetStats(): Map<String, String> {
        productFacade.resetStats()
        return mapOf("status" to "ok")
    }

    @PostMapping("/cache/reset")
    fun resetCaches(): Map<String, String> {
        productFacade.resetCaches()
        return mapOf("status" to "ok")
    }

    @ExceptionHandler(NoSuchElementException::class)
    fun handleNotFound(e: NoSuchElementException): ResponseEntity<Map<String, String?>> {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(mapOf("error" to e.message))
    }
}
