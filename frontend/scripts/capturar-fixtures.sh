#!/usr/bin/env bash
# D56 — captura as fixtures do MSW a partir do backend real (com o central-mock), para os testes do frontend usarem
# respostas de verdade em vez de JSON inventado. Rode com a stack de pé:
#   POSTGRES_PORT=55432 docker compose up -d postgres  +  central-mock  +  backend   (perfil local)
#   frontend/scripts/capturar-fixtures.sh
# Requer bash, curl, jq, uuidgen. Grava em frontend/src/test/fixtures/ (versionado).
set -euo pipefail

API=${BACKEND_URL:-http://localhost:8080}/api/v1
DEST=$(cd "$(dirname "$0")/.." && pwd)/src/test/fixtures
JSON='Content-Type: application/json'
mkdir -p "$DEST"

grava() { jq --sort-keys . >"$DEST/$1"; echo "  $1"; }
ben_aleatorio() { printf '6%010d' $(( (RANDOM * 32768 + RANDOM) % 10000000000 )); }

# GET/POST que repete até o status esperado (a Central falha aleatoriamente). Imprime o corpo.
ate_status() {
  local esperado=$1; shift
  local i r
  for ((i = 1; i <= 30; i++)); do
    r=$(curl -s -w '\n%{http_code}' "$@")
    [[ $(tail -n1 <<<"$r") == "$esperado" ]] && { sed '$d' <<<"$r"; return 0; }
  done
  echo "não obtive HTTP $esperado em 30 tentativas: $*" >&2
  return 1
}

optin() {
  ate_status "$2" -X POST "$API/autorizacoes" -H "$JSON" \
    -d "{\"beneficiarioId\":\"$1\",\"convenioId\":\"CONV-001\",\"aceiteTermo\":true}"
}

echo "== fixtures em $DEST"
ate_status 200 "$API/convenios" | grava convenios.json

# Beneficiário com agenda que tenha parcela fora de ABERTA (STATUS_NAO_ABERTA) e ao menos 4 ABERTAS.
for ((t = 1; t <= 40; t++)); do
  BEN=$(ben_aleatorio)
  ate_status 200 "$API/autorizacoes?beneficiarioId=$BEN" >"$DEST/.vazia"
  optin "$BEN" 201 >"$DEST/.criada"
  AGENDA=$(ate_status 200 "$API/beneficiarios/$BEN/agenda")
  abertas=$(jq '[.parcelas[] | select(.status == "ABERTA")] | length' <<<"$AGENDA")
  outras=$(jq '[.parcelas[] | select(.status != "ABERTA")] | length' <<<"$AGENDA")
  (( abertas >= 4 && outras >= 1 )) && break
done
grava autorizacoes-vazia.json <"$DEST/.vazia"
grava autorizacao-criada.json <"$DEST/.criada"
optin "$BEN" 200 | grava autorizacao-existente.json
ate_status 200 "$API/autorizacoes?beneficiarioId=$BEN" | grava autorizacoes.json
rm -f "$DEST/.vazia" "$DEST/.criada"

# Uma operação ativa numa parcela elegível → EM_OPERACAO_LOCAL na agenda capturada logo em seguida.
PARCELA=$(jq -r '[.parcelas[] | select(.elegivel)][0].parcelaId' <<<"$AGENDA")
CHAVE=$(uuidgen | tr 'A-Z' 'a-z')
ate_status 202 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $CHAVE" \
  -d "{\"beneficiarioId\":\"$BEN\",\"parcelas\":[\"$PARCELA\"],\"contaRecebimento\":{\"banco\":\"341\",\"agencia\":\"1234\",\"conta\":\"56789-0\"}}" \
  >/dev/null
ate_status 200 "$API/beneficiarios/$BEN/agenda" | grava agenda.json

# ProblemDetails reais.
SEM_OPTIN=$(ben_aleatorio)
ate_status 403 "$API/beneficiarios/$SEM_OPTIN/agenda" | grava problem-403-autorizacao-ausente.json
ate_status 400 -X POST "$API/autorizacoes" -H "$JSON" \
  -d "{\"beneficiarioId\":\"$BEN\",\"convenioId\":\"CONV-001\",\"aceiteTermo\":false}" | grava problem-400-aceite-termo.json
ate_status 400 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $(uuidgen | tr 'A-Z' 'a-z')" \
  -d "{\"beneficiarioId\":\"$BEN\",\"parcelas\":[\"$PARCELA\"],\"contaRecebimento\":{\"banco\":\"34\",\"agencia\":\"1234\",\"conta\":\"x\"}}" \
  | grava problem-400-validacao.json
# 503 sai da taxa aleatória de indisponibilidade do mock (10%): repete a agenda até vir um.
for ((i = 1; i <= 200; i++)); do
  r=$(curl -s -w '\n%{http_code}' "$API/beneficiarios/$BEN/agenda")
  if [[ $(tail -n1 <<<"$r") == 503 ]]; then sed '$d' <<<"$r" | grava problem-503-central-indisponivel.json; break; fi
done
[[ -f "$DEST/problem-503-central-indisponivel.json" ]] || { echo "não obtive 503 da agenda" >&2; exit 1; }
echo "ok"
