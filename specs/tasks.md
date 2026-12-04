# Plano de Execução (tasks)

Regras: execute em ordem, marque `[x]` só com testes verdes, um commit por task, e **pare no checkpoint de cada fase**
para revisão humana (ver `CLAUDE.md` §5). Entre parênteses estão os requisitos, specs e testes de referência.

---

## Fase 0 — Bootstrap do monorepo
- [x] T0.1 `git init`, `.gitignore` (Java, Node, IDE), `.editorconfig`, `.java-version` + `.sdkmanrc` (21), `.nvmrc` (22), `pom.xml` agregador com módulos `backend` e `central-mock`, Maven Wrapper.
- [x] T0.2 Gerar `backend` (Spring Boot 3.5, Java 21: web, validation, data-jpa, actuator, flyway, postgresql, springdoc; test: testcontainers, wiremock, awaitility, archunit). Pacotes vazios conforme `02-architecture.md`.
- [x] T0.3 Gerar `central-mock` (web, validation, actuator). Porta 8081.
- [x] T0.4 Gerar `frontend` com Vite (react-ts), Tailwind, shadcn/ui init, TanStack Query, React Router, rhf+zod, sonner, Vitest+RTL+MSW. Scripts `dev`, `build`, `test`, `lint`, `typecheck`.
- [x] T0.5 `docker-compose.yml` com `postgres:16` (db `portabilidade`, usuário/senha via env) — os demais serviços entram na Fase 8.
- [x] T0.6 GitHub Actions `ci.yml`: job Java (`./mvnw verify`, com Docker disponível para Testcontainers) e job Node (`npm ci && npm run lint && npm run typecheck && npm test`).
- [x] T0.7 Acrescentar a entrada "Fase 0 — Bootstrap" em `docs/ai-usage/session-log.md` (o arquivo já existe; não recriar).

**✅ Checkpoint 0:** `./mvnw verify` e `npm test` passam (com testes de contexto vazios). Parar para revisão.

---

## Fase 1 — Central mock (`04-central-contract.md`)
- [x] T1.1 `HmacSigner` (sign/verify de requisição e resposta, tempo constante, tolerância de clock) + testes (M-01 parcial).
- [x] T1.2 `HmacVerificationFilter` (rejeita 401; ignora `/admin/**` e `/actuator/**`) e assinatura de todas as respostas (filtro com `ContentCachingResponseWrapper`). Teste M-01.
- [x] T1.3 Stores em memória + `GET /convenios` + `POST /autorizacoes` idempotente.
- [x] T1.4 `AgendaGenerator` determinístico + `GET /beneficiarios/{id}/agenda` (403 sem autorização). Teste M-05.
- [x] T1.5 `POST /operacoes-portabilidade`: validações, `assinatura` do corpo, idempotência por chave + hash, 202 + protocolo, parcelas → EM_PORTABILIDADE. Testes M-02, M-06.
- [x] T1.6 `GET /operacoes-portabilidade/{protocolo}` (204 + Retry-After / 200) + `FinalizadorOperacoesJob`. Teste M-03.
- [x] T1.7 `SimulacaoService` (taxas aleatórias com `RandomGenerator` injetável) + cenários determinísticos por prefixo. Teste M-04.
- [x] T1.8 `AdminController` (GET/PUT/reset da simulação).

**✅ Checkpoint 1:** `./mvnw -pl central-mock test` verde; demonstrar com curl (script `scripts/central-demo.sh` que assina via openssl). Parar.

---

## Fase 2 — Backend: domínio e persistência (`03-domain-model.md`)
- [x] T2.1 Testes U-01, U-02, U-03 (vermelhos) → `StatusOperacao`, `Operacao`, `EventoOperacao`, `TipoEvento`, `OrigemEvento`, `TransicaoInvalidaException`.
- [x] T2.2 `ContaRecebimento` (validação + máscara), `Elegibilidade` (U-08), `BackoffPolicy` (U-04), `RequestHash` (U-05).
- [x] T2.3 Flyway V1–V4 exatamente como na spec (inclui o trigger e o índice único parcial).
- [x] T2.4 Entidades JPA + Spring Data + adapters dos ports + mappers domínio↔JPA. `OperacaoEventoEntity` `@Immutable`, sem setters.
- [x] T2.5 Query `findVencidasForUpdateSkipLocked(status, agora, limite)` (native) + `findByIdForUpdate`.
- [x] T2.6 Testes I-22 e I-23 (base) com Testcontainers. `ArchitectureTest` (A-01).

**✅ Checkpoint 2:** testes unitários + persistência + ArchUnit verdes. Parar.

---

## Fase 3 — Backend: cliente da Central (`06-integration-resilience.md` §4)
- [x] T3.1 `AppProperties` + `RestClientConfig` (JDK client, timeouts).
- [x] T3.2 `HmacSigner` do backend (cópia independente, com testes U-06) + interceptor de assinatura e correlationId.
- [x] T3.3 Hierarquia sealed `CentralIntegracaoException` + `CentralErrorMapper` (U-07).
- [x] T3.4 `CentralConveniosHttpClient implements CentralConveniosPort`: convenios, autorização, agenda, envio (com Idempotency-Key), status (204/Retry-After). Verificação da assinatura da resposta antes de desserializar.
- [x] T3.5 `CentralStub` de teste (WireMock com assinatura dinâmica) + testes de contrato do client para cada endpoint e cada falha.

**✅ Checkpoint 3:** client testado contra o WireMock em todos os cenários da tabela de erros. Parar.

---

## Fase 4 — Backend: casos de uso síncronos e API (`05-backend-api.md`)
- [x] T4.1 `CorrelationIdFilter` (MDC + header de resposta) + `GlobalExceptionHandler` (ProblemDetail + `ErrorCode`).
- [x] T4.2 `RegistrarAutorizacaoUseCase` + `POST/GET /autorizacoes` + `GET /convenios` (cache). Teste I-14.
- [x] T4.3 `ConsultarAgendaUseCase` (elegibilidade combinando agenda + reservas locais) + endpoint. Testes I-07..I-10.
- [x] T4.4 Testes I-01..I-04 (vermelhos) → `IniciarPortabilidadeUseCase` + `POST /operacoes` (idempotência pelo banco, tratamento da constraint por nome).
- [x] T4.5 `ConsultarOperacoesUseCase` + `GET /operacoes` (filtros, paginação), `GET /operacoes/{id}`, `/eventos`, `GET /carteira`. `statusExibicao`, `terminal`, `acoesDisponiveis`.
- [x] T4.6 CORS + springdoc.

**✅ Checkpoint 4:** API síncrona completa e testada; Swagger navegável. Parar.

---

## Fase 5 — Backend: assíncrono (`06-integration-resilience.md` §2–3)
- [x] T5.1 `EnviarOperacaoUseCase` + `EnvioOperacaoWorker` + disparo after-commit. Testes I-05, I-11, I-12, I-13.
- [x] T5.2 `ConsultarStatusOperacaoUseCase` + `ConcluirOperacaoUseCase` + `ConsultaStatusWorker`. Testes I-16, I-17, I-18.
- [x] T5.3 Expiração + `ReconsultarOperacaoUseCase` + `ReenviarOperacaoUseCase` + endpoints. Testes I-06, I-19, I-20.
- [x] T5.4 Concorrência entre workers. Teste I-21. Invariante I-23 nos cenários finais.
- [x] T5.5 Teste manual de integração real: subir o mock + backend, rodar o fluxo com os prefixos REJ/INDISP/TIMEOUT/LENTO e registrar o resultado no session-log.

**✅ Checkpoint 5:** backend completo, suíte inteira verde. Parar.

---

## Fase 6 — Frontend: base, opt-in e agenda (`07-frontend.md`)
- [x] T6.1 `api/client.ts` (ApiError, correlationId), tipos TS gerados do OpenAPI (`gen:api`, D52), `lib/errorMessages.ts`, `lib/statusMapping.ts`, formatters.
- [x] T6.2 Layout, rotas, QueryClient (política de retry), Toaster, ErrorBoundary.
- [x] T6.3 Tela Beneficiário/Opt-in com Dialog de consentimento.
- [x] T6.4 Tela Agenda com seleção e rodapé de total. Testes F-01, F-06.

**✅ Checkpoint 6:** opt-in e agenda funcionando contra o backend real. Parar.

---

## Fase 7 — Frontend: operação, acompanhamento e auditoria
- [x] T7.1 Nova operação: ContaRecebimentoForm (F-07), idempotency key em `useRef`, mutation com retry e a mesma chave. Testes F-02, F-03.
- [x] T7.2 Detalhe: polling condicional, StatusBadge, OperacaoStepper, alertas, ações Reenviar/Reconsultar. Testes F-04, F-05.
- [x] T7.3 EventTimeline com detalhe expansível.
- [x] T7.4 Painel de auditoria (filtros, paginação, polling 5 s) + Carteira.

**✅ Checkpoint 7:** todos os fluxos navegáveis; testes F-* verdes. Parar.

---

## Fase 8 — Empacotamento e documentação
- [x] T8.0 Ajustes do Checkpoint 7: `GET /configuracao` (D68, substitui a D66), "Beneficiário atual" no detalhe (D69), spec 07 com a regra da D67.
- [x] T8.1 Dockerfiles multi-stage (backend, central-mock, frontend com nginx) + `docker-compose.yml` completo com healthchecks e `depends_on: condition: service_healthy`.
- [x] T8.2 `scripts/smoke.sh`: fluxo feliz + REJ contra o compose (curl + jq), terminando em CONCLUIDA/REJEITADA.
- [x] T8.3 `README.md` com: execução (compose e local, módulo a módulo; os testes do backend exigem Docker por causa do Testcontainers), arquitetura (diagrama), decisões (links das ADRs), bibliotecas e justificativas, simulação da Central (taxas, prefixos, admin), trade-offs, o que faria com mais tempo, roteiro de demo e uso de IA (link para `docs/ai-usage/`).
- [x] T8.4 Revisar `docs/ai-usage/` (session-log completo, decisions-log, métricas: nº de testes, cobertura se houver).
- [x] T8.5 Rodar tudo do zero num clone limpo seguindo só o README.

**✅ Checkpoint 8 (entrega):** `docker compose up --build` + `scripts/smoke.sh` verdes num clone limpo.

---

## Fase 9 — Extras (só depois do Checkpoint 8, e com aprovação)
- [ ] T9.1 Circuit breaker (Resilience4j) no client da Central, integrado ao reagendamento.
- [ ] T9.2 SSE `/operacoes/{id}/stream` substituindo o polling na tela de detalhe.
- [ ] T9.3 Playwright E2E do fluxo feliz e de uma rejeição.
- [ ] T9.4 Página "Simulação" no frontend para alterar as taxas do mock ao vivo durante a apresentação.
- [ ] T9.5 Cobertura com JaCoCo + badge no README.
