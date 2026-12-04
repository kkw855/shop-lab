#!/usr/bin/env bash
set -euo pipefail

# Step 1 검증 실험 2: 알림 예외 발생 시 @Transactional 원자성(롤백) 검증
# 사용법:
#   BASE_URL=http://localhost:8080 ./harness/fault/step1-tx-rollback.sh

BASE_URL="${BASE_URL:-http://localhost:8080}"
INITIAL_STOCK=5

command -v curl >/dev/null || { echo "curl이 필요합니다."; exit 1; }
command -v jq >/dev/null || { echo "jq가 필요합니다 (brew install jq)."; exit 1; }

echo "==> [1/3] 상품 등록 (initialStock=${INITIAL_STOCK})"
PRODUCT_ID=$(curl -fsS -X POST "${BASE_URL}/api/products" \
  -H "Content-Type: application/json" \
  -d "{\"name\":\"tx-rollback-test\",\"price\":9900,\"initialStock\":${INITIAL_STOCK}}" | jq -r '.id')
echo "    created productId=${PRODUCT_ID}"

echo "==> [2/3] 알림 강제 실패(failNotification=true)로 주문 요청"
HTTP_STATUS=$(curl -sS -o /tmp/step1-tx-err.json -w "%{http_code}" -X POST "${BASE_URL}/api/orders" \
  -H "Content-Type: application/json" \
  -d "{\"productId\":${PRODUCT_ID},\"quantity\":1,\"failNotification\":true}")
echo "    response status=${HTTP_STATUS}, body=$(cat /tmp/step1-tx-err.json)"
rm -f /tmp/step1-tx-err.json

echo "==> [3/3] 실패 후 재고 잔량 확인 (불변식 검증: ${INITIAL_STOCK} == stock + 0)"
AFTER_STOCK=$(curl -fsS "${BASE_URL}/api/products/${PRODUCT_ID}" | jq -r '.stock')
echo "    stock after failure=${AFTER_STOCK} (expected ${INITIAL_STOCK})"

if [[ "${AFTER_STOCK}" -eq "${INITIAL_STOCK}" ]]; then
  echo "✅ PASS: 트랜잭션 롤백 성공 — 재고 증발 없이 불변식(${INITIAL_STOCK} = ${AFTER_STOCK} + 0) 유지!"
else
  echo "❌ FAIL: 원자성 위반(불변식 붕괴)! 주문은 실패했는데 재고가 ${INITIAL_STOCK} -> ${AFTER_STOCK}로 증발했습니다."
  echo "         OrderService.createOrder에 @Transactional이 적용되어 있는지 확인하세요."
  exit 1
fi
