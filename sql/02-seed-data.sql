-- 10만건 상품 시드 데이터 (브랜드 20개, 균등 분배)
-- MySQL 8.0 recursive CTE 활용

SET @@cte_max_recursion_depth = 200000;

INSERT INTO product (name, price, brand_id, brand_name, like_count)
WITH RECURSIVE nums AS (
    SELECT 1 AS n
    UNION ALL
    SELECT n + 1 FROM nums WHERE n < 100000
)
SELECT
    CONCAT('Product-', n),
    FLOOR(10000 + RAND() * 490000),
    ((n - 1) % 20) + 1,
    ELT(
        ((n - 1) % 20) + 1,
        'Nike','Adidas','Puma','NewBalance','Converse',
        'Vans','Reebok','Fila','UnderArmour','Asics',
        'Skechers','Mizuno','Hoka','Brooks','Salomon',
        'OnRunning','Merrell','Columbia','TheNorthFace','Timberland'
    ),
    FLOOR(RAND() * 1000)
FROM nums;
