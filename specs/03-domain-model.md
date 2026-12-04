# 03 — Modelo de Domínio

## Agregado `Operacao`

| Campo | Tipo | Regra |
|---|---|---|
| id | UUID | gerado no backend; **também é a Idempotency-Key enviada à Central** |
| idempotencyKey | String (UUID) | chave do cliente; única |
| requestHash | String (hex SHA-256) | hash canônico do payload (ver §Hash canônico) |
| beneficiarioId | String | |
| parcelas | List<ParcelaOperacao> | ≥ 1; sem repetição |
| credorCessionario | String | de configuração |
| contaRecebimento | ContaRecebimento | record validado |
| protocolo | String? | preenchido no 202 da Central; único |
| status | StatusOperacao | ver máquina de estados |
| motivoRejeicao | String? | |
| tentativasEnvio | int | |
| tentativasConsulta | int | |
| proximaTentativaEm | Instant? | usado pelos workers |
| prazoConsultaAte | Instant? | definido ao entrar em PENDENTE |
| criadaEm / atualizadaEm | Instant | via Clock |
| version | long | lock otimista |

`ParcelaOperacao`: `parcelaId`, `convenioId`, `valor`, `dataDesconto` (snapshot da agenda no momento da solicitação).

### Comportamento (métodos do agregado — retornam `List<EventoOperacao>`) (D15–D19)
Todo método de comportamento retorna a lista **imutável** dos eventos gerados (possivelmente vazia) e recebe `Instant agora`
(do `Clock` da `application`), usado em `ocorridoEm` e `atualizadaEm`. O domínio não lê configuração nem relógio.

```java
static OperacaoCriada solicitar(UUID id, String idempotencyKey, String requestHash, String beneficiarioId,
        List<ParcelaOperacao> parcelas, String credorCessionario, ContaRecebimento conta, Instant agora)
List<EventoOperacao> registrarRequisicaoDuplicada(String idempotencyKey, Instant agora)
List<EventoOperacao> registrarFalhaEnvio(ErroIntegracao erro, boolean retentavel, Instant proximaTentativa,
        Instant agora, LimitesEnvio limites)
List<EventoOperacao> aceitarProtocolo(String protocolo, boolean replay, Instant proximaConsulta,
        Instant agora, LimitesConsulta limites)
List<EventoOperacao> rejeitar(String motivo, FaseRejeicao fase, int httpStatus, Instant agora)
List<EventoOperacao> registrarConsultaPendente(Instant proxima, Instant agora, LimitesConsulta limites)
List<EventoOperacao> registrarFalhaConsulta(ErroIntegracao erro, Instant proxima, Instant agora, LimitesConsulta limites)
List<EventoOperacao> confirmar(Instant agora)
List<EventoOperacao> concluir(Instant agora)
List<EventoOperacao> reenviar(Instant agora)
List<EventoOperacao> reconsultar(Instant agora, LimitesConsulta limites)
static Operacao reconstituir(...)   // só para a persistência; não gera evento
```

- `solicitar` → status `SOLICITADA`, `proximaTentativaEm = agora`; devolve `record OperacaoCriada(Operacao operacao,
  List<EventoOperacao> eventos)` com `[OPERACAO_SOLICITADA]`.
- `registrarRequisicaoDuplicada` → qualquer status, sem transição, `[REQUISICAO_DUPLICADA_IGNORADA]` (D18).
- `registrarFalhaEnvio` → só em `SOLICITADA`; incrementa `tentativasEnvio`. Se retentável **e**
  `tentativasEnvio < limites.maxTentativas()` → mantém `SOLICITADA`, `proximaTentativaEm = proximaTentativa`,
  `[ENVIO_TENTATIVA_FALHOU]`; senão → `FALHA_ENVIO`, `[ENVIO_FALHOU_DEFINITIVO]` (com max 6, a 6ª falha é definitiva).
- `aceitarProtocolo` → `PENDENTE`, `prazoConsultaAte = agora + limites.prazoMaximo()`, `proximaTentativaEm = proximaConsulta`,
  `[ENVIO_ACEITO]` (detalhe com `protocolo` e `replay`).
- `rejeitar` → de `SOLICITADA` ou `PENDENTE` para `REJEITADA`, `[OPERACAO_REJEITADA]` com origem `CENTRAL` e detalhe
  `httpStatus`, `motivoRejeicao`, `fase` (`FaseRejeicao`: `ENVIO`/`CONSULTA`).
- `registrarConsultaPendente` → só em `PENDENTE`; incrementa `tentativasConsulta` e **verifica os limites**: se
  `tentativasConsulta >= limites.maxTentativas()` **ou** `agora > prazoConsultaAte` → `EXPIRADA`, `[OPERACAO_EXPIRADA]`;
  senão, atualiza `proximaTentativaEm` e devolve `[]` (evita ruído).
- `registrarFalhaConsulta` → só em `PENDENTE`; incrementa `tentativasConsulta`, `[CONSULTA_FALHOU]`, e aplica a mesma
  verificação de limites → `[CONSULTA_FALHOU, OPERACAO_EXPIRADA]` se estourou.
- `confirmar` → `CONFIRMADA`, `[OPERACAO_CONFIRMADA]`. `concluir` → `CONCLUIDA`, `[CONTA_RECEBIMENTO_ATUALIZADA]`.
- `reenviar` → de `FALHA_ENVIO` para `SOLICITADA`, zera `tentativasEnvio`, `proximaTentativaEm = agora`, `[REENVIO_SOLICITADO]`.
- `reconsultar` → de `EXPIRADA` para `PENDENTE`, zera `tentativasConsulta`, `prazoConsultaAte = agora + limites.prazoMaximo()`,
  `proximaTentativaEm = agora`, `[RECONSULTA_SOLICITADA]`.
- `proximaTentativaEm = null` nos status sem worker: `CONFIRMADA`, `CONCLUIDA`, `REJEITADA`, `FALHA_ENVIO`, `EXPIRADA`.
- Método chamado em status não permitido (transição ou não) → `TransicaoInvalidaException`. Toda validação acontece
  **antes** de qualquer mutação: o estado fica intacto (D19).

**Value objects de apoio** (records em `domain/operacao`): `LimitesConsulta(maxTentativas > 0, prazoMaximo > 0)` e
`LimitesEnvio(maxTentativas > 0)`, montados pela `application` a partir de `app.consulta.*` / `app.envio.max-tentativas`;
`ErroIntegracao(tipo, httpStatus?, mensagem)`; `FaseRejeicao {ENVIO, CONSULTA}`;
`EventoOperacao(tipo, statusAnterior?, statusNovo, origem, detalhe, ocorridoEm)`, com `detalhe` = `Map<String, Object>`
imutável e ordenado (o adapter de persistência serializa para `jsonb`; o domínio não conhece Jackson).

Toda mudança de status passa por um único método privado `transicionar(novo)` que valida contra
`StatusOperacao.podeTransicionarPara(novo)` e lança `TransicaoInvalidaException` caso contrário.

## Máquina de estados

```mermaid
stateDiagram-v2
  [*] --> SOLICITADA: solicitar
  SOLICITADA --> SOLICITADA: falha retentável (retry)
  SOLICITADA --> PENDENTE: 202 + protocolo
  SOLICITADA --> REJEITADA: 422 da Central (rejeição síncrona)
  SOLICITADA --> FALHA_ENVIO: não retentável / tentativas esgotadas
  FALHA_ENVIO --> SOLICITADA: reenviar (usuário)
  PENDENTE --> CONFIRMADA: Central CONFIRMADA
  PENDENTE --> REJEITADA: Central REJEITADA
  PENDENTE --> EXPIRADA: prazo/tentativas de consulta esgotados
  EXPIRADA --> PENDENTE: reconsultar (usuário)
  CONFIRMADA --> CONCLUIDA: conta de recebimento atualizada
  CONCLUIDA --> [*]
  REJEITADA --> [*]
```

> O laço `SOLICITADA → SOLICITADA` do diagrama **não é uma transição**: é o evento `ENVIO_TENTATIVA_FALHOU` sem mudança de
> status. A diagonal da tabela abaixo é proibida em `podeTransicionarPara` (D20).

**Transições permitidas (fonte única — enum `StatusOperacao`):**

| De \ Para | SOLICITADA | PENDENTE | CONFIRMADA | CONCLUIDA | REJEITADA | FALHA_ENVIO | EXPIRADA |
|---|---|---|---|---|---|---|---|
| SOLICITADA | — | ✅ | | | ✅ | ✅ | |
| PENDENTE | | — | ✅ | | ✅ | | ✅ |
| CONFIRMADA | | | — | ✅ | | | |
| CONCLUIDA | | | | — | | | |
| REJEITADA | | | | | — | | |
| FALHA_ENVIO | ✅ | | | | | — | |
| EXPIRADA | | ✅ | | | | | — |

Terminais: `CONCLUIDA`, `REJEITADA`. "Terminais para polling da UI": também `FALHA_ENVIO` e `EXPIRADA`
(param até ação do usuário).

**Reserva de parcelas:** parcelas ficam reservadas (`ativa = true`) em todos os status, exceto `REJEITADA`.
Ao rejeitar, `ativa = false` na mesma transação.
`ativa` é derivada do status (`status != REJEITADA`) pelo mapper de persistência; o domínio não guarda o campo (D21).

## Eventos (`TipoEvento`)

| Tipo | Origem | Detalhe (JSON) |
|---|---|---|
| OPERACAO_SOLICITADA | USUARIO | parcelas, valorTotal, contaMascarada |
| REQUISICAO_DUPLICADA_IGNORADA | USUARIO | idempotencyKey |
| ENVIO_TENTATIVA_FALHOU | SISTEMA | tentativa, erro (tipo, httpStatus, mensagem), proximaTentativaEm |
| ENVIO_ACEITO | CENTRAL | httpStatus 202, protocolo, replay (bool) |
| ENVIO_FALHOU_DEFINITIVO | SISTEMA | motivo, ultimoErro |
| CONSULTA_FALHOU | SISTEMA | tentativa, erro, proximaTentativaEm |
| OPERACAO_CONFIRMADA | CENTRAL | httpStatus, corpo resumido |
| OPERACAO_REJEITADA | CENTRAL | httpStatus, motivoRejeicao, fase (ENVIO/CONSULTA) |
| CONTA_RECEBIMENTO_ATUALIZADA | SISTEMA | parcelas, contaMascarada |
| OPERACAO_EXPIRADA | SISTEMA | tentativas, prazo |
| REENVIO_SOLICITADO | USUARIO | — |
| RECONSULTA_SOLICITADA | USUARIO | — |

**Eventos sem mudança de status** (`REQUISICAO_DUPLICADA_IGNORADA`, `ENVIO_TENTATIVA_FALHOU`, `CONSULTA_FALHOU`):
`statusAnterior = statusNovo = status atual`. `REENVIO_SOLICITADO` e `RECONSULTA_SOLICITADA` registram a própria
transição (`FALHA_ENVIO → SOLICITADA`, `EXPIRADA → PENDENTE`). `statusAnterior` só é nulo em `OPERACAO_SOLICITADA`.

## Outras entidades

- **Autorizacao**: `id (UUID)`, `beneficiarioId`, `convenioId`, `autorizacaoCentralId`, `termoVersao`, `aceitoEm`, `canal`, `status (ATIVA)`. Único (beneficiarioId, convenioId).
- **Parcela** (da agenda, não persistida — consultada ao vivo na Central): `parcelaId, convenioId, convenioNome, valor, dataDesconto, status (ABERTA|EM_PORTABILIDADE|PORTADA|LIQUIDADA), credorAtual`.
- **CarteiraRecebivel**: `id`, `parcelaId (único)`, `operacaoId`, `beneficiarioId`, `convenioId`, `valor`, `dataDesconto`, conta de recebimento, `incluidaEm`.

## Hash canônico (idempotência)

`requestHash = sha256hex(beneficiarioId + "|" + sort(parcelaIds).join(",") + "|" + banco + "|" + agencia + "|" + conta)`
A ordem das parcelas no request **não** altera o hash (testar).

## Schema (Flyway)

```sql
-- V1__autorizacao.sql
create table autorizacao (
  id uuid primary key,
  beneficiario_id varchar(64) not null,
  convenio_id varchar(64) not null,
  autorizacao_central_id varchar(64) not null,
  termo_versao varchar(16) not null,
  aceito_em timestamptz not null,
  canal varchar(16) not null,
  status varchar(16) not null,
  constraint uk_autorizacao unique (beneficiario_id, convenio_id)
);

-- V2__operacao.sql
create table operacao (
  id uuid primary key,
  idempotency_key varchar(64) not null unique,
  request_hash char(64) not null,
  beneficiario_id varchar(64) not null,
  credor_cessionario varchar(64) not null,
  conta_banco char(3) not null,
  conta_agencia char(4) not null,
  conta_numero varchar(16) not null,
  protocolo varchar(64) unique,
  status varchar(20) not null,
  motivo_rejeicao varchar(255),
  tentativas_envio int not null default 0,
  tentativas_consulta int not null default 0,
  proxima_tentativa_em timestamptz,
  prazo_consulta_ate timestamptz,
  criada_em timestamptz not null,
  atualizada_em timestamptz not null,
  version bigint not null default 0
);
create index ix_operacao_worker on operacao (status, proxima_tentativa_em);
create index ix_operacao_beneficiario on operacao (beneficiario_id, criada_em desc);

create table operacao_parcela (
  operacao_id uuid not null references operacao(id),
  parcela_id varchar(64) not null,
  convenio_id varchar(64) not null,
  valor numeric(15,2) not null,
  data_desconto date not null,
  ativa boolean not null default true,
  primary key (operacao_id, parcela_id)
);
-- uma parcela só pode estar em UMA operação ativa
create unique index uk_parcela_ativa on operacao_parcela (parcela_id) where ativa;

-- V3__operacao_evento.sql
create table operacao_evento (
  id bigserial primary key,
  operacao_id uuid not null references operacao(id),
  tipo varchar(40) not null,
  status_anterior varchar(20),
  status_novo varchar(20),
  origem varchar(10) not null,
  detalhe jsonb not null default '{}'::jsonb,
  ocorrido_em timestamptz not null
);
create index ix_evento_operacao on operacao_evento (operacao_id, id);

create or replace function bloquear_alteracao_evento() returns trigger as $$
begin
  raise exception 'operacao_evento é append-only: % não permitido', tg_op;
end; $$ language plpgsql;

create trigger trg_evento_append_only
  before update or delete on operacao_evento
  for each row execute function bloquear_alteracao_evento();

-- V4__carteira.sql
create table carteira_recebivel (
  id uuid primary key,
  parcela_id varchar(64) not null unique,
  operacao_id uuid not null references operacao(id),
  beneficiario_id varchar(64) not null,
  convenio_id varchar(64) not null,
  valor numeric(15,2) not null,
  data_desconto date not null,
  conta_banco char(3) not null,
  conta_agencia char(4) not null,
  conta_numero varchar(16) not null,
  incluida_em timestamptz not null
);

-- V5__nomes_das_constraints.sql (D31): as uniques inline acima ganham nomes explícitos, porque a aplicação
-- identifica a violação pelo nome (D30): uk_operacao_idempotency_key, uk_operacao_protocolo e uk_carteira_parcela.
```
