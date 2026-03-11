package com.example.layeredcache

import com.fasterxml.jackson.databind.ObjectMapper
import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.LoadingCache
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.domain.PageRequest
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.Optional
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

@Component
class ProductFacade(
    @Value("\${cache.mode:db-only}") val cacheMode: String,
    private val productRepository: ProductRepository,
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    val dbQueryCount = AtomicLong(0)
    val redisHitCount = AtomicLong(0)
    val redisMissCount = AtomicLong(0)

    // TTL with Jitter to prevent Cache Stampede
    private fun detailTtl(): Duration = Duration.ofMinutes(5).plusSeconds(Random.nextLong(0, 31))
    private fun listTtl(): Duration = Duration.ofMinutes(3).plusSeconds(Random.nextLong(0, 31))

    private val detailCache: LoadingCache<Long, Optional<ProductDetailDto>> =
        Caffeine.newBuilder()
            .maximumSize(100_000)
            .refreshAfterWrite(Duration.ofSeconds(2))
            .expireAfterWrite(Duration.ofSeconds(10))
            .recordStats()
            .build { id -> loadProductDetail(id) }

    private val listCache: LoadingCache<String, Optional<ProductListPageDto>> =
        Caffeine.newBuilder()
            .maximumSize(10_000)
            .refreshAfterWrite(Duration.ofSeconds(2))
            .expireAfterWrite(Duration.ofSeconds(10))
            .recordStats()
            .build { key -> loadProductList(key) }

    // === Public API ===

    fun getProduct(id: Long): ProductDetailDto {
        return when (cacheMode) {
            "layered" -> detailCache.get(id)?.orElse(null)
                ?: throw NoSuchElementException("Product not found: $id")
            "redis-only" -> getProductFromRedis(id)
            else -> getProductFromDb(id)
        }
    }

    fun getProducts(brandId: Long, page: Int, size: Int): ProductListPageDto {
        return when (cacheMode) {
            "layered" -> {
                val key = "$brandId:$page:$size"
                listCache.get(key)?.orElse(null)
                    ?: throw NoSuchElementException("Products not found")
            }
            "redis-only" -> getProductListFromRedis(brandId, page, size)
            else -> getProductListFromDb(brandId, page, size)
        }
    }

    fun getStats(): Map<String, Any> {
        val stats = mutableMapOf<String, Any>(
            "mode" to cacheMode,
            "db" to mapOf("queryCount" to dbQueryCount.get()),
            "redis" to mapOf("hits" to redisHitCount.get(), "misses" to redisMissCount.get()),
        )
        if (cacheMode == "layered") {
            val caffeineDetail = detailCache.stats()
            val caffeineList = listCache.stats()
            stats["caffeine"] = mapOf(
                "detail" to mapOf(
                    "hitCount" to caffeineDetail.hitCount(),
                    "missCount" to caffeineDetail.missCount(),
                    "hitRate" to String.format("%.2f%%", caffeineDetail.hitRate() * 100),
                ),
                "list" to mapOf(
                    "hitCount" to caffeineList.hitCount(),
                    "missCount" to caffeineList.missCount(),
                    "hitRate" to String.format("%.2f%%", caffeineList.hitRate() * 100),
                ),
            )
        }
        return stats
    }

    fun resetStats() {
        dbQueryCount.set(0)
        redisHitCount.set(0)
        redisMissCount.set(0)
    }

    fun resetCaches() {
        detailCache.invalidateAll()
        listCache.invalidateAll()
        try {
            val keys = redisTemplate.keys("product:*")
            if (!keys.isNullOrEmpty()) {
                redisTemplate.delete(keys)
            }
        } catch (e: Exception) {
            log.warn("Redis cache reset failed", e)
        }
        resetStats()
    }

    // === DB Layer ===

    private fun getProductFromDb(id: Long): ProductDetailDto {
        dbQueryCount.incrementAndGet()
        return productRepository.findById(id)
            .orElseThrow { NoSuchElementException("Product not found: $id") }
            .toDto()
    }

    private fun getProductListFromDb(brandId: Long, page: Int, size: Int): ProductListPageDto {
        dbQueryCount.incrementAndGet()
        val pageable = PageRequest.of(page, size)
        val result = productRepository.findByBrandIdOrderByLikeCountDesc(brandId, pageable)
        return ProductListPageDto(
            products = result.content.map { it.toDto() },
            page = page,
            totalPages = result.totalPages,
            totalElements = result.totalElements,
        )
    }

    // === Redis Layer ===

    private fun getProductFromRedis(id: Long): ProductDetailDto {
        val key = "product:detail:$id"
        try {
            val json = redisTemplate.opsForValue().get(key)
            if (json != null) {
                redisHitCount.incrementAndGet()
                return objectMapper.readValue(json, ProductDetailDto::class.java)
            }
        } catch (e: Exception) {
            log.warn("Redis read failed: $key", e)
        }
        redisMissCount.incrementAndGet()
        val dto = getProductFromDb(id)
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(dto), detailTtl())
        } catch (e: Exception) {
            log.warn("Redis write failed: $key", e)
        }
        return dto
    }

    private fun getProductListFromRedis(brandId: Long, page: Int, size: Int): ProductListPageDto {
        val key = "product:list:$brandId:$page:$size"
        try {
            val json = redisTemplate.opsForValue().get(key)
            if (json != null) {
                redisHitCount.incrementAndGet()
                return objectMapper.readValue(json, ProductListPageDto::class.java)
            }
        } catch (e: Exception) {
            log.warn("Redis read failed: $key", e)
        }
        redisMissCount.incrementAndGet()
        val dto = getProductListFromDb(brandId, page, size)
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(dto), listTtl())
        } catch (e: Exception) {
            log.warn("Redis write failed: $key", e)
        }
        return dto
    }

    // === Caffeine Loaders (layered mode) ===

    private fun loadProductDetail(id: Long): Optional<ProductDetailDto> {
        try {
            val key = "product:detail:$id"
            val json = redisTemplate.opsForValue().get(key)
            if (json != null) {
                redisHitCount.incrementAndGet()
                return Optional.of(objectMapper.readValue(json, ProductDetailDto::class.java))
            }
        } catch (e: Exception) {
            log.warn("Redis read failed in Caffeine loader: product:detail:$id", e)
        }
        redisMissCount.incrementAndGet()
        return try {
            val dto = getProductFromDb(id)
            try {
                redisTemplate.opsForValue().set(
                    "product:detail:$id",
                    objectMapper.writeValueAsString(dto),
                    detailTtl(),
                )
            } catch (e: Exception) {
                log.warn("Redis write failed: product:detail:$id", e)
            }
            Optional.of(dto)
        } catch (e: Exception) {
            log.warn("DB lookup failed for product $id", e)
            Optional.empty()
        }
    }

    private fun loadProductList(key: String): Optional<ProductListPageDto> {
        val parts = key.split(":")
        val brandId = parts[0].toLong()
        val page = parts[1].toInt()
        val size = parts[2].toInt()

        try {
            val redisKey = "product:list:$key"
            val json = redisTemplate.opsForValue().get(redisKey)
            if (json != null) {
                redisHitCount.incrementAndGet()
                return Optional.of(objectMapper.readValue(json, ProductListPageDto::class.java))
            }
        } catch (e: Exception) {
            log.warn("Redis read failed in Caffeine loader: product:list:$key", e)
        }
        redisMissCount.incrementAndGet()
        return try {
            val dto = getProductListFromDb(brandId, page, size)
            try {
                redisTemplate.opsForValue().set(
                    "product:list:$key",
                    objectMapper.writeValueAsString(dto),
                    listTtl(),
                )
            } catch (e: Exception) {
                log.warn("Redis write failed: product:list:$key", e)
            }
            Optional.of(dto)
        } catch (e: Exception) {
            log.warn("DB lookup failed for product list $key", e)
            Optional.empty()
        }
    }
}
