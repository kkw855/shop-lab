import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

/**
 * Step 1 부하·지연 실험 하네스 (k6).
 *
 * 사용 예시:
 *   1) 기본 스모크 (로컬 또는 K3s):
 *      BASE_URL=http://localhost:8080 k6 run harness/k6/step1-smoke.js
 *
 *   2) 리틀의 법칙(Little's Law) 체감 실험 (알림 지연 0ms vs 500ms 비교):
 *      BASE_URL=http://localhost:8080 VUS=10 DURATION=20s DELAY_MS=0   k6 run harness/k6/step1-smoke.js
 *      BASE_URL=http://localhost:8080 VUS=10 DURATION=20s DELAY_MS=500 k6 run harness/k6/step1-smoke.js
 */
const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const DELAY_MS = Number(__ENV.DELAY_MS || '0');
const VUS = Number(__ENV.VUS || '10');
const DURATION = __ENV.DURATION || '20s';

const servedByPods = new Counter('served_by_responses');

export const options = {
  vus: VUS,
  duration: DURATION,
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/products`,
    JSON.stringify({
      name: `k6-smoke-product-${Date.now()}`,
      price: 10000,
      initialStock: 100000,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  );

  check(res, {
    'setup: product created (201)': (r) => r.status === 201,
  });

  if (res.status !== 201) {
    throw new Error(`setup failed: status=${res.status}, body=${res.body}`);
  }

  const product = res.json();
  console.log(`[setup] created productId=${product.id}, delayMs=${DELAY_MS}ms`);
  return { productId: product.id };
}

export default function (data) {
  const getRes = http.get(`${BASE_URL}/api/products/${data.productId}`);
  check(getRes, {
    'GET product is 200': (r) => r.status === 200,
    'GET has X-Served-By': (r) => Boolean(r.headers['X-Served-By']),
  });
  if (getRes.headers['X-Served-By']) {
    servedByPods.add(1, { pod: getRes.headers['X-Served-By'] });
  }

  const orderRes = http.post(
    `${BASE_URL}/api/orders`,
    JSON.stringify({
      productId: data.productId,
      quantity: 1,
      notificationDelayMs: DELAY_MS,
      failNotification: false,
    }),
    { headers: { 'Content-Type': 'application/json' } }
  );

  check(orderRes, {
    'POST order is 201': (r) => r.status === 201,
    'POST has X-Served-By': (r) => Boolean(r.headers['X-Served-By']),
  });

  sleep(0.05);
}
