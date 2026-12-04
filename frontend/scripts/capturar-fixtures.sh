#!/usr/bin/env bash
# D56 — captura as fixtures do MSW a partir do backend real (com o central-mock), para os testes do frontend usarem
# respostas de verdade em vez de JSON inventado. Rode com a stack de pé:
#   POSTGRES_PORT=55432 docker compose up -d postgres  +  central-mock  +  backend   (perfil local)
#   frontend/scripts/capturar-fixtures.sh
# Requer bash, curl, jq, uuidgen. Grava em frontend/src/test/fixtures/ (versionado).
#
# EXPIRADA (D64): só com CAPTURAR_EXPIRADA=1 e o backend subido com prazo curto de consulta, por exemplo
#   APP_CONSULTA_PRAZO_MAXIMO=15s SPRING_PROFILES_ACTIVE=local java -jar backend/target/backend-*.jar
# Nesse modo o script captura só operacao-expirada.json e operacao-reconsulta.json (prefixo LENTO confirma em ~60 s).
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

CONTA='{"banco":"341","agencia":"1234","conta":"56789-0"}'
chave() { uuidgen | tr 'A-Z' 'a-z'; }

# Opt-in + primeira parcela elegível. Imprime o parcelaId.
preparar() {
  optin "$1" 201 >/dev/null
  ate_status 200 "$API/beneficiarios/$1/agenda" | jq -r '[.parcelas[] | select(.elegivel)][0].parcelaId'
}

# POST /operacoes (202) com a chave dada. Imprime o corpo.
criar_op() { # ben parcela chave
  ate_status 202 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $3" \
    -d "{\"beneficiarioId\":\"$1\",\"parcelas\":[\"$2\"],\"contaRecebimento\":$CONTA}"
}

# Faz polling do detalhe até um status da lista (regex) ou timeout. Imprime o último corpo.
esperar() { # id regex timeout_s
  local fim=$(( $(date +%s) + $3 )) corpo
  while :; do
    corpo=$(curl -s "$API/operacoes/$1")
    [[ $(jq -r .status <<<"$corpo") =~ ^($2)$ ]] && { echo "$corpo"; return 0; }
    (( $(date +%s) > fim )) && { echo "$corpo"; return 1; }
    sleep 1
  done
}

# Cria uma operação com o prefixo e espera o status final desejado; repete com outro beneficiário se o sorteio do mock
# levar a outro final (ex.: rejeição aleatória num cenário que deveria confirmar). Imprime o corpo final.
cenario() { # prefixo regex_final timeout_s
  local t ben par op id final
  for ((t = 1; t <= 4; t++)); do
    ben="$1$(ben_aleatorio)"
    par=$(preparar "$ben")
    op=$(criar_op "$ben" "$par" "$(chave)")
    id=$(jq -r .id <<<"$op")
    final=$(esperar "$id" 'CONCLUIDA|REJEITADA|FALHA_ENVIO|EXPIRADA' "$3" || true)
    [[ $(jq -r .status <<<"$final") =~ ^($2)$ ]] && { echo "$final"; return 0; }
  done
  echo "cenário $1 não chegou a $2" >&2
  return 1
}

if [[ ${CAPTURAR_EXPIRADA:-0} == 1 ]]; then
  echo "== EXPIRADA em $DEST (backend com prazo curto)"
  cenario LENTO EXPIRADA 120 | grava operacao-expirada.json
  ID=$(jq -r .id "$DEST/operacao-expirada.json")
  ate_status 202 -X POST "$API/operacoes/$ID/reconsulta" | grava operacao-reconsulta.json
  echo "ok"
  exit 0
fi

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

# Configuração exibida pelo front (D68).
ate_status 200 "$API/configuracao" | grava configuracao.json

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

echo "== operações"
# Criação, replay (200 + Idempotent-Replayed), 409 de parcela e 422 de chave reutilizada.
BEN_OP=$(ben_aleatorio)
PAR_OP=$(preparar "$BEN_OP")
PAR_OP2=$(ate_status 200 "$API/beneficiarios/$BEN_OP/agenda" | jq -r '[.parcelas[] | select(.elegivel)][1].parcelaId')
CHAVE_OP=$(chave)
criar_op "$BEN_OP" "$PAR_OP" "$CHAVE_OP" | grava operacao-criada.json
ate_status 200 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $CHAVE_OP" \
  -d "{\"beneficiarioId\":\"$BEN_OP\",\"parcelas\":[\"$PAR_OP\"],\"contaRecebimento\":$CONTA}" | grava operacao-replay.json
ate_status 409 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $(chave)" \
  -d "{\"beneficiarioId\":\"$BEN_OP\",\"parcelas\":[\"$PAR_OP\"],\"contaRecebimento\":$CONTA}" \
  | grava problem-409-parcela-em-outra-operacao.json
ate_status 422 -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $CHAVE_OP" \
  -d "{\"beneficiarioId\":\"$BEN_OP\",\"parcelas\":[\"$PAR_OP2\"],\"contaRecebimento\":$CONTA}" \
  | grava problem-422-idempotency-key-reutilizada.json
ate_status 404 "$API/operacoes/$(chave)" | grava problem-404-operacao-nao-encontrada.json

# LENTO: captura no caminho (PENDENTE com proximaTentativaEm e consultas já feitas) e o final CONCLUIDA + carteira.
for ((t = 1; t <= 4; t++)); do
  BEN_L="LENTO$(ben_aleatorio)"
  ID_L=$(criar_op "$BEN_L" "$(preparar "$BEN_L")" "$(chave)" | jq -r .id)
  PEND=$(esperar "$ID_L" PENDENTE 30 || true)
  for ((i = 0; i < 30 && $(jq '.tentativasConsulta' <<<"$PEND") < 2; i++)); do
    sleep 1; PEND=$(curl -s "$API/operacoes/$ID_L")
  done
  FINAL=$(esperar "$ID_L" 'CONCLUIDA|REJEITADA|FALHA_ENVIO|EXPIRADA' 150 || true)
  [[ $(jq -r .status <<<"$FINAL") == CONCLUIDA && $(jq -r .status <<<"$PEND") == PENDENTE ]] && break
done
grava operacao-pendente.json <<<"$PEND"
grava operacao-concluida.json <<<"$FINAL"
ate_status 200 "$API/carteira?beneficiarioId=$BEN_L" | grava carteira.json

cenario REJ REJEITADA 60 | grava operacao-rejeitada-consulta.json
cenario RECUSA REJEITADA 60 | grava operacao-rejeitada-envio.json
cenario TIMEOUT CONCLUIDA 120 | grava operacao-timeout-concluida.json

# INDISP no caminho: ainda SOLICITADA, com o último evento sendo uma tentativa que falhou (aviso de instabilidade, D67).
capturar_instavel() {
  local ben id corpo
  ben="INDISP$(ben_aleatorio)"
  id=$(criar_op "$ben" "$(preparar "$ben")" "$(chave)" | jq -r .id)
  for ((i = 0; i < 30; i++)); do
    corpo=$(curl -s "$API/operacoes/$id")
    jq -e '.status == "SOLICITADA" and .tentativasEnvio >= 2 and .eventos[-1].tipo == "ENVIO_TENTATIVA_FALHOU"' \
      <<<"$corpo" >/dev/null && { echo "$corpo"; return 0; }
    sleep 1
  done
  echo "INDISP não ficou instável a tempo" >&2
  return 1
}
capturar_instavel | grava operacao-instavel.json

# INDISP: FALHA_ENVIO, a ação que não cabe (409) e o reenvio (202).
cenario INDISP FALHA_ENVIO 180 | grava operacao-falha-envio.json
ID_F=$(jq -r .id "$DEST/operacao-falha-envio.json")
ate_status 409 -X POST "$API/operacoes/$ID_F/reconsulta" | grava problem-409-acao-nao-permitida.json
ate_status 202 -X POST "$API/operacoes/$ID_F/reenvio" | grava operacao-reenvio.json

ate_status 200 "$API/operacoes?size=5" | grava operacoes-pagina.json
echo "ok"
