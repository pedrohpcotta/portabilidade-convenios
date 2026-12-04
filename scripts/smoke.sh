#!/usr/bin/env bash
# Smoke test ponta a ponta contra a stack no ar (docker compose ou local), só pela API pública do backend
# e pelo admin do mock. Requer bash, curl, jq e uuidgen.
#
#   scripts/smoke.sh                  # portas do .env (ou os padrões 8080/8081)
#   BACKEND_URL=... MOCK_URL=... scripts/smoke.sh
#
# Cenários: fluxo feliz até CONCLUIDA (com a parcela na carteira) e prefixo REJ até REJEITADA.
# D72: reset do mock no início, falhas aleatórias desligadas durante o teste (os prefixos continuam valendo) e
# reset de novo na saída. Exit code 0 só se todos os passos passarem.
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
if [[ -f "$RAIZ/.env" ]]; then
  BACKEND_PORT="${BACKEND_PORT:-$(sed -n 's/^BACKEND_PORT=//p' "$RAIZ/.env" | tail -n1)}"
  CENTRAL_MOCK_PORT="${CENTRAL_MOCK_PORT:-$(sed -n 's/^CENTRAL_MOCK_PORT=//p' "$RAIZ/.env" | tail -n1)}"
fi
BACKEND_URL="${BACKEND_URL:-http://localhost:${BACKEND_PORT:-8080}}"
MOCK_URL="${MOCK_URL:-http://localhost:${CENTRAL_MOCK_PORT:-8081}}"
API="$BACKEND_URL/api/v1"
TIMEOUT_SUBIDA="${SMOKE_TIMEOUT_SUBIDA:-120}"
TIMEOUT_OPERACAO="${SMOKE_TIMEOUT_OPERACAO:-60}"
JSON='Content-Type: application/json'

for cmd in curl jq uuidgen; do
  command -v "$cmd" >/dev/null || { echo "FAIL  pré-requisito ausente: $cmd"; exit 2; }
done

passou=0
falhou=0
pass() { echo "PASS  $*"; passou=$((passou + 1)); }
fail() { echo "FAIL  $*"; falhou=$((falhou + 1)); }

resumo() {
  echo
  if ((falhou == 0 && passou > 0)); then
    echo "SMOKE PASS ($passou passos)"
  else
    echo "SMOKE FAIL ($falhou de $((passou + falhou)) passos falharam)"
  fi
}
abortar() { fail "$*"; resumo; exit 1; }

restaurar_mock() { curl -s -o /dev/null -X POST "$MOCK_URL/admin/simulacao/reset" || true; }

# --- 1. Subida -----------------------------------------------------------------------------------------------------
esperar_saude() { # nome url
  local limite=$((SECONDS + TIMEOUT_SUBIDA))
  until [[ "$(curl -s --max-time 3 "$2/actuator/health" | jq -r '.status' 2>/dev/null)" == "UP" ]]; do
    ((SECONDS < limite)) || return 1
    sleep 2
  done
}

echo "Backend: $BACKEND_URL · Central mock: $MOCK_URL"
esperar_saude central-mock "$MOCK_URL" && pass "central-mock saudável" || abortar "central-mock não respondeu UP em ${TIMEOUT_SUBIDA}s ($MOCK_URL/actuator/health)"
esperar_saude backend "$BACKEND_URL" && pass "backend saudável" || abortar "backend não respondeu UP em ${TIMEOUT_SUBIDA}s ($BACKEND_URL/actuator/health)"

# --- 2. Mock determinístico (D72) ----------------------------------------------------------------------------------
trap restaurar_mock EXIT
[[ "$(curl -s -o /dev/null -w '%{http_code}' -X POST "$MOCK_URL/admin/simulacao/reset")" == 2* ]] \
  && pass "reset da simulação do mock" || abortar "POST /admin/simulacao/reset falhou"
SIMULACAO=$(curl -s "$MOCK_URL/admin/simulacao" | jq -c '.habilitada = false')
[[ "$(curl -s -o /dev/null -w '%{http_code}' -X PUT "$MOCK_URL/admin/simulacao" -H "$JSON" -d "$SIMULACAO")" == 2* ]] \
  && pass "falhas aleatórias do mock desligadas (prefixos seguem valendo)" || abortar "PUT /admin/simulacao falhou"

# --- 3. Cenários ---------------------------------------------------------------------------------------------------
# chamar MÉTODO caminho [corpo] [headers...] → imprime o corpo; status em $STATUS
chamar() {
  local metodo=$1 caminho=$2 corpo=${3:-}
  shift 3 || shift $#
  local args=(-s -w '\n%{http_code}' -X "$metodo" "$API$caminho" -H "$JSON")
  for h in "$@"; do args+=(-H "$h"); done
  [[ -n "$corpo" ]] && args+=(-d "$corpo")
  local r
  r=$(curl "${args[@]}")
  STATUS=$(tail -n1 <<<"$r")
  RESPOSTA=$(sed '$d' <<<"$r")
}

cenario() { # nome beneficiario status_esperado
  local nome=$1 ben=$2 esperado=$3
  echo
  echo "== $nome (beneficiário $ben, esperado $esperado)"

  chamar POST /autorizacoes "{\"beneficiarioId\":\"$ben\",\"convenioId\":\"CONV-001\",\"aceiteTermo\":true}"
  [[ "$STATUS" == 201 || "$STATUS" == 200 ]] && pass "$nome: opt-in registrado (HTTP $STATUS)" \
    || { fail "$nome: opt-in HTTP $STATUS: $RESPOSTA"; return; }

  chamar GET "/beneficiarios/$ben/agenda"
  local parcela
  parcela=$(jq -r '[.parcelas[]? | select(.elegivel)][0].parcelaId // empty' <<<"$RESPOSTA" 2>/dev/null || true)
  [[ "$STATUS" == 200 && -n "$parcela" ]] && pass "$nome: agenda com parcela elegível ($parcela)" \
    || { fail "$nome: agenda HTTP $STATUS sem parcela elegível: $RESPOSTA"; return; }

  local chave
  chave=$(uuidgen | tr 'A-Z' 'a-z')
  chamar POST /operacoes \
    "{\"beneficiarioId\":\"$ben\",\"parcelas\":[\"$parcela\"],\"contaRecebimento\":{\"banco\":\"341\",\"agencia\":\"1234\",\"conta\":\"56789-0\"}}" \
    "Idempotency-Key: $chave"
  local id
  id=$(jq -r '.id // empty' <<<"$RESPOSTA" 2>/dev/null || true)
  [[ "$STATUS" == 202 && -n "$id" ]] && pass "$nome: operação criada (202, id $id)" \
    || { fail "$nome: criação HTTP $STATUS: $RESPOSTA"; return; }

  local limite=$((SECONDS + TIMEOUT_OPERACAO)) status="" terminal=false
  while ((SECONDS < limite)); do
    chamar GET "/operacoes/$id"
    status=$(jq -r '.status' <<<"$RESPOSTA" 2>/dev/null || echo "?")
    terminal=$(jq -r '.terminal' <<<"$RESPOSTA" 2>/dev/null || echo false)
    [[ "$terminal" == true ]] && break
    sleep 2
  done
  if [[ "$terminal" == true && "$status" == "$esperado" ]]; then
    pass "$nome: operação terminou em $status"
  else
    fail "$nome: esperado $esperado, ficou em $status (terminal=$terminal) após ${TIMEOUT_OPERACAO}s"
    return
  fi

  if [[ "$esperado" == CONCLUIDA ]]; then
    chamar GET "/carteira?beneficiarioId=$ben"
    jq -e --arg p "$parcela" 'any(.[]; .parcelaId == $p)' <<<"$RESPOSTA" >/dev/null 2>&1 \
      && pass "$nome: parcela $parcela na carteira com a conta nova" \
      || fail "$nome: parcela $parcela ausente da carteira: $RESPOSTA"
  fi
}

SUFIXO=$(date +%s)
cenario "Fluxo feliz" "SMK$SUFIXO" CONCLUIDA
cenario "Rejeição (REJ)" "REJSMK$SUFIXO" REJEITADA

resumo
((falhou == 0))
