# Plataforma de Portabilidade de Convênios

O beneficiário autoriza a consulta da sua agenda de descontos consignados, escolhe parcelas e pede a portabilidade
para uma nova conta de recebimento. O backend conversa com a **Central de Convênios** (simulada, com latência e falhas)
de forma assíncrona, idempotente e assinada com HMAC, e cada passo fica numa trilha de auditoria imutável.

| Detalhe de uma operação concluída | Rejeição da Central, com a trilha |
|---|---|
| ![Detalhe de uma operação concluída: stepper, dados e trilha de auditoria](docs/img/detalhe-concluida.png) | ![Operação rejeitada pela Central: alerta com o motivo e trilha](docs/img/detalhe-rejeitada.png) |

---

## Sumário
- [Como rodar](#como-rodar)
- [Arquitetura](#arquitetura)
- [Decisões (ADRs)](#decisões-adrs)
- [Bibliotecas](#bibliotecas)
- [Simulação da Central](#simulação-da-central)
- [Requisitos do desafio → código → teste](#requisitos-do-desafio--código--teste)
- [Trade-offs e limitações conhecidas](#trade-offs-e-limitações-conhecidas)
- [O que eu faria com mais tempo](#o-que-eu-faria-com-mais-tempo)
- [Uso de IA](#uso-de-ia)

---

## Como rodar

### Pré-requisitos
- **Docker** (com Docker Compose v2): basta para subir tudo.
- Para rodar módulo a módulo ou os testes: **Java 21** e **Node 22** (versões em `.java-version`, `.sdkmanrc` e `.nvmrc`).
- Para o smoke test: `bash`, `curl`, `jq` e `uuidgen`.

### Com Docker Compose (um comando)
```bash
docker compose up --build
```
O primeiro build baixa as dependências Maven e npm e leva de **5 a 10 minutos** (só o download do Maven levou ~7 min
na simulação do avaliador); os seguintes usam o cache. Para subir em segundo plano e só voltar ao terminal quando tudo
estiver saudável: `docker compose up --build -d --wait`.

Quando os quatro serviços estiverem `healthy` (`docker compose ps`):

| Serviço | Endereço |
|---|---|
| Frontend | http://localhost:3000 |
| Backend (API e Swagger UI) | http://localhost:8080/api/v1 · http://localhost:8080/swagger-ui.html |
| Central de Convênios simulada | http://localhost:8081 (admin em `/admin/simulacao`) |
| Postgres | localhost:5432 (db, usuário e senha `portabilidade`) |

Em outro terminal, o smoke test confere o fluxo feliz até `CONCLUIDA` e uma rejeição (`REJ`) até `REJEITADA`:
```bash
scripts/smoke.sh        # imprime PASS/FAIL por passo; exit code 0 só se tudo passar
```
Para parar: `docker compose down` (os dados do Postgres ficam no volume; `docker compose down -v` apaga).

#### Porta ocupada?
Se a porta 5432 (ou 8080, 8081, 3000) já estiver em uso, por exemplo por outro Postgres local, o compose para com
`Bind for 0.0.0.0:5432 failed: port is already allocated`. Nesse caso:
```bash
cp .env.example .env
# edite .env e troque a porta, ex.: POSTGRES_PORT=55432 (ou BACKEND_PORT, CENTRAL_MOCK_PORT, FRONTEND_PORT)
docker compose up --build
```
O `scripts/smoke.sh` lê as portas do mesmo `.env`. Ao trocar `BACKEND_PORT` ou `FRONTEND_PORT`, use `--build`: a URL
da API entra no build do frontend e a origem do frontend entra no CORS do backend.

### Local, módulo a módulo
```bash
docker compose up -d postgres                 # só o banco (porta do .env, padrão 5432)
./mvnw -pl central-mock spring-boot:run       # Central simulada em :8081
./mvnw -pl backend spring-boot:run            # backend em :8080 (perfil local: defaults de dev)
cd frontend && npm install && npm run dev     # frontend em :5173
```
Se mudou `POSTGRES_PORT` no `.env`, exporte a mesma variável antes do backend: `POSTGRES_PORT=55432 ./mvnw -pl backend spring-boot:run`.

### Testes
> **Os testes do backend exigem Docker em execução**: os de integração sobem um Postgres real com Testcontainers.

```bash
./mvnw verify                                       # backend (unitários, integração, ArchUnit) + central-mock
cd frontend && npm test && npm run lint && npm run typecheck
```
O CI (GitHub Actions) roda os mesmos comandos a cada push.

---

## Arquitetura

Monorepo com três aplicações independentes que só conversam por contrato HTTP; nenhum código é compartilhado entre o
backend e a Central simulada (ADR-0001, ADR-0003).

```mermaid
flowchart LR
  U[Usuário] --> FE[frontend<br/>React + Vite<br/>nginx :3000]
  FE -->|REST /api/v1<br/>Idempotency-Key<br/>X-Correlation-Id| BE[backend<br/>Spring Boot<br/>:8080]
  BE -->|JPA / Flyway| DB[(Postgres 16)]
  BE -->|HTTP + HMAC-SHA256<br/>Idempotency-Key| CM[central-mock<br/>Spring Boot<br/>:8081]
  subgraph workers do backend
    W1[EnvioOperacaoWorker]
    W2[ConsultaStatusWorker]
  end
  BE --- W1
  BE --- W2
```

- **Backend hexagonal** (ADR-0002): `domain` em Java puro (máquina de estados, regras de elegibilidade, backoff),
  `application` com casos de uso e ports, `adapter` (web, Central, persistência, workers). Regras checadas por ArchUnit.
- **Central simulada** como serviço separado: assinatura HMAC nos dois sentidos, idempotência própria, falhas aleatórias e
  cenários determinísticos.
- **Frontend** com TanStack Query: polling condicional, tipos gerados do OpenAPI do backend (`npm run gen:api`).

### Máquina de estados da operação

```mermaid
stateDiagram-v2
  [*] --> SOLICITADA: solicitar
  SOLICITADA --> PENDENTE: 202 + protocolo
  SOLICITADA --> REJEITADA: 422 da Central (rejeição no envio)
  SOLICITADA --> FALHA_ENVIO: não retentável / tentativas esgotadas
  FALHA_ENVIO --> SOLICITADA: reenviar (usuário)
  PENDENTE --> CONFIRMADA: Central CONFIRMADA
  PENDENTE --> REJEITADA: Central REJEITADA
  PENDENTE --> EXPIRADA: prazo de consulta esgotado
  EXPIRADA --> PENDENTE: reconsultar (usuário)
  CONFIRMADA --> CONCLUIDA: conta de recebimento atualizada
  CONCLUIDA --> [*]
  REJEITADA --> [*]
```
Para o usuário, os status são agrupados em **Pendente**, **Confirmada**, **Rejeitada** e **Falha**. As parcelas ficam
reservadas em todos os status, exceto `REJEITADA`. Cada transição grava um evento na trilha
(`specs/03-domain-model.md`).

### Fluxo assíncrono

```mermaid
sequenceDiagram
  autonumber
  participant FE as Frontend
  participant BE as Backend
  participant DB as Postgres
  participant W as Workers
  participant C as Central
  FE->>BE: POST /operacoes (Idempotency-Key)
  BE->>C: GET agenda (revalida elegibilidade)
  BE->>DB: operação SOLICITADA + evento (mesma transação)
  BE-->>FE: 202 Accepted + Location
  BE->>C: envio imediato após o commit (HMAC, mesma Idempotency-Key)
  C-->>BE: 202 + protocolo
  BE->>DB: PENDENTE + evento
  loop até terminal
    FE->>BE: GET /operacoes/{id} (a cada 2 s)
  end
  W->>DB: FOR UPDATE SKIP LOCKED (vencidas)
  W->>C: GET status (backoff com full jitter, respeita Retry-After)
  C-->>W: CONFIRMADA
  W->>DB: CONFIRMADA → CONCLUIDA, carteira + eventos
```
- A API responde 202 sem esperar a Central. O envio sai logo após o commit e, se esse disparo se perder, o
  `EnvioOperacaoWorker` pega a operação no próximo ciclo. Duas instâncias nunca processam a mesma operação
  (`FOR UPDATE SKIP LOCKED`, ADR-0005).
- Falhas transitórias (503, timeout, resposta com assinatura inválida) são reagendadas com backoff exponencial e full
  jitter (ADR-0006), e o agendamento é persistido. Depois de 6 tentativas de envio, a operação vai para `FALHA_ENVIO`
  (com Reenviar); depois de 10 min de consulta sem resposta final, vai para `EXPIRADA` (com Consultar novamente).
- **Idempotência em duas camadas** (ADR-0004): a chave do cliente impede operação duplicada no backend (índice único +
  hash do corpo), e a mesma chave enviada à Central faz o retry receber o mesmo protocolo (`replay=true` na trilha).

---

## Decisões (ADRs)

| ADR | Decisão |
|---|---|
| [0001](docs/adr/0001-monorepo-tres-aplicacoes.md) | Monorepo com três aplicações independentes |
| [0002](docs/adr/0002-arquitetura-hexagonal-backend.md) | Arquitetura hexagonal (ports & adapters) no backend |
| [0003](docs/adr/0003-central-mock-servico-separado.md) | Mock da Central como serviço Spring separado |
| [0004](docs/adr/0004-idempotencia-duas-camadas.md) | Idempotência em duas camadas |
| [0005](docs/adr/0005-workers-persistidos-skip-locked.md) | Workers persistidos com `FOR UPDATE SKIP LOCKED` |
| [0006](docs/adr/0006-backoff-exponencial-full-jitter.md) | Retry com backoff exponencial, full jitter e agendamento persistido |
| [0007](docs/adr/0007-hmac-sha256-canonical-request.md) | Integridade via HMAC-SHA256 com requisição canônica e timestamp |
| [0008](docs/adr/0008-trilha-eventos-append-only.md) | Trilha de eventos append-only garantida pelo banco |
| [0009](docs/adr/0009-frontend-polling-tanstack-query.md) | Frontend com TanStack Query e polling condicional |
| [0010](docs/adr/0010-stack-java21-boot35-postgres.md) | Java 21, Spring Boot 3.5, Postgres 16, Flyway e Testcontainers |

As decisões menores, tomadas durante a implementação (D1–D73, cada uma com o motivo), estão em
[`docs/ai-usage/decisions-log.md`](docs/ai-usage/decisions-log.md). As specs que guiaram tudo estão em [`specs/`](specs/).

---

## Bibliotecas

| Módulo | Biblioteca | Por quê |
|---|---|---|
| backend | Spring Boot web, validation, data-jpa, actuator | Base REST, Bean Validation, persistência e health check |
| backend | `RestClient` sobre o JDK HttpClient | Cliente HTTP síncrono com timeouts explícitos, sem trazer WebFlux |
| backend | PostgreSQL + Flyway | Banco e migrations versionadas, incluindo o trigger append-only e o índice único parcial |
| backend | springdoc-openapi | Swagger UI e o documento OpenAPI de onde o frontend gera os tipos |
| backend (teste) | Testcontainers, WireMock, Awaitility, ArchUnit | Postgres real (SKIP LOCKED, trigger), Central com falhas e respostas assinadas, asserções assíncronas sem `sleep`, regras da arquitetura |
| central-mock | Spring Boot web, validation, actuator | Serviço HTTP enxuto, com estado em memória |
| frontend | React 19, React Router, Vite | SPA com rotas e build rápido |
| frontend | TanStack Query | Estado de servidor, cache e polling condicional (`refetchInterval`) |
| frontend | react-hook-form + zod | Formulários tipados e validados no cliente com as mesmas regras do backend |
| frontend | Tailwind + shadcn/ui (Radix), sonner, lucide-react | UI acessível com pouco código, toasts e ícones |
| frontend (teste) | Vitest, Testing Library, MSW | Testes de componente contra uma API simulada com fixtures capturadas do backend real |
| frontend (dev) | openapi-typescript | Tipos TypeScript gerados do OpenAPI: nenhum DTO é redigitado |

Sem Lombok. Qualquer dependência fora desta lista exigiu aprovação (`specs/02-architecture.md` §Bibliotecas).

---

## Simulação da Central

A Central simulada (`central-mock`) implementa o contrato de `specs/04-central-contract.md`: assina toda resposta,
rejeita requisição sem HMAC válido (401) e é idempotente por `Idempotency-Key`. O estado (autorizações, agendas,
operações) fica **em memória**.

**Falhas aleatórias** (padrão; valem para beneficiários sem prefixo):

| Falha | Taxa padrão |
|---|---|
| Indisponível (503) | 10% |
| Timeout antes de processar | 5% |
| Timeout **depois** de processar (o retry recebe o mesmo protocolo) | 5% |
| Resposta com assinatura inválida | 3% |
| Rejeição da operação | 20% |
| Latência até a confirmação | 3 a 10 s |

**Cenários determinísticos** (prefixo do `beneficiarioId`, para demo e testes; ignoram as taxas):

| Prefixo | Comportamento |
|---|---|
| `REJ` | operação sempre rejeitada (margem consignável insuficiente) |
| `INDISP` | envio sempre 503 (leva a `FALHA_ENVIO` e ao botão Reenviar) |
| `TIMEOUT` | primeiro envio dá timeout depois de processar; o retry recebe o mesmo protocolo (`replay=true`) |
| `LENTO` | confirmação em 60 s (mostra o polling e o backoff) |
| `RECUSA` | envio devolve 422 (rejeição síncrona, no envio) |
| `INVALIDA` | duas respostas de status com assinatura inválida, depois a correta |

**Admin** (sem HMAC, só para demo e testes):
```bash
curl -s localhost:8081/admin/simulacao                       # configuração atual
curl -s -X PUT localhost:8081/admin/simulacao -H 'Content-Type: application/json' \
  -d "$(curl -s localhost:8081/admin/simulacao | jq '.habilitada = false')"   # desliga as falhas aleatórias
curl -s -X POST localhost:8081/admin/simulacao/reset         # limpa o estado e volta ao padrão
```
- `scripts/chaos.sh`: cria N operações com as taxas padrão e confere que nenhuma ficou presa, nenhum protocolo se
  duplicou e nenhuma parcela entrou em duas operações ativas.
- [`docs/demo-roteiro.md`](docs/demo-roteiro.md): roteiro de demonstração de ~10 min com os seis cenários, executado
  contra a stack (resultado no fim do documento).

---

## Requisitos do desafio → código → teste

IDs de teste da matriz em [`specs/08-testing.md`](specs/08-testing.md). Os caminhos são relativos a
`backend/src/main/java/br/com/portabilidade/` (backend) e `frontend/src/` (frontend).

| Requisito | Onde está | Testes que provam |
|---|---|---|
| **RF-01** Opt-in com consentimento | `application/usecase/RegistrarAutorizacaoUseCase`, `adapter/in/web/AutorizacaoController`; front `features/optin/DialogAutorizacao` | `AutorizacaoApiTest` (I-14: Central fora → nada persistido), `AutorizacaoControllerTest` (mock), `BeneficiarioPage.test` |
| **RF-02** Agenda com elegibilidade | `domain/agenda/Elegibilidade`, `application/usecase/ConsultarAgendaUseCase`; front `pages/AgendaPage` | `ElegibilidadeTest` (U-08), `AgendaApiTest` (I-07..I-10), `AgendaGeneratorTest` (M-05), `AgendaPage.test` (F-01, F-06) |
| **RF-03** Iniciar portabilidade (202, idempotente) | `application/usecase/IniciarPortabilidadeUseCase`, `adapter/in/web/OperacaoController`; front `pages/NovaOperacaoPage`, `features/operacao/useChaveIdempotencia` | `OperacaoCriacaoApiTest` (I-01, I-02, I-04), `OperacaoCorridaApiTest` (I-03, 10 POSTs concorrentes), `NovaOperacaoPage.test` (F-02, F-03, F-07) |
| **RF-04** Acompanhar status (assíncrono) | `domain/operacao/StatusOperacao`, `adapter/in/scheduler/EnvioOperacaoWorker` e `ConsultaStatusWorker`; front `pages/OperacaoDetalhePage` | `StatusOperacaoTest` (U-01..U-03), `ConsultaStatusApiTest` (I-16..I-20), `OperacaoDetalhePage.test` (F-04: polling para no terminal) |
| **RF-05** Trilha de eventos | `domain/operacao/EventoOperacao`, migration `V3__operacao_evento.sql`; front `features/operacao/EventTimeline` | `OperacaoCriacaoApiTest` (I-01), `EnvioOperacaoApiTest` (I-11), `InvarianteAuditoria` (I-23), `EventTimeline.test` |
| **RF-06** Rejeição e falhas de integração | `adapter/out/central/CentralErrorMapper`, `adapter/in/web/GlobalExceptionHandler`; front `features/operacao/AlertasDaOperacao`, `lib/errorMessages` | `CentralErrorMapperTest` (U-07), `CentralConveniosHttpClientFalhasTest`, `AgendaApiTest`, `OperacaoDetalhePage.test` (F-05) |
| **RF-07** Conta de recebimento após confirmação | `application/usecase/ConcluirOperacaoUseCase`, migration `V4__carteira.sql`; front `pages/CarteiraPage` | `ConsultaStatusApiTest` (I-16, I-17), `CarteiraPage.test`, `scripts/smoke.sh` |
| **RF-08** Painel de auditoria | `application/usecase/ConsultarOperacoesUseCase`; front `pages/AuditoriaPage` | `OperacaoConsultaApiTest` (filtros, paginação, validação), `AuditoriaPage.test` |
| **RNF-01** HMAC nos dois sentidos | `adapter/out/central/HmacSigner`, `HmacClientInterceptor`, verificação no `CentralConveniosHttpClient`; mock `HmacVerificationFilter` e `HmacResponseSigningFilter` | `HmacSignerTest` (U-06), `HmacVectorsTest` (vetores iguais nos dois módulos), `AgendaApiTest` (I-09), `HmacFiltersHttpTest` (I-15, M-01) |
| **RNF-02** Idempotência | índice único + `RequestHash` no backend; `Idempotency-Key` repassada à Central | `RequestHashTest` (U-05), I-01..I-06, `OperacaoPortabilidadeControllerTest` (M-02), F-02, F-03 |
| **RNF-03** Confirmação assíncrona com retry e backoff | `domain/shared/BackoffPolicy`, workers com `FOR UPDATE SKIP LOCKED` | `BackoffPolicyTest` (U-04), I-11, I-16, I-18, I-19, `WorkersConcorrentesApiTest` (I-21), `SkipLockedTest`, `scripts/chaos.sh` |
| **RNF-04** Erros de integração explícitos | hierarquia `CentralIntegracaoException`, ProblemDetail com `code` | `CentralErrorMapperTest` (U-07), I-07..I-13, `ErrorCodeCatalogoTest` |
| **RNF-05** Trilha imutável | trigger em `V3__operacao_evento.sql`, entidade `@Immutable` | `AuditoriaPersistenciaTest` (I-22: UPDATE/DELETE falham), I-23 |
| **RNF-06** Qualidade e manutenibilidade | hexagonal, domínio sem framework | `ArchitectureTest` (A-01), CI com lint e typecheck |
| **RNF-07** Executável e documentado | `docker-compose.yml`, Dockerfiles, este README | `scripts/smoke.sh`, simulação do avaliador num clone limpo (session-log da Fase 8) |
| **RNF-08** Observabilidade mínima | `adapter/in/web/CorrelationIdFilter`, `correlationId` no MDC e no ProblemDetail | `CorrelationIdFilterTest`, `MascaramentoApiTest` (conta nunca aparece inteira em log e resposta) |

---

## Trade-offs e limitações conhecidas
- **Mock em memória:** reiniciar o `central-mock` com operações em andamento faz a Central "esquecer" os protocolos.
  As consultas passam a falhar e a operação termina em `EXPIRADA` (com Consultar novamente), sem corromper estado. Num
  ambiente real, a Central é a fonte da verdade.
- **Transação aberta durante o HTTP:** o worker reivindica a operação com `FOR UPDATE SKIP LOCKED` e chama a Central
  dentro da mesma transação. É simples e correto (o lock garante exclusividade), mas segura uma conexão do pool durante
  a chamada (limitada pelos timeouts de 2 s + 3 s). Em escala, a alternativa é um *lease* (`locked_until`) com a chamada
  fora da transação.
- **Chaves de idempotência sem TTL:** ficam para sempre junto da operação. Em produção, entraria uma retenção (ex.: 24 h
  a 7 dias) com expurgo.
- **Spring Boot 3.5 fora do suporte OSS:** escolhido pela maturidade do ecossistema na época da especificação
  (ADR-0010); a migração para a linha 4.x está na lista abaixo.
- **Polling em vez de push:** 2 s no detalhe e 5 s na auditoria; suficiente para o volume do desafio (ADR-0009).
- **Bundle do frontend:** o chunk principal tem ~476 kB (153 kB com gzip), abaixo do limite de aviso do Vite, mas com
  pouca folga; o próximo passo seria separar os vendors.
- **Sem autenticação de usuário:** fora do escopo do desafio; o `beneficiarioId` é informado na tela.

## O que eu faria com mais tempo
- **Spring Boot 4** (e Spring Framework 7), saindo da linha 3.5.
- **Lease** (`locked_until` + chamada fora da transação) no lugar do lock longo nos workers.
- **SSE** (`/operacoes/{id}/stream`) no lugar do polling na tela de detalhe.
- **Circuit breaker** (Resilience4j) no cliente da Central, integrado ao reagendamento.
- **mTLS ou assinatura assimétrica** (ex.: Ed25519) no lugar do segredo HMAC compartilhado, com rotação de chaves.
- **TTL das chaves de idempotência**, com expurgo.
- **Observabilidade:** métricas (Micrometer/Prometheus) de tentativas, latência e status, tracing distribuído
  (OpenTelemetry) e logs em JSON.
- Testes E2E com Playwright do fluxo feliz e de uma rejeição.

---

## Uso de IA

O projeto foi construído com **Spec-Driven Development**, com o humano no controle. O desafio foi analisado com IA, e
as decisões do humano viraram specs (requisitos EARS com IDs, contratos, testes) e ADRs. O Claude Code implementou fase
a fase, seguindo o [`CLAUDE.md`](CLAUDE.md) (regras invioláveis: nunca enfraquecer teste, contrato congelado, TDD nos
pontos críticos, parar em cada checkpoint), com revisão humana ao fim de cada fase.

| Métrica | Valor |
|---|---|
| Fases concluídas (com checkpoint humano) | 9 (0 a 8) |
| Tasks (Fases 0 a 8) | 51 |
| Testes | backend 578 · central-mock 125 · frontend 138 |
| Decisões registradas | 73 (D1–D73) + 10 ADRs |
| Bugs reais achados por testes, CI ou smoke | 3: soma de taxas em `double` no mock (teste de borda), corrida de idempotência da I-03 (CI), gerador aleatório ausente na JRE da imagem Docker (smoke contra o compose) |

Processo, prompts, decisões e o diário de cada sessão (inclusive os erros da IA e como foram corrigidos) estão em
[`docs/ai-usage/`](docs/ai-usage/).
