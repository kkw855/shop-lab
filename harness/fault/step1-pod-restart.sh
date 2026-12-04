#!/usr/bin/env bash
set -euo pipefail

# Step 1 검증 실험 1: Stateless + Pod 강제 삭제 후 데이터·불변식 유지 확인
# 사용법:
#   BASE_URL=https://shop.end-soul.com ./harness/fault/step1-pod-restart.sh

BASE_URL="${BASE_URL:-https://shop.end-soul.com}"
NAMESPACE="${NAMESPACE:-shop-lab}"
POD_LABEL="${POD_LABEL:-app=shop-monolith}"
INITIAL_STOCK=5
ORDER_QTY=1

command -v curl >/dev/null || { echo "curl이 필요합니다."; exit 1; }
command -v jq >/dev/null || { echo "jq가 필요합니다 (brew install jq)."; exit 1; }
command -v kubectl >/dev/null || { echo "kubectl이 필요합니다."; exit 1; }

echo "==> [1/5] 상품 등록 (initialStock=${INITIAL_STOCK})"
PRODUCT_JSON=$(curl -fsS -X POST "${BASE_URL}/api/products" \
  -H "Content-Type: application/json" \
  -d "{\"name\":\"pod-restart-test\",\"price\":12000,\"initialStock\":${INITIAL_STOCK}}")
PRODUCT_ID=$(echo "${PRODUCT_JSON}" | jq -r '.id')
echo "    created productId=${PRODUCT_ID}"

echo "==> [2/5] 주문 1건 생성 (quantity=${ORDER_QTY}) 및 처리 Pod 확인"
HEADER_FILE=$(mktemp)
ORDER_JSON=$(curl -fsS -D "${HEADER_FILE}" -X POST "${BASE_URL}/api/orders" \
  -H "Content-Type: application/json" \
  -d "{\"productId\":${PRODUCT_ID},\"quantity\":${ORDER_QTY}}")
ORDER_ID=$(echo "${ORDER_JSON}" | jq -r '.id')
BEFORE_POD=$(awk -F': ' 'tolower($1)=="x-served-by"{gsub("\r","",$2); print $2}' "${HEADER_FILE}")
rm -f "${HEADER_FILE}"
echo "    created orderId=${ORDER_ID}, X-Served-By(before)=${BEFORE_POD}"

echo "==> [3/5] Pod 강제 삭제 (kubectl delete pod -n ${NAMESPACE} -l ${POD_LABEL})"
kubectl delete pod -n "${NAMESPACE}" -l "${POD_LABEL}"

echo "==> [4/5] 새 Pod Ready 대기 (최대 90초)"
kubectl wait --for=condition=Ready pod -n "${NAMESPACE}" -l "${POD_LABEL}" --timeout=90s
sleep 2

echo "==> [5/5] 재생성된 Pod에서 상품 재고 및 주문 영속성 검증"
HEADER_FILE=$(mktemp)
AFTER_PRODUCT=$(curl -fsS -D "${HEADER_FILE}" "${BASE_URL}/api/products/${PRODUCT_ID}")
AFTER_POD=$(awk -F': ' 'tolower($1)=="x-served-by"{gsub("\r","",$2); print $2}' "${HEADER_FILE}")
rm -f "${HEADER_FILE}"
AFTER_STOCK=$(echo "${AFTER_PRODUCT}" | jq -r '.stock')

AFTER_ORDER=$(curl -fsS "${BASE_URL}/api/orders/${ORDER_ID}")
AFTER_STATUS=$(echo "${AFTER_ORDER}" | jq -r '.status')

EXPECTED_STOCK=$((INITIAL_STOCK - ORDER_QTY))
echo "    X-Served-By(after)=${AFTER_POD}"
echo "    stock=${AFTER_STOCK} (expected ${EXPECTED_STOCK}), order.status=${AFTER_STATUS}"

if [[ "${AFTER_STOCK}" -ne "${EXPECTED_STOCK}" ]]; then
  echo "❌ FAIL: 재고 불일치! expected=${EXPECTED_STOCK}, actual=${AFTER_STOCK}"
  exit 1
fi

if [[ "${AFTER_STATUS}" != "CONFIRMED" ]]; then
  echo "❌ FAIL: 주문 상태 불일치! expected=CONFIRMED, actual=${AFTER_STATUS}"
  exit 1
fi

if [[ "${BEFORE_POD}" == "${AFTER_POD}" ]]; then
  echo "⚠️  WARN: X-Served-By가 동일합니다 (${AFTER_POD}). Pod가 실제로 교체됐는지 확인하세요."
fi

echo "✅ PASS: Pod 재생성 후에도 데이터와 불변식(${INITIAL_STOCK} = ${AFTER_STOCK} + ${ORDER_QTY})이 유지됩니다!"
