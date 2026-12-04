#!/usr/bin/env bash
# Demonstração do contrato da Central mock (specs/04-central-contract.md) — Checkpoint 1.
# Assina cada requisição com HMAC-SHA256 via openssl e VERIFICA a assinatura de toda resposta (aborta se falhar).
#
# Pré-requisitos: bash, curl, openssl, jq. Mock no ar: ./mvnw -pl central-mock spring-boot:run
# Variáveis: CENTRAL_URL (padrão http://localhost:8081), CENTRAL_KEY_ID, CENTRAL_HMAC_SECRET (padrões do perfil local).
set -euo pipefail

BASE=${CENTRAL_URL:-http://localhost:8081}
KEY_ID=${CENTRAL_KEY_ID:-plataforma-portabilidade}
SECRET=${CENTRAL_HMAC_SECRET:-local-dev-secret-change-me}
CREDOR=NOVA-CREDORA-SA BANCO=341 AGENCIA=1234 CONTA=56789-0

for cmd in curl openssl jq; do
  command -v "$cmd" > /dev/null || { echo "Falta o comando: $cmd" >&2; exit 1; }
done
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

verde() { printf '\033[32m%s\033[0m\n' "$*"; }
passo() { printf '\n\033[1m▶ %s\033[0m\n' "$*"; }
falhar() { printf '\033[31m✗ %s\033[0m\n' "$*" >&2; exit 1; }

hmac() { printf '%s' "$1" | openssl dgst -sha256 -hmac "$SECRET" -binary | base64; }
sha256_hex() { openssl dgst -sha256 -r "$1" | cut -d' ' -f1; }
header() { grep -i "^$1:" "$TMP/headers" | tail -1 | cut -d' ' -f2- | tr -d '\r'; }

# chamar MÉTODO PATH [IDEMPOTENCY_KEY] [CORPO]
#   ASSINAR=nao      → sem headers HMAC (admin/actuator)
#   CORPO_ENVIADO=…  → assina CORPO mas envia outro (adulteração)
# Saída: STATUS, $TMP/body, $TMP/headers. Verifica a assinatura da resposta.
chamar() {
  local metodo=$1 path=$2 chave=${3:-} corpo=${4:-}
  local args=(-s -X "$metodo" -D "$TMP/headers" -o "$TMP/body" -w '%{http_code}')
  local assinatura_req=""
  printf '%s' "$corpo" > "$TMP/req"
  if [[ ${ASSINAR:-sim} == sim ]]; then
    local ts; ts=$(date +%s)
    assinatura_req=$(hmac "$(printf '%s\n%s\n%s\n%s\n%s' "$metodo" "$path" "$ts" "$chave" "$(sha256_hex "$TMP/req")")")
    args+=(-H "X-Key-Id: $KEY_ID" -H "X-Timestamp: $ts" -H "X-Signature: $assinatura_req")
  fi
  [[ -n $chave ]] && args+=(-H "Idempotency-Key: $chave")
  if [[ -n $corpo ]]; then
    [[ -n ${CORPO_ENVIADO:-} ]] && printf '%s' "$CORPO_ENVIADO" > "$TMP/req"
    args+=(-H 'Content-Type: application/json' --data-binary "@$TMP/req")
  fi
  STATUS=$(curl "${args[@]}" "$BASE$path")

  local ts_resp sig_resp esperada
  ts_resp=$(header X-Timestamp); sig_resp=$(header X-Signature)
  esperada=$(hmac "$(printf '%s\n%s\n%s\n%s' "$STATUS" "$ts_resp" "$assinatura_req" "$(sha256_hex "$TMP/body")")")
  [[ -n $sig_resp && $sig_resp == "$esperada" ]] \
    || falhar "assinatura da resposta NÃO confere em $metodo $path (HTTP $STATUS)"
  printf '  %-6s %-48s → %s  (assinatura da resposta ✓)\n' "$metodo" "$path" "$STATUS"
}

esperar_status() { [[ $STATUS == "$1" ]] || { cat "$TMP/body" >&2; echo >&2; falhar "esperado HTTP $1, veio $STATUS"; }; }
uuid() { uuidgen 2> /dev/null | tr '[:upper:]' '[:lower:]' || cat /proc/sys/kernel/random/uuid; }

# Autoriza CONV-001 e CONV-002 e devolve (em PARCELAS) 2 parcelas ABERTA do beneficiário.
preparar_beneficiario() {
  local benef=$1
  for conv in CONV-001 CONV-002; do
    chamar POST /autorizacoes "" "{\"beneficiarioId\":\"$benef\",\"convenioId\":\"$conv\"}"
    esperar_status 201
  done
  chamar GET "/beneficiarios/$benef/agenda"; esperar_status 200
  PARCELAS=$(jq -c '[.[] | select(.status == "ABERTA") | .parcelaId][0:2]' "$TMP/body")
  [[ $(jq length <<< "$PARCELAS") == 2 ]] || falhar "agenda sem 2 parcelas ABERTA"
}

corpo_operacao() {
  local benef=$1 parcelas=$2 ordenadas assinatura
  ordenadas=$(jq -r 'sort | join(",")' <<< "$parcelas")
  assinatura=$(hmac "$benef|$ordenadas|$CREDOR|$BANCO|$AGENCIA|$CONTA")
  jq -cn --arg b "$benef" --argjson p "$parcelas" --arg c "$CREDOR" --arg bc "$BANCO" --arg ag "$AGENCIA" \
    --arg ct "$CONTA" --arg s "$assinatura" \
    '{beneficiarioId:$b, parcelas:$p, credorCessionario:$c,
      contaRecebimento:{banco:$bc, agencia:$ag, conta:$ct}, assinatura:$s}'
}

# Faz polling do status respeitando o Retry-After até 200; devolve o corpo final em $TMP/body.
aguardar_resultado() {
  local protocolo=$1
  for _ in $(seq 1 30); do
    chamar GET "/operacoes-portabilidade/$protocolo"
    [[ $STATUS == 200 ]] && return 0
    esperar_status 204
    local espera; espera=$(header Retry-After)
    echo "    pendente, Retry-After: ${espera}s"
    sleep "$espera"
  done
  falhar "operação $protocolo não finalizou"
}

passo "0. Central no ar em $BASE?"
curl -sf "$BASE/actuator/health" > /dev/null || falhar "suba o mock: ./mvnw -pl central-mock spring-boot:run"
verde "  ok"

passo "1. Admin: reset e simulação sem falhas aleatórias, latência de 1–2 s, sem rejeição aleatória"
ASSINAR=nao chamar POST /admin/simulacao/reset; esperar_status 200
ASSINAR=nao chamar PUT /admin/simulacao "" '{"habilitada":false,"taxaIndisponibilidade":0.10,"taxaTimeout":0.05,
  "taxaTimeoutAposProcessar":0.05,"taxaRespostaInvalida":0.03,"taxaRejeicao":0.0,"latenciaMinMs":1000,
  "latenciaMaxMs":2000,"duracaoTimeout":"PT5S"}'
esperar_status 200
jq -c . "$TMP/body"

passo "2. Convênios, autorização e agenda"
chamar GET /convenios; esperar_status 200
jq -r '.[] | "    \(.convenioId)  \(.nome)"' "$TMP/body"
BENEF="1$(date +%s)"
preparar_beneficiario "$BENEF"
echo "    beneficiário $BENEF — parcelas escolhidas: $PARCELAS"

passo "3. Operação de portabilidade + replay idempotente"
CHAVE=$(uuid)
CORPO=$(corpo_operacao "$BENEF" "$PARCELAS")
chamar POST /operacoes-portabilidade "$CHAVE" "$CORPO"; esperar_status 202
PROTOCOLO=$(jq -r .protocolo "$TMP/body")
echo "    protocolo: $PROTOCOLO"
chamar POST /operacoes-portabilidade "$CHAVE" "$CORPO"; esperar_status 202
[[ $(jq -r .protocolo "$TMP/body") == "$PROTOCOLO" ]] || falhar "replay devolveu outro protocolo"
[[ $(header Idempotent-Replayed) == true ]] || falhar "replay sem Idempotent-Replayed: true"
verde "    replay: mesmo protocolo + Idempotent-Replayed: true"

passo "4. Polling até a confirmação e agenda com as parcelas PORTADA"
aguardar_resultado "$PROTOCOLO"
jq -c . "$TMP/body"
[[ $(jq -r .status "$TMP/body") == CONFIRMADA ]] || falhar "esperado CONFIRMADA"
chamar GET "/beneficiarios/$BENEF/agenda"; esperar_status 200
jq -r --argjson p "$PARCELAS" '.[] | select(.parcelaId as $id | $p | index($id)) | "    \(.parcelaId)  \(.status)  \(.credorAtual)"' "$TMP/body"
[[ $(jq --argjson p "$PARCELAS" '[.[] | select((.parcelaId as $id | $p | index($id)) and .status == "PORTADA" and .credorAtual == "'"$CREDOR"'")] | length' "$TMP/body") == 2 ]] \
  || falhar "parcelas não estão PORTADA com o cessionário"
verde "    confirmada: parcelas PORTADA com credor $CREDOR"

passo "5. Cenário determinístico REJ → REJEITADA e parcelas de volta a ABERTA"
BENEF_REJ="REJ$(date +%s)"
preparar_beneficiario "$BENEF_REJ"
chamar POST /operacoes-portabilidade "$(uuid)" "$(corpo_operacao "$BENEF_REJ" "$PARCELAS")"; esperar_status 202
aguardar_resultado "$(jq -r .protocolo "$TMP/body")"
jq -c . "$TMP/body"
[[ $(jq -r .status "$TMP/body") == REJEITADA ]] || falhar "esperado REJEITADA"
MOTIVO=$(jq -r .motivoRejeicao "$TMP/body")
chamar GET "/beneficiarios/$BENEF_REJ/agenda"; esperar_status 200
[[ $(jq --argjson p "$PARCELAS" '[.[] | select((.parcelaId as $id | $p | index($id)) and .status == "ABERTA")] | length' "$TMP/body") == 2 ]] \
  || falhar "parcelas não voltaram a ABERTA"
verde "    rejeitada ($MOTIVO): parcelas ABERTA de novo"

passo "6. Requisição adulterada (assinada para um corpo, enviada com outro) → 401 assinado"
CORPO_ENVIADO='{"beneficiarioId":"99999999999","convenioId":"CONV-001"}' \
  chamar POST /autorizacoes "" "{\"beneficiarioId\":\"$BENEF\",\"convenioId\":\"CONV-001\"}"
esperar_status 401
jq -c . "$TMP/body"

passo "7. Restaurando a simulação padrão"
ASSINAR=nao chamar POST /admin/simulacao/reset; esperar_status 200

printf '\n'; verde "✔ Demo concluída: todas as respostas tiveram a assinatura HMAC verificada."
