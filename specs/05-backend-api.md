# 05 — API REST do Backend

Base: `http://localhost:8080/api/v1`. JSON. Swagger UI em `/swagger-ui.html`.
Todas as respostas trazem `X-Correlation-Id` (gerado se o cliente não enviar).
CORS liberado para `http://localhost:5173` e `http://localhost:3000` (configurável em `app.cors.allowed-origins`). Headers
permitidos: `Content-Type`, `Idempotency-Key`, `X-Correlation-Id`; expostos: `X-Correlation-Id`, `Location`,
`Idempotent-Replayed` (D41).

## Convênios
### `GET /convenios`
Repassa `GET /convenios` da Central (com cache em memória de 10 min).
→ 200 `[{ "convenioId": "CONV-001", "nome": "..." }]`

## Autorizações (RF-01)
### `POST /autorizacoes`
```json
{ "beneficiarioId": "12345678900", "convenioId": "CONV-001", "aceiteTermo": true }
```
- 201 (nova) / 200 (já existia)
```json
{ "id": "uuid", "autorizacaoCentralId": "AUT-...", "beneficiarioId": "...", "convenioId": "...",
  "termoVersao": "v1", "aceitoEm": "2026-12-03T22:00:00Z", "canal": "WEB" }
```
- 400 `ACEITE_TERMO_OBRIGATORIO` | `VALIDACAO` · 503/504/502 erros da Central.

### `GET /autorizacoes?beneficiarioId={id}`
→ 200 lista (pode ser vazia).

## Agenda (RF-02)
### `GET /beneficiarios/{beneficiarioId}/agenda`
→ 200
```json
{
  "beneficiarioId": "12345678900",
  "consultadaEm": "2026-12-03T22:00:00Z",
  "parcelas": [{
    "parcelaId": "PAR-...", "convenioId": "CONV-001", "convenioNome": "Governo do Estado — Servidores",
    "valor": 350.25, "dataDesconto": "2027-01-05", "status": "ABERTA", "credorAtual": "BANCO-ALFA",
    "elegivel": true, "motivoInelegibilidade": null
  }]
}
```
- 403 `AUTORIZACAO_AUSENTE` · 503 `CENTRAL_INDISPONIVEL` · 504 `CENTRAL_TIMEOUT` · 502 `CENTRAL_RESPOSTA_INVALIDA`.

## Operações (RF-03, RF-04, RF-05, RF-08)
### `POST /operacoes`
Header **`Idempotency-Key: <uuid>`** obrigatório. Ausente, em branco ou fora do formato UUID canônico → 400
`IDEMPOTENCY_KEY_OBRIGATORIA` (D34); o header é conferido antes do corpo (D33).
```json
{
  "beneficiarioId": "12345678900",
  "parcelas": ["PAR-1", "PAR-2"],
  "contaRecebimento": { "banco": "341", "agencia": "1234", "conta": "56789-0" }
}
```
O backend reconsulta a agenda na Central para validar a elegibilidade e tirar o snapshot de valor e data. Se a Central
estiver fora do ar nesse momento, responde 503 e **não cria** a operação; o usuário pode tentar de novo com a mesma chave.

- **202** nova operação · **200** replay idempotente (header `Idempotent-Replayed: true`). Corpo = `OperacaoResponse`.
- Header `Location: /api/v1/operacoes/{id}`.
- 400 `IDEMPOTENCY_KEY_OBRIGATORIA` | `VALIDACAO` · 409 `PARCELA_EM_OUTRA_OPERACAO` ·
  422 `IDEMPOTENCY_KEY_REUTILIZADA` | `PARCELA_INELEGIVEL` | `PARCELAS_VAZIAS` | `PARCELA_DUPLICADA` ·
  403 `AUTORIZACAO_AUSENTE` · 503/504/502.

### `GET /operacoes?beneficiarioId=&status=&page=0&size=20`
→ 200 página de `OperacaoResumo`:
```json
{ "content": [{ "id": "uuid", "beneficiarioId": "...", "quantidadeParcelas": 2, "valorTotal": 700.50,
  "status": "PENDENTE", "statusExibicao": "PENDENTE", "protocolo": "PROT-...",
  "criadaEm": "...", "atualizadaEm": "..." }],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1 }
```
`status` aceita múltiplos valores (`status=PENDENTE&status=SOLICITADA`). Todos os filtros são opcionais.
Ordenação fixa por `criadaEm` desc (desempate por `id` desc). `size` padrão 20, máximo 100; `page >= 0`. Fora disso,
ou `status` desconhecido → 400 `VALIDACAO` com o parâmetro em `errors[].field` (D38).

### `GET /operacoes/{id}`
→ 200 `OperacaoResponse`:
```json
{
  "id": "uuid", "beneficiarioId": "...", "credorCessionario": "NOVA-CREDORA-SA",
  "status": "PENDENTE", "statusExibicao": "PENDENTE", "terminal": false,
  "protocolo": "PROT-...", "motivoRejeicao": null,
  "contaRecebimento": { "banco": "341", "agencia": "1234", "contaMascarada": "*****-0" },
  "parcelas": [{ "parcelaId": "...", "convenioId": "...", "valor": 350.25, "dataDesconto": "2027-01-05" }],
  "valorTotal": 700.50,
  "tentativasEnvio": 1, "tentativasConsulta": 3, "proximaTentativaEm": "...",
  "acoesDisponiveis": ["REENVIAR"],
  "criadaEm": "...", "atualizadaEm": "...",
  "eventos": [{ "id": 1, "tipo": "OPERACAO_SOLICITADA", "statusAnterior": null, "statusNovo": "SOLICITADA",
                "origem": "USUARIO", "detalhe": { }, "ocorridoEm": "..." }]
}
```
- `statusExibicao` ∈ `PENDENTE | CONFIRMADA | REJEITADA | FALHA` (agrupamento do CA-04.2).
- `terminal` = true quando o polling da UI deve parar (CONCLUIDA, REJEITADA, FALHA_ENVIO, EXPIRADA).
- `acoesDisponiveis` ⊆ {`REENVIAR`, `RECONSULTAR`}.
- 404 `OPERACAO_NAO_ENCONTRADA`.

### `GET /operacoes/{id}/eventos`
→ 200 lista de eventos (mesmo formato acima).

### `POST /operacoes/{id}/reenvio`
Só em `FALHA_ENVIO` → 202 `OperacaoResponse` (status `SOLICITADA`, tentativas zeradas; o envio imediato usa a mesma
`Idempotency-Key` na Central). Outro status → 409 `ACAO_NAO_PERMITIDA`. Id inexistente → 404
`OPERACAO_NAO_ENCONTRADA` (D50).

### `POST /operacoes/{id}/reconsulta`
Só em `EXPIRADA` → 202 `OperacaoResponse` (status `PENDENTE`, tentativas zeradas e prazo novo; consulta no próximo
ciclo do worker). Outro status → 409 `ACAO_NAO_PERMITIDA`. Id inexistente → 404 `OPERACAO_NAO_ENCONTRADA` (D50).

## Carteira (RF-07)
### `GET /carteira?beneficiarioId={id}`
→ 200 `[{ "parcelaId", "operacaoId", "convenioId", "valor", "dataDesconto", "contaRecebimento": { "banco", "agencia", "contaMascarada" }, "incluidaEm" }]`

## Configuração (D68)
### `GET /configuracao`
→ 200 `{ "credorCessionario": "NOVA-CREDORA-SA", "termoVersao": "v1" }`, lidos de `app.credor-cessionario` e
`app.termo-versao`. Única fonte desses valores para o frontend (tela 3 e opt-in).

---

## Erros — `ProblemDetail` (RFC 9457)
```json
{
  "type": "https://portabilidade.local/erros/central-indisponivel",
  "title": "Central de Convênios indisponível",
  "status": 503,
  "detail": "A Central não respondeu. Tente novamente em instantes.",
  "instance": "/api/v1/beneficiarios/123/agenda",
  "code": "CENTRAL_INDISPONIVEL",
  "correlationId": "c0ffee...",
  "errors": [ { "field": "contaRecebimento.agencia", "message": "deve ter 4 dígitos" } ]
}
```
`errors` só aparece em `VALIDACAO` e nunca traz o valor rejeitado (pode ser dado bancário).
O OpenAPI (`/v3/api-docs`) publica este formato como schema `ProblemDetail` (resposta `default` de toda operação), com
`code` restrito ao catálogo abaixo, e o schema `MotivoRejeicao` com os valores conhecidos de `motivoRejeicao` (D54).
Todos os campos das respostas são `required`; os que podem vir `null` são declarados com `null` no tipo (D53). O
frontend gera os tipos desse documento (D52).
Erros do próprio Spring MVC que não são da API (rota inexistente, método HTTP não suportado) mantêm o ProblemDetail
padrão do Spring, acrescido de `correlationId`, sem `code` (D40).

### Catálogo de códigos (enum `ErrorCode`)
| code | HTTP |
|---|---|
| VALIDACAO | 400 |
| ACEITE_TERMO_OBRIGATORIO | 400 |
| IDEMPOTENCY_KEY_OBRIGATORIA | 400 |
| AUTORIZACAO_AUSENTE | 403 |
| OPERACAO_NAO_ENCONTRADA | 404 |
| PARCELA_EM_OUTRA_OPERACAO | 409 |
| ACAO_NAO_PERMITIDA | 409 |
| IDEMPOTENCY_KEY_REUTILIZADA | 422 |
| PARCELA_INELEGIVEL / PARCELAS_VAZIAS / PARCELA_DUPLICADA | 422 |
| CENTRAL_RESPOSTA_INVALIDA | 502 |
| CENTRAL_INDISPONIVEL | 503 |
| CENTRAL_TIMEOUT | 504 |
| ERRO_INTERNO | 500 |
