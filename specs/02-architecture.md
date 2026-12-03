# 02 — Arquitetura

## Visão de componentes

```mermaid
flowchart LR
  U[Usuário] --> FE[frontend<br/>React + Vite<br/>:5173]
  FE -->|REST /api/v1<br/>Idempotency-Key<br/>X-Correlation-Id| BE[backend<br/>Spring Boot<br/>:8080]
  BE -->|JPA / Flyway| DB[(Postgres<br/>:5432)]
  BE -->|HTTP + HMAC<br/>Idempotency-Key| CM[central-mock<br/>Spring Boot<br/>:8081]
  subgraph backend workers
    W1[EnvioOperacaoWorker]
    W2[ConsultaStatusWorker]
  end
  BE --- W1
  BE --- W2
```

Três aplicações independentes num monorepo (ADR-0001). O `central-mock` é um serviço separado (ADR-0003),
de propósito: força uma integração HTTP real, com assinatura, timeouts e falhas de rede de verdade.
**Nenhum código é compartilhado** entre `backend` e `central-mock`: são sistemas de organizações diferentes,
que conversam só pelo contrato. O assinador HMAC é duplicado de propósito (classe pequena, testada nos dois lados).

## Backend — arquitetura hexagonal (ADR-0002)

```
br.com.portabilidade
├── domain/                       # Java puro: sem Spring/JPA/Jackson
│   ├── operacao/
│   │   ├── Operacao.java               # agregado; transições de estado
│   │   ├── StatusOperacao.java         # enum + transições permitidas
│   │   ├── EventoOperacao.java         # value object do evento
│   │   ├── TipoEvento.java
│   │   ├── OrigemEvento.java
│   │   ├── ContaRecebimento.java       # record com validação
│   │   └── TransicaoInvalidaException.java
│   ├── autorizacao/Autorizacao.java
│   ├── agenda/Parcela.java, StatusParcela.java, Elegibilidade.java
│   └── shared/BackoffPolicy.java, DomainException.java
├── application/
│   ├── port/in/                  # interfaces dos casos de uso
│   ├── port/out/                 # CentralConveniosPort, OperacaoRepositoryPort, EventoRepositoryPort,
│   │                             # AutorizacaoRepositoryPort, CarteiraRepositoryPort
│   └── usecase/
│       ├── RegistrarAutorizacaoUseCase
│       ├── ConsultarAgendaUseCase
│       ├── IniciarPortabilidadeUseCase     # idempotência local
│       ├── EnviarOperacaoUseCase           # chamado pelo worker
│       ├── ConsultarStatusOperacaoUseCase  # chamado pelo worker
│       ├── ConcluirOperacaoUseCase         # atualização da conta de recebimento
│       ├── ReenviarOperacaoUseCase / ReconsultarOperacaoUseCase
│       └── ConsultarOperacoesUseCase       # painel e detalhe
├── adapter/
│   ├── in/web/                   # controllers, DTOs (records), GlobalExceptionHandler, CorrelationIdFilter
│   ├── in/scheduler/             # EnvioOperacaoWorker, ConsultaStatusWorker (@Scheduled)
│   ├── out/central/              # CentralConveniosHttpClient, HmacSigner, DTOs da Central, ErrorMapper
│   └── out/persistence/          # entidades JPA, Spring Data repos, mappers, adapters dos ports
└── config/                       # AppProperties (@ConfigurationProperties), ClockConfig, RestClientConfig, SchedulingConfig
```

### Regras de dependência (verificadas por ArchUnit)
- `domain` não depende de nada fora de `java.*`.
- `application` depende só de `domain`, dos próprios `port`s e de `org.springframework.transaction`/`stereotype` (permitido para `@Transactional`/`@Service`).
- `adapter.*` dependem de `application.port` e `domain`; nunca entre si (`adapter.in` ↛ `adapter.out`).
- Controllers não acessam repositories diretamente.

## Central mock

```
br.com.centralconvenios.mock
├── api/              # controllers: AutorizacaoController, AgendaController, OperacaoController, ConvenioController, AdminController
├── security/         # HmacSigner, HmacVerificationFilter (requisição), HmacResponseSigningAdvice (resposta)
├── simulation/       # SimulacaoProperties, SimulacaoService (sorteio de falhas), CenarioDeterministico
├── store/            # repositórios em memória (ConcurrentHashMap) — autorizações, agendas, operações, idempotência
├── agenda/           # AgendaGenerator (determinístico por seed)
└── worker/           # FinalizadorOperacoesJob (@Scheduled 500 ms)
```
Estado em memória (trade-off aceito: o mock reinicia limpo; ver ADR-0003).

## Frontend

```
frontend/src
├── api/              # client.ts (fetch wrapper: correlationId, ProblemDetail), autorizacoes.ts, agenda.ts, operacoes.ts, carteira.ts
├── hooks/            # useAgenda, useCriarOperacao, useOperacao (polling), useOperacoes ...
├── pages/            # BeneficiarioPage, AgendaPage, NovaOperacaoPage, OperacaoDetalhePage, PainelAuditoriaPage, CarteiraPage
├── components/       # StatusBadge, OperacaoStepper, EventTimeline, ParcelasTable, ContaRecebimentoForm, ErrorAlert, ui/ (shadcn)
├── lib/              # formatters (moeda, data), statusMapping, errorMessages, idempotency
└── test/             # setup, msw handlers
```

## Bibliotecas (aprovadas — qualquer outra exige pergunta)

### Backend
| Lib | Justificativa |
|---|---|
| spring-boot-starter-web / validation / data-jpa / actuator | Base REST, Bean Validation, persistência, health |
| Spring `RestClient` (JDK HttpClient) | Cliente HTTP síncrono moderno com timeouts explícitos; sem WebFlux |
| postgresql + flyway-core + flyway-database-postgresql | Banco e migrations versionadas (inclui trigger append-only) |
| springdoc-openapi-starter-webmvc-ui | Swagger UI para a apresentação e para o frontend |
| **Teste:** spring-boot-starter-test, testcontainers (postgresql, junit-jupiter) | Postgres real nos testes (SKIP LOCKED, trigger, unique index parcial) |
| **Teste:** org.wiremock:wiremock-standalone | Simular Central com falhas, delays e respostas assinadas |
| **Teste:** awaitility | Asserções assíncronas sem sleep |
| **Teste:** archunit-junit5 | Garantir as regras da arquitetura hexagonal |

### Central mock
spring-boot-starter-web, validation, actuator. Teste: spring-boot-starter-test.

### Frontend
| Lib | Justificativa |
|---|---|
| react, react-dom, react-router | SPA e rotas |
| @tanstack/react-query | Estado de servidor, cache, polling com `refetchInterval` condicional |
| react-hook-form + zod + @hookform/resolvers | Formulários tipados e validados |
| tailwindcss + shadcn/ui (radix) | UI limpa e acessível com pouco código |
| sonner | Toasts para erros/sucesso |
| date-fns | Formatação de datas pt-BR |
| lucide-react | Ícones (padrão shadcn) |
| **Teste:** vitest, @testing-library/react, @testing-library/user-event, msw, jsdom | Testes de componente com API mockada |

## Versões
Java 21 (LTS) · Spring Boot 3.5.x (última da linha 3) · Node 22 LTS · React 19 · Vite (estável atual) · Postgres 16.
Spring Boot 3.5 foi escolhido pela maturidade do ecossistema. A migração para 4.x fica listada nas evoluções (ADR-0010).

## Configuração (backend `application.yml` — chaves principais)

```yaml
app:
  credor-cessionario: "NOVA-CREDORA-SA"
  central:
    base-url: ${CENTRAL_BASE_URL:http://localhost:8081}
    key-id: ${CENTRAL_KEY_ID:plataforma-portabilidade}
    hmac-secret: ${CENTRAL_HMAC_SECRET:local-dev-secret-change-me}
    connect-timeout: 2s
    read-timeout: 3s
    clock-skew-tolerance: 300s
  envio:
    base-delay: 1s
    max-delay: 30s
    max-tentativas: 6
  consulta:
    base-delay: 2s
    max-delay: 30s
    max-tentativas: 30
    prazo-maximo: 10m
  workers:
    poll-interval: 1s
    batch-size: 20
```
