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

### Comportamento (métodos do agregado — retornam o `EventoOperacao` gerado)
- `static Operacao solicitar(...)` → status `SOLICITADA`, evento `OPERACAO_SOLICITADA`, `proximaTentativaEm = agora`.
- `registrarFalhaEnvio(erro, retentavel, proximaTentativa)` → mantém `SOLICITADA` (evento `ENVIO_TENTATIVA_FALHOU`)
  ou vai para `FALHA_ENVIO` (evento `ENVIO_FALHOU_DEFINITIVO`) se não retentável ou tentativas esgotadas.
- `aceitarProtocolo(protocolo, agora, limites)` → `PENDENTE`, `prazoConsultaAte = agora + limites.prazoMaximo()`, evento `ENVIO_ACEITO`.
- `rejeitar(motivo, origem)` → `REJEITADA`, evento `OPERACAO_REJEITADA`.
- `registrarConsultaPendente(proxima, agora, limites)` → incrementa `tentativasConsulta` e **verifica os limites**:
  se `tentativasConsulta >= limites.maxTentativas()` **ou** `agora > prazoConsultaAte` → `EXPIRADA` com evento `OPERACAO_EXPIRADA`;
  senão, atualiza `proximaTentativaEm` e segue **sem evento** (evita ruído).
- `registrarFalhaConsulta(erro, proxima, agora, limites)` → incrementa `tentativasConsulta`, evento `CONSULTA_FALHOU`; aplica a mesma
  verificação de limites → `EXPIRADA` (evento `OPERACAO_EXPIRADA`) se estourou.
- `confirmar()` → `CONFIRMADA`, evento `OPERACAO_CONFIRMADA`.
- `concluir()` → `CONCLUIDA`, evento `CONTA_RECEBIMENTO_ATUALIZADA`.
- `reenviar()` → de `FALHA_ENVIO` para `SOLICITADA`, zera `tentativasEnvio`, evento `REENVIO_SOLICITADO`.
- `reconsultar(agora, limites)` → de `EXPIRADA` para `PENDENTE`, zera `tentativasConsulta`, `prazoConsultaAte = agora + limites.prazoMaximo()`, evento `RECONSULTA_SOLICITADA`.

**`LimitesConsulta`** (record em `domain/operacao`): `maxTentativas` (int > 0) + `prazoMaximo` (`Duration` > 0), montado
pela `application` a partir de `app.consulta.max-tentativas` / `app.consulta.prazo-maximo`. O domínio não lê
configuração nem relógio: `agora` (do `Clock`) e `LimitesConsulta` chegam por parâmetro. `prazoMaximo` define
`prazoConsultaAte` ao entrar em `PENDENTE` (`aceitarProtocolo`, `reconsultar`); `maxTentativas` e `prazoConsultaAte`
são os limites verificados em `registrarConsultaPendente` e `registrarFalhaConsulta`, que retornam os eventos gerados
(lista possivelmente vazia).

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
```
