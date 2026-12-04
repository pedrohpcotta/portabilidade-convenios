#!/usr/bin/env bash
# Gera os golden vectors de HMAC (D22) com openssl, sem depender de código Java, e grava o MESMO arquivo nos
# recursos de teste do backend e do central-mock. Os dois HmacSigner (sem código compartilhado) precisam passar
# nesses vetores. Rodar só quando o contrato de assinatura (04 §Assinatura) mudar; nunca editar o JSON à mão.
set -euo pipefail
cd "$(dirname "$0")/.."

SECRET='golden-vectors-secret-nao-usar-em-producao'
TS='1798761600'   # 2027-01-01T00:00:00Z
NL=$'\n'

sha256hex() { printf '%s' "$1" | openssl dgst -sha256 | awk '{print $NF}'; }
hmac64() { printf '%s' "$1" | openssl dgst -sha256 -hmac "$SECRET" -binary | base64; }

requisicao() { # nome metodo pathComQuery idempotencyKey corpo
  local sha sts
  sha=$(sha256hex "$5")
  sts="$2${NL}$3${NL}${TS}${NL}$4${NL}${sha}"
  jq -n --arg nome "$1" --arg metodo "$2" --arg path "$3" --arg ts "$TS" --arg idem "$4" --arg corpo "$5" \
    --arg sha "$sha" --arg sts "$sts" --arg assinatura "$(hmac64 "$sts")" \
    '{nome:$nome, metodo:$metodo, pathComQuery:$path, timestamp:$ts, idempotencyKey:$idem, corpo:$corpo,
      sha256Corpo:$sha, stringToSign:$sts, assinatura:$assinatura}'
}

resposta() { # nome status assinaturaRequisicao corpo
  local sha sts
  sha=$(sha256hex "$4")
  sts="$2${NL}${TS}${NL}$3${NL}${sha}"
  jq -n --arg nome "$1" --argjson status "$2" --arg ts "$TS" --arg req "$3" --arg corpo "$4" \
    --arg sha "$sha" --arg sts "$sts" --arg assinatura "$(hmac64 "$sts")" \
    '{nome:$nome, status:$status, timestamp:$ts, assinaturaRequisicao:$req, corpo:$corpo,
      sha256Corpo:$sha, stringToSign:$sts, assinatura:$assinatura}'
}

operacao() { # nome beneficiario "parcelas,separadas" credor banco agencia conta
  local ordenadas canonica
  ordenadas=$(printf '%s\n' ${3//,/ } | LC_ALL=C sort | paste -sd, -)
  canonica="$2|${ordenadas}|$4|$5|$6|$7"
  jq -n --arg nome "$1" --arg b "$2" --arg p "$3" --arg c "$4" --arg banco "$5" --arg ag "$6" --arg conta "$7" \
    --arg canonica "$canonica" --arg assinatura "$(hmac64 "$canonica")" \
    '{nome:$nome, beneficiarioId:$b, parcelas:($p|split(",")), credorCessionario:$c, banco:$banco, agencia:$ag,
      conta:$conta, stringCanonica:$canonica, assinatura:$assinatura}'
}

CORPO_POST='{"beneficiarioId":"12345678900","parcelas":["PAR-2","PAR-1"],"credorCessionario":"NOVA-CREDORA-SA","contaRecebimento":{"banco":"341","agencia":"1234","conta":"56789-0"},"assinatura":"x"}'
REQ_GET=$(requisicao "GET sem corpo" GET /convenios "" "")
REQ_POST=$(requisicao "POST com corpo e Idempotency-Key" POST /operacoes-portabilidade \
  "7d1c2f0e-5b3a-4c8e-9f61-2a4b6c8d0e1f" "$CORPO_POST")
REQ_QUERY=$(requisicao "GET com query string" GET "/beneficiarios/12345678900/agenda?convenioId=CONV-001&pagina=2" "" "")
ASSINATURA_POST=$(jq -r .assinatura <<<"$REQ_POST")

RESP_401=$(resposta "401 sem assinatura na requisição (assinada com \"\")" 401 "" \
  '{"codigo":"ASSINATURA_INVALIDA","mensagem":"Assinatura inválida."}')
RESP_202=$(resposta "202 amarrada à assinatura do POST" 202 "$ASSINATURA_POST" '{"protocolo":"PROT-1b2c3d4e"}')
RESP_204=$(resposta "204 sem corpo" 204 "$ASSINATURA_POST" "")

OP=$(operacao "campo assinatura da operação (parcelas fora de ordem)" 12345678900 "PAR-2,PAR-10,PAR-1" \
  NOVA-CREDORA-SA 341 1234 56789-0)

DESTINO=backend/src/test/resources/hmac-test-vectors.json
jq -n --arg secret "$SECRET" \
  --argjson requisicoes "$(jq -s . <<<"$REQ_GET$REQ_POST$REQ_QUERY")" \
  --argjson respostas "$(jq -s . <<<"$RESP_401$RESP_202$RESP_204")" \
  --argjson operacoes "$(jq -s . <<<"$OP")" \
  '{descricao:"Golden vectors HMAC (D22). Gerado por scripts/gerar-hmac-vectors.sh com openssl. NÃO editar à mão.",
    secret:$secret, requisicoes:$requisicoes, respostas:$respostas, operacoes:$operacoes}' > "$DESTINO"
cp "$DESTINO" central-mock/src/test/resources/hmac-test-vectors.json
echo "gerado: $DESTINO e central-mock/src/test/resources/hmac-test-vectors.json"
