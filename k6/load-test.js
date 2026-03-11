import http from 'k6/http';
import { check, sleep } from 'k6';
import { Trend, Counter } from 'k6/metrics';

// 커스텀 메트릭
const detailLatency = new Trend('detail_latency', true);
const listLatency = new Trend('list_latency', true);
const errorCount = new Counter('errors');

export const options = {
    scenarios: {
        // Phase 1: 워밍업 (캐시 채우기)
        warmup: {
            executor: 'constant-vus',
            vus: 10,
            duration: '10s',
            gracefulStop: '0s',
        },
        // Phase 2: 본 테스트
        load_test: {
            executor: 'constant-vus',
            vus: 100,
            duration: '30s',
            startTime: '10s',
        },
    },
    thresholds: {
        http_req_failed: ['rate<0.01'],
        http_req_duration: ['p(99)<5000'],
        detail_latency: ['p(99)<5000'],
        list_latency: ['p(99)<5000'],
    },
};

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

export function setup() {
    // 현재 캐시 모드 확인
    const modeRes = http.get(`${BASE_URL}/api/mode`);
    console.log(`Cache Mode: ${modeRes.body}`);

    // 통계 초기화
    http.post(`${BASE_URL}/api/stats/reset`);
}

export default function () {
    // 상품 상세 조회 (랜덤 상품 ID: 1~100000)
    const productId = Math.floor(Math.random() * 100000) + 1;
    const detailRes = http.get(`${BASE_URL}/api/products/${productId}`);
    if (!check(detailRes, { 'detail: 200': (r) => r.status === 200 })) {
        errorCount.add(1);
    }
    detailLatency.add(detailRes.timings.duration);

    // 상품 목록 조회 (랜덤 브랜드 1~20, 페이지 0~2)
    const brandId = Math.floor(Math.random() * 20) + 1;
    const page = Math.floor(Math.random() * 3);
    const listRes = http.get(
        `${BASE_URL}/api/products?brandId=${brandId}&page=${page}&size=20`
    );
    if (!check(listRes, { 'list: 200': (r) => r.status === 200 })) {
        errorCount.add(1);
    }
    listLatency.add(listRes.timings.duration);

    sleep(0.05);
}

export function teardown() {
    // 테스트 후 통계 조회
    const statsRes = http.get(`${BASE_URL}/api/stats`);
    console.log(`\n=== Cache Stats ===`);
    console.log(statsRes.body);
}
