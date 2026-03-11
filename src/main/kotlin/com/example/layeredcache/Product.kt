package com.example.layeredcache

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "product")
class Product(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,
    val name: String = "",
    val price: Long = 0,
    @Column(name = "brand_id")
    val brandId: Long = 0,
    @Column(name = "brand_name")
    val brandName: String = "",
    @Column(name = "like_count")
    val likeCount: Long = 0,
)

data class ProductDetailDto(
    val id: Long,
    val name: String,
    val price: Long,
    val brandId: Long,
    val brandName: String,
    val likeCount: Long,
)

data class ProductListPageDto(
    val products: List<ProductDetailDto>,
    val page: Int,
    val totalPages: Int,
    val totalElements: Long,
)

fun Product.toDto() = ProductDetailDto(
    id = id,
    name = name,
    price = price,
    brandId = brandId,
    brandName = brandName,
    likeCount = likeCount,
)
