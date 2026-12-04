# 04 — Contrato da Central de Convênios (e comportamento do mock)

Base URL: `http://localhost:8081`. JSON UTF-8. Este contrato é implementado pelo `central-mock` e consumido pelo
`backend/adapter/out/central`. Parte do contrato mínimo do desafio e acrescenta extensões marcadas com **[ext]**.

## Assinatura e integridade (RNF-01)

### Requisição (backend → Central)
Headers obrigatórios:

| Header | Valor |
|---|---|
| `X-Key-Id` | identificador da chave (`plataforma-portabilidade`) |
| `X-Timestamp` | epoch em segundos (UTC) |
| `X-Signature` | Base64(HMAC-SHA256(secret, stringToSign)) |
| `Idempotency-Key` | obrigatório no POST de operação; opcional nos demais |
| `X-Correlation-Id` | propagado do backend |

```
stringToSign =
  METHOD + "\n" +
  PATH_COM_QUERY + "\n" +           # ex.: /beneficiarios/123/agenda
  X-Timestamp + "\n" +
  (Idempotency-Key ou "") + "\n" +
  hex(SHA-256(corpo ou ""))
```

A Central rejeita com **401** `{ "codigo": "ASSINATURA_INVALIDA" }` se: o header estiver ausente, o key-id for
desconhecido, a assinatura não bater (comparação com `MessageDigest.isEqual`), ou o timestamp estiver fora de ±300 s.

### Resposta (Central → backend)
Toda resposta (inclusive erros) traz `X-Timestamp` e `X-Signature`:
```
responseStringToSign =
  HTTP_STATUS + "\n" +
  X-Timestamp + "\n" +
  X-Signature-da-requisição + "\n" +   # amarra a resposta à requisição (anti-replay/troca)
  hex(SHA-256(corpo ou ""))
```
O backend **verifica antes de desserializar**. Se falhar → `CentralRespostaInvalidaException`.

Se a requisição não trouxe `X-Signature` (ex.: o 401 por header ausente), a resposta é assinada com `""` (string vazia)
no lugar de `X-Signature-da-requisição`.

### Campo `assinatura` no corpo da operação
Exigido pelo contrato do desafio. É a assinatura dos campos de negócio, que representa o "de acordo" do cessionário:
```
assinatura = Base64(HMAC-SHA256(secret,
  beneficiarioId + "|" + sort(parcelas).join(",") + "|" + credorCessionario + "|" + banco + "|" + agencia + "|" + conta))
```
O `secret` é o **mesmo** do HMAC dos headers (o associado ao `X-Key-Id`).
Inválida → **422** `{ "codigo": "ASSINATURA_OPERACAO_INVALIDA" }`.

## Formato de erro
```json
{ "codigo": "STRING_MAIUSCULA", "mensagem": "texto legível" }
```
Códigos genéricos (D8), além dos específicos de cada endpoint:

| HTTP | codigo | Quando |
|---|---|---|
| 400 | `DADOS_INVALIDOS` | corpo malformado, campo obrigatório ausente, lista de parcelas vazia ou com repetição |
| 400 | `IDEMPOTENCY_KEY_OBRIGATORIA` | `POST /operacoes-portabilidade` sem `Idempotency-Key` |
| 401 | `ASSINATURA_INVALIDA` | ver §Assinatura |
| 404 | `RECURSO_NAO_ENCONTRADO` | rota inexistente |
| 500 | `ERRO_INTERNO` | erro inesperado do mock |
| 503 | `CENTRAL_INDISPONIVEL` | falha simulada |
| 504 | `CENTRAL_TIMEOUT` | falha simulada (ver `taxaTimeout`) |

Toda resposta de erro também é assinada (§Assinatura).

---

## Endpoints

### [ext] `GET /convenios`
→ 200 `[{ "convenioId": "CONV-001", "nome": "Governo do Estado — Servidores" }, ...]`

### 1. `POST /autorizacoes`
```json
{ "beneficiarioId": "12345678900", "convenioId": "CONV-001" }
```
- 201 `{ "autorizacaoId": "AUT-<uuid>", "beneficiarioId": "...", "convenioId": "...", "criadaEm": "..." }`
- Repetir o mesmo par → 201 com a **mesma** autorização (idempotente por chave natural).
- 400 dados inválidos · 404 `CONVENIO_NAO_ENCONTRADO`.

### 2. `GET /beneficiarios/{beneficiarioId}/agenda`
- 200 lista de parcelas **apenas dos convênios autorizados**:
```json
[{ "parcelaId": "PAR-...", "convenioId": "CONV-001", "valor": 350.25,
   "dataDesconto": "2027-01-05", "status": "ABERTA", "credorAtual": "BANCO-ALFA" }]
```
  `credorAtual` é **[ext]**. `status` ∈ `ABERTA | EM_PORTABILIDADE | PORTADA | LIQUIDADA`.
- 403 `AUTORIZACAO_NAO_ENCONTRADA` se não houver nenhuma autorização.

### 3. `POST /operacoes-portabilidade`
Header `Idempotency-Key` **obrigatório** (400 se ausente).
```json
{
  "beneficiarioId": "12345678900",
  "parcelas": ["PAR-1", "PAR-2"],
  "credorCessionario": "NOVA-CREDORA-SA",
  "contaRecebimento": { "banco": "341", "agencia": "1234", "conta": "56789-0" },
  "assinatura": "base64..."
}
```
- **202** `{ "protocolo": "PROT-<uuid>" }`
- Ordem das validações (D11): `Idempotency-Key` (400) → corpo (400 `DADOS_INVALIDOS`) → replay/reuso da chave →
  `assinatura` (422) → autorização (403) → parcelas (422). Só operações **aceitas** ficam registradas para idempotência.
- `requestHash` da idempotência = `hex(SHA-256(stringCanonica))`, em que `stringCanonica` é a mesma string assinada
  no campo `assinatura` (parcelas ordenadas). A ordem das parcelas no corpo não altera o hash.
- Mesma `Idempotency-Key` + mesmo corpo → **202 com o mesmo protocolo** + header `Idempotent-Replayed: true`.
- Mesma chave + corpo diferente → 422 `IDEMPOTENCY_KEY_REUTILIZADA`.
- 422 `PARCELA_INDISPONIVEL` (não ABERTA ou de outro beneficiário) · 403 `AUTORIZACAO_NAO_ENCONTRADA` · 422 `ASSINATURA_OPERACAO_INVALIDA`.
- Ao aceitar: parcelas passam a `EM_PORTABILIDADE`.

### 4. `GET /operacoes-portabilidade/{protocolo}`
- Enquanto pendente: **204** + `Retry-After: <segundos>` (1–5). Valor (D10): `ceil(segundos até confirmarEm)`,
  limitado a [1, 5].
- Final: **200** `{ "protocolo": "...", "status": "CONFIRMADA" | "REJEITADA", "motivoRejeicao": null | "..." }`
- 404 `PROTOCOLO_NAO_ENCONTRADO`.

### [ext] Admin da simulação (sem HMAC; só para demo/testes)
- `GET /admin/simulacao` → configuração atual.
- `PUT /admin/simulacao` → altera taxas em runtime (corpo = `SimulacaoProperties`).
- `POST /admin/simulacao/reset` → limpa estado em memória e restaura a configuração padrão.

---

## Comportamento do mock

### Geração da agenda (determinística)
Para cada convênio autorizado: `Random(seed = hash(beneficiarioId + convenioId))` gera de 6 a 12 parcelas mensais
a partir do próximo mês (dia 5; "hoje" em `America/Sao_Paulo`), com valor entre 120,00 e 900,00. Cerca de 15% das parcelas são geradas como `EM_PORTABILIDADE`
com outro credor (aparecem como inelegíveis). O credor atual vem de {`BANCO-ALFA`, `FINANCEIRA-BETA`}. A agenda é
gerada uma vez e mantida em memória, porque as mudanças de status precisam persistir até o reset.
`parcelaId = "PAR-" + UUID.nameUUIDFromBytes(beneficiarioId + "|" + convenioId + "|" + n)` (D13): determinístico e
único globalmente (o backend tem `uk_parcela_ativa` sobre `parcela_id`).

### Configuração do mock (D14)
```yaml
central:
  zone: America/Sao_Paulo
  hmac:
    key-id: ${CENTRAL_KEY_ID}            # mesmas variáveis do backend
    secret: ${CENTRAL_HMAC_SECRET}       # defaults só no perfil local (padrão)
    clock-skew-tolerance: 300s
simulacao:                               # SimulacaoProperties (padrões da tabela abaixo)
```

Convênios fixos: `CONV-001` Governo do Estado — Servidores · `CONV-002` Prefeitura Municipal — Servidores ·
`CONV-003` Aposentados e Pensionistas · `CONV-004` Forças Armadas — Militares.

### Processamento assíncrono
Ao aceitar (202), o mock grava a operação `PENDENTE` com:
- `confirmarEm = agora + random(latenciaMin, latenciaMax)` (padrão 3–10 s);
- `resultado` decidido já no aceite: `REJEITADA` com probabilidade `taxaRejeicao` (motivo sorteado), senão `CONFIRMADA`.

`FinalizadorOperacoesJob` (a cada 500 ms) finaliza operações vencidas: CONFIRMADA → parcelas `PORTADA`,
`credorAtual = credorCessionario`; REJEITADA → parcelas voltam a `ABERTA`.

Motivos de rejeição: `MARGEM_CONSIGNAVEL_INSUFICIENTE`, `PARCELA_LIQUIDADA_PELO_CEDENTE`,
`DIVERGENCIA_DADOS_BANCARIOS`, `CEDENTE_NAO_ANUIU`.

### Motivos de rejeição vistos pelo backend (D54)
Valores que podem chegar em `motivoRejeicao` da operação no backend: os da consulta de status (acima) e os códigos 422
do `POST /operacoes-portabilidade` que viram rejeição na fase ENVIO (D47). O backend publica esta lista no OpenAPI
(schema `MotivoRejeicao`) e o frontend tem uma mensagem para cada um; um teste confere esta lista contra o schema.
- `MARGEM_CONSIGNAVEL_INSUFICIENTE`
- `PARCELA_LIQUIDADA_PELO_CEDENTE`
- `DIVERGENCIA_DADOS_BANCARIOS`
- `CEDENTE_NAO_ANUIU`
- `PARCELA_INDISPONIVEL` (envio)
- `ASSINATURA_OPERACAO_INVALIDA` (envio)
- `IDEMPOTENCY_KEY_REUTILIZADA` (envio)

### Falhas aleatórias (`SimulacaoProperties`, padrão)

| Propriedade | Padrão | Efeito |
|---|---|---|
| `taxaIndisponibilidade` | 0.10 | responde 503 `CENTRAL_INDISPONIVEL` |
| `taxaTimeout` | 0.05 | **não processa**; dorme `duracaoTimeout` (maior que o read-timeout de 3 s do backend) e responde 504 `CENTRAL_TIMEOUT` (D9) |
| `taxaTimeoutAposProcessar` | 0.05 | **só no POST de operação:** processa e grava, depois dorme `duracaoTimeout` (resposta perdida) |
| `taxaRespostaInvalida` | 0.03 | O endpoint **processa normalmente** e só a resposta sai danificada, 50/50 entre: **assinatura errada** e **corpo JSON truncado** (status real do endpoint, assinatura válida sobre os bytes truncados). No POST de operação, a operação e o vínculo `Idempotency-Key → protocolo` são gravados, e o retry com a mesma chave recebe o protocolo verdadeiro com `Idempotent-Replayed: true` (D9, revisada pela I3 nos Checkpoints 1 e 2) |
| `duracaoTimeout` | 5s | duração do sono nas falhas de timeout (D13); executada por um `Pausador` injetável, para os testes não dormirem |
| `taxaRejeicao` | 0.20 | decisão assíncrona REJEITADA |
| `latenciaMinMs` / `latenciaMaxMs` | 3000 / 10000 | tempo até a confirmação |
| `habilitada` | true | se false, nenhuma falha aleatória (útil em testes) |

As falhas aleatórias se aplicam a agenda, POST de operação e GET de status. **Não** se aplicam a `/convenios`,
`/autorizacoes` nem a `/admin`. Há um sorteio por requisição (`RandomGenerator` injetável), com faixas cumulativas na ordem
indisponibilidade → timeout → timeout após processar (só no POST de operação) → resposta inválida.

### Cenários determinísticos (por prefixo do `beneficiarioId`, para demo e testes)

| Prefixo | Comportamento |
|---|---|
| `REJ` | operação sempre REJEITADA (`MARGEM_CONSIGNAVEL_INSUFICIENTE`) |
| `INDISP` | POST de operação sempre 503 (leva o backend a `FALHA_ENVIO`) |
| `TIMEOUT` | primeiro POST de operação faz timeout **após processar**; o retry recebe o mesmo protocolo |
| `LENTO` | confirmação em 60 s (permite ver o polling e o backoff) |
| `RECUSA` | POST de operação devolve 422 `PARCELA_INDISPONIVEL` (rejeição síncrona) |
| `INVALIDA` | GET de status devolve 2× assinatura inválida, depois a resposta correta |
| qualquer outro | segue as taxas aleatórias |

Os cenários determinísticos têm precedência e ignoram as taxas aleatórias (D12): um beneficiário com prefixo **nunca**
sofre falha aleatória, em nenhum endpoint, e os endpoints que o cenário não cita funcionam normalmente. `TIMEOUT` vale para
o primeiro aceite **por `Idempotency-Key`** (o replay responde normalmente). O contador do `INVALIDA` é por protocolo.
