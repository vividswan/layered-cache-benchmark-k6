package com.example.layeredcache

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface ProductRepository : JpaRepository<Product, Long> {
    fun findByBrandIdOrderByLikeCountDesc(brandId: Long, pageable: Pageable): Page<Product>
}
