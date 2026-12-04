#!/usr/bin/env bash
# Teste de caos (T5.5): cria N operações contra backend + central-mock reais, com as taxas de falha padrão do mock,
# espera todas chegarem a um estado em que o polling para (terminal=true) e confere:
#   (a) nenhuma ficou presa em SOLICITADA, PENDENTE ou CONFIRMADA;
#   (b) nº de protocolos distintos == nº de operações com protocolo (nenhum protocolo duplicado: a idempotência na
#       Central segurou os retries), e toda operação fora de FALHA_ENVIO tem protocolo;
#   (c) nenhuma parcela em duas operações ativas (status diferente de REJEITADA, CA-02.3). Para isso ser testado de
#       verdade, cada beneficiário recebe DOIS POSTs concorrentes, com chaves diferentes e a mesma parcela: um deve
#       criar a operação e o outro levar 409 PARCELA_EM_OUTRA_OPERACAO (uk_parcela_ativa).
# Beneficiários aleatórios só com dígitos: nunca casam um prefixo determinístico do mock (REJ, INDISP, ...).
#
# Uso: scripts/chaos.sh            (backend em http://localhost:8080)
#      N=50 TIMEOUT_S=1200 BACKEND_URL=http://host:8080 scripts/chaos.sh
# Requer: bash, curl, jq, uuidgen. Compatível com o bash 3.2 do macOS.
set -uo pipefail

BACKEND_URL=${BACKEND_URL:-http://localhost:8080}
N=${N:-20}
TIMEOUT_S=${TIMEOUT_S:-900}
API="$BACKEND_URL/api/v1"
JSON='Content-Type: application/json'
TENTATIVAS=10

command -v jq >/dev/null || { echo "jq não encontrado" >&2; exit 2; }
command -v uuidgen >/dev/null || { echo "uuidgen não encontrado" >&2; exit 2; }
curl -sf "$BACKEND_URL/actuator/health" >/dev/null || { echo "backend fora em $BACKEND_URL" >&2; exit 2; }

http() { curl -s --max-time 20 "$@"; }

# Repete $@ até HTTP 2xx (a Central falha também no opt-in e na agenda). Imprime o corpo.
com_retry() {
  local i r code
  for ((i = 1; i <= TENTATIVAS; i++)); do
    r=$(http -w '\n%{http_code}' "$@")
    code=$(tail -n1 <<<"$r")
    if [[ $code == 2* ]]; then sed '$d' <<<"$r"; return 0; fi
    sleep 1
  done
  echo "falhou após $TENTATIVAS tentativas (último HTTP $code): $*" >&2
  return 1
}

beneficiario_aleatorio() { printf '7%010d' $(( (RANDOM * 32768 + RANDOM) % 10000000000 )); }

# Dois POSTs concorrentes (chaves diferentes, mesma parcela) por beneficiário. Imprime os ids criados (0, 1 ou, se
# o backend falhar, 2) e acumula os 409 em $TMP/409. Repete a dupla com as MESMAS chaves enquanto nenhum dos dois
# criar (a Central também falha na agenda que o POST reconsulta).
criar_operacoes() {
  local ben=$1 parcela chave_a chave_b corpo i ca cb
  com_retry -X POST "$API/autorizacoes" -H "$JSON" \
    -d "{\"beneficiarioId\":\"$ben\",\"convenioId\":\"CONV-001\",\"aceiteTermo\":true}" >/dev/null || return 1
  parcela=$(com_retry "$API/beneficiarios/$ben/agenda" | jq -r '[.parcelas[] | select(.elegivel)][0].parcelaId // empty')
  [[ -n $parcela ]] || { echo "sem parcela elegível para $ben" >&2; return 1; }
  chave_a=$(uuidgen | tr 'A-Z' 'a-z')
  chave_b=$(uuidgen | tr 'A-Z' 'a-z')
  corpo="{\"beneficiarioId\":\"$ben\",\"parcelas\":[\"$parcela\"],\"contaRecebimento\":{\"banco\":\"341\",\"agencia\":\"1234\",\"conta\":\"56789-0\"}}"
  for ((i = 1; i <= TENTATIVAS; i++)); do
    http -o "$TMP/a" -w '%{http_code}' -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $chave_a" -d "$corpo" >"$TMP/ca" &
    http -o "$TMP/b" -w '%{http_code}' -X POST "$API/operacoes" -H "$JSON" -H "Idempotency-Key: $chave_b" -d "$corpo" >"$TMP/cb" &
    wait
    ca=$(cat "$TMP/ca"); cb=$(cat "$TMP/cb")
    [[ $ca == 409 ]] && echo x >>"$TMP/409"
    [[ $cb == 409 ]] && echo x >>"$TMP/409"
    [[ $ca == 20? ]] && jq -r .id "$TMP/a"
    [[ $cb == 20? ]] && jq -r .id "$TMP/b"
    if [[ $ca == 20? || $cb == 20? ]]; then return 0; fi
    sleep 1
  done
  echo "nenhum dos dois POSTs criou a operação para $ben (HTTP $ca / $cb)" >&2
  return 1
}

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
: >"$TMP/409"

echo "== criando $N operações em $BACKEND_URL (2 POSTs concorrentes por beneficiário)"
IDS=()
for ((k = 1; k <= N; k++)); do
  criadas=$(criar_operacoes "$(beneficiario_aleatorio)") || { echo "FALHA ao criar a operação $k" >&2; exit 1; }
  for id in $criadas; do IDS+=("$id"); done
  printf '.'
done
echo " ok: ${#IDS[@]} operação(ões) criada(s), $(wc -l <"$TMP/409" | tr -d ' ') POST(s) concorrente(s) recusado(s) com 409"

echo "== aguardando terminal=true (até ${TIMEOUT_S}s)"
inicio=$(date +%s)
while :; do
  abertas=0
  for id in "${IDS[@]}"; do
    [[ $(http "$API/operacoes/$id" | jq -r .terminal) == true ]] || abertas=$((abertas + 1))
  done
  [[ $abertas -eq 0 ]] && break
  if (( $(date +%s) - inicio > TIMEOUT_S )); then echo "TIMEOUT: $abertas operação(ões) sem terminal=true" >&2; break; fi
  printf '  %3ds: %d em andamento\n' $(( $(date +%s) - inicio )) "$abertas"
  sleep 5
done

RESUMO=$(for id in "${IDS[@]}"; do http "$API/operacoes/$id" | jq -c '{id, status, protocolo, parcelas: [.parcelas[].parcelaId]}'; done)

echo "== distribuição por status"
jq -rs 'group_by(.status) | map("  \(.[0].status): \(length)") | .[]' <<<"$RESUMO"

falhou=0
presas=$(jq -s '[.[] | select(.status == "SOLICITADA" or .status == "PENDENTE" or .status == "CONFIRMADA")] | length' <<<"$RESUMO")
if [[ $presas -eq 0 ]]; then echo "(a) OK: nenhuma presa em SOLICITADA/PENDENTE/CONFIRMADA"
else echo "(a) FALHOU: $presas presa(s)"; jq -c 'select(.status == "SOLICITADA" or .status == "PENDENTE" or .status == "CONFIRMADA")' <<<"$RESUMO"; falhou=1; fi

com_protocolo=$(jq -s '[.[] | select(.protocolo != null)] | length' <<<"$RESUMO")
distintos=$(jq -s '[.[] | select(.protocolo != null) | .protocolo] | unique | length' <<<"$RESUMO")
sem_protocolo_indevido=$(jq -s '[.[] | select(.protocolo == null and .status != "FALHA_ENVIO")] | length' <<<"$RESUMO")
if [[ $distintos -eq $com_protocolo && $sem_protocolo_indevido -eq 0 ]]; then
  echo "(b) OK: $distintos protocolos distintos para $com_protocolo operações com protocolo; toda operação fora de FALHA_ENVIO tem protocolo"
else
  echo "(b) FALHOU: $distintos distintos para $com_protocolo com protocolo; $sem_protocolo_indevido sem protocolo fora de FALHA_ENVIO"
  falhou=1
fi

parcelas_ativas=$(jq -s '[.[] | select(.status != "REJEITADA") | .parcelas[]] | length' <<<"$RESUMO")
parcelas_distintas=$(jq -s '[.[] | select(.status != "REJEITADA") | .parcelas[]] | unique | length' <<<"$RESUMO")
if [[ ${#IDS[@]} -eq $N && $parcelas_ativas -eq $parcelas_distintas ]]; then
  echo "(c) OK: $parcelas_distintas parcela(s) em operações ativas, nenhuma em duas; uma operação por beneficiário"
else
  echo "(c) FALHOU: ${#IDS[@]} operações para $N beneficiários; $parcelas_ativas parcelas ativas, $parcelas_distintas distintas"
  jq -s '[.[] | select(.status != "REJEITADA") | .parcelas[]] | group_by(.) | map(select(length > 1) | .[0])' <<<"$RESUMO"
  falhou=1
fi

exit $falhou
