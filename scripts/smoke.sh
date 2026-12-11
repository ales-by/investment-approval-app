#!/usr/bin/env bash
# End-to-end check against a running stack (make up): logs in, creates an application,
# approves it to the required count, and reads the event from Kafka.
# Usage: scripts/smoke.sh [base-url]   (default http://localhost:3000, through the frontend's nginx)
set -euo pipefail

BASE="${1:-http://localhost:3000}/api/v1"

fail() { echo "FAIL: $*" >&2; exit 1; }

token() {
  curl -sf -X POST "$BASE/auth/token" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"password\"}" | jq -r .accessToken
}

call() { # call <user> <method> <path> [json] -> prints "<status> <body>"
  local user=$1 method=$2 path=$3 data=${4:-}
  local args=(-s -o /tmp/smoke.body -w '%{http_code}' -X "$method" "$BASE$path" -H "Authorization: Bearer ${TOKENS[$user]}")
  [[ -n "$data" ]] && args+=(-H 'Content-Type: application/json' -d "$data")
  local status; status=$(curl "${args[@]}")
  echo "$status $(cat /tmp/smoke.body)"
}

expect() { # expect <expected-status> <actual "status body">
  [[ "${2%% *}" == "$1" ]] || fail "expected HTTP $1, got: $2"
}

declare -A TOKENS
for user in alice bob carol dave; do TOKENS[$user]=$(token "$user"); done
echo "ok   tokens issued"

expect 401 "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/applications") -"
echo "ok   no token -> 401"

res=$(call alice POST /applications '{"title":"Smoke test","description":"End-to-end check","amount":2000.00,"currency":"EUR","categoryId":1,"costCenterId":11}')
expect 201 "$res"
id=$(jq -r .id <<<"${res#* }")
required=$(jq -r .requiredApprovals <<<"${res#* }")
[[ "$required" == 3 ]] || fail "2000 EUR should need 3 approvals, got $required"
echo "ok   created $id (2000 EUR = $(jq -r .amountUsd <<<"${res#* }") USD, $required approvals)"

expect 403 "$(call bob POST /applications '{}')"
echo "ok   approver cannot create -> 403"

for approver in bob carol; do
  res=$(call "$approver" POST "/applications/$id/decisions" '{"type":"APPROVE"}')
  expect 201 "$res"
  [[ $(jq -r .status <<<"${res#* }") == PENDING ]] || fail "should still be pending after $approver"
done
res=$(call dave POST "/applications/$id/decisions" '{"type":"APPROVE","comment":"Go ahead"}')
expect 201 "$res"
[[ $(jq -r .status <<<"${res#* }") == APPROVED ]] || fail "should be approved after the third approval"
echo "ok   approved after 3 approvals"

expect 409 "$(call bob POST "/applications/$id/decisions" '{"type":"REJECT"}')"
echo "ok   decision on a final application -> 409"

for _ in $(seq 1 20); do
  if docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 \
      --topic ia.finalized --from-beginning --property print.key=true --timeout-ms 3000 2>/dev/null | grep -q "^$id"; then
    echo "ok   ApplicationFinalized event for $id is on Kafka topic ia.finalized"
    echo "PASS"
    exit 0
  fi
  sleep 1
done
fail "no Kafka event for $id"
