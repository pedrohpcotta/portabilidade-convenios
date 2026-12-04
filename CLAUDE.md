# CLAUDE.md — Plataforma de Portabilidade de Convênios

Você (Claude Code) é o agente de implementação deste projeto. Este arquivo define **como** trabalhar.
O **quê** construir está em `specs/`. Leia este arquivo inteiro antes de qualquer ação.

## 1. Fonte da verdade (ordem de precedência)

1. `specs/01-requirements.md` — requisitos (RF/RNF) com IDs. Nada é implementado sem um requisito.
2. `specs/02-architecture.md` … `specs/08-testing.md` — design detalhado.
3. `docs/adr/` — decisões arquiteturais já tomadas. **Não reabra uma ADR sem pedir ao humano.**
4. `specs/tasks.md` — plano de execução faseado. Você executa a partir daqui.
5. Este arquivo — convenções e regras de trabalho.

Se encontrar conflito entre specs, ou uma lacuna que exija decisão de design: **pare e pergunte**.
Não invente comportamento. Registre a resposta em `docs/ai-usage/decisions-log.md`.

## 2. Visão em uma frase

Monorepo com 3 aplicações: `backend/` (Java 21 + Spring Boot 3.5 + Postgres) que orquestra a portabilidade,
`central-mock/` (Spring Boot, serviço separado) que simula a Central de Convênios com latência e falhas,
e `frontend/` (React + Vite + TypeScript + TanStack Query + shadcn/ui).

## 3. Estrutura do repositório

Raiz do repositório: `/Users/pedrocotta/Documents/projetos/teste_cielo` (crie tudo direto nela, sem subpasta extra).

```
teste_cielo/
├── CLAUDE.md
├── README.md                  # criado na Fase 8
├── pom.xml                    # agregador Maven (sem código compartilhado)
├── docker-compose.yml
├── backend/                   # porta 8080 — br.com.portabilidade
├── central-mock/              # porta 8081 — br.com.centralconvenios.mock
├── frontend/                  # porta 5173 (dev) / 3000 (docker)
├── specs/                     # SDD — fonte da verdade
└── docs/
    ├── adr/                   # Architecture Decision Records
    └── ai-usage/              # harness de IA: prompts, decisões, log de sessões
```

## 4. Comandos

```bash
# infraestrutura
docker compose up -d postgres

# central mock
./mvnw -pl central-mock spring-boot:run
./mvnw -pl central-mock test

# backend
./mvnw -pl backend spring-boot:run
./mvnw -pl backend test              # unit + integração (Testcontainers — exige Docker)
./mvnw -pl backend verify            # inclui ArchUnit

# frontend
cd frontend && npm install && npm run dev
npm run test        # vitest
npm run lint && npm run typecheck

# tudo
docker compose up --build
```

## 5. Fluxo de trabalho obrigatório

1. Abra `specs/tasks.md`, pegue a **primeira task não marcada** da fase atual.
2. Releia os requisitos referenciados (ex.: `RF-04`, `RNF-02`) e a seção de design citada.
3. Escreva/ajuste os **testes primeiro** quando a task for de regra de negócio, idempotência,
   integração ou máquina de estados (TDD nesses pontos é exigência, não sugestão).
4. Implemente o mínimo para passar.
5. Rode os testes do módulo afetado. **Só marque `[x]` com testes verdes.**
6. Commit por task: Conventional Commits, referenciando a task (`feat(backend): T4.3 idempotência na criação de operação`).
7. Ao fim de cada **fase**: rode a suíte completa, atualize `docs/ai-usage/session-log.md`
   (o que foi feito, o que a IA errou e foi corrigido, decisões novas) e **pare para revisão humana**.

## 6. Regras invioláveis

- **Nunca** enfraqueça, desabilite ou apague um teste para fazê-lo passar. Se o teste estiver errado, pergunte.
- **Nunca** altere contratos (`specs/04-central-contract.md`, `specs/05-backend-api.md`) sem atualizar a spec
  e registrar em `decisions-log.md` no mesmo commit.
- **Nunca** faça UPDATE/DELETE em `operacao_evento`. A trilha é append-only (RNF-05).
- **Nunca** chame a Central sem assinatura HMAC nem aceite resposta sem verificar a assinatura (RNF-01).
- **Nunca** use `Thread.sleep` em testes — use Awaitility e `Clock` injetado.
- **Nunca** coloque segredos no código. Use variáveis de ambiente com default só para o perfil `local`.
- **Nunca** pule uma fase nem implemente "extras" (Fase 9) antes das Fases 0–8 estarem completas.
- **Nunca** peça nem aceite token/credencial colado no chat. Autenticação no GitHub só via `gh auth login`
  (fluxo interativo feito pelo humano). Se um segredo aparecer na conversa, recomende revogá-lo na hora.

## 7. Convenções de código

### Linguagem
- **Domínio em português** (alinhado ao negócio e ao desafio): `Operacao`, `Parcela`, `Autorizacao`, `StatusOperacao`.
- **Termos técnicos em inglês**: `Controller`, `Repository`, `Client`, `Config`, `Mapper`, `Worker`.
- Mensagens de log em inglês ou português — escolha português e mantenha.

### Java (backend e central-mock)
- Java 21. Use `record` para DTOs e value objects. **Sem Lombok.**
- Arquitetura hexagonal no backend (ver `specs/02-architecture.md`). Regras checadas por ArchUnit.
- `domain` é Java puro: sem Spring, sem JPA, sem Jackson.
- Injeção por construtor. Sem `@Autowired` em campo.
- Datas: `java.time` e sempre via `Clock` injetado (testabilidade). Datas de negócio (`LocalDate`, "hoje") em
  `America/Sao_Paulo` (`app.zone`); `Instant` persistido e trafegado em UTC (ISO-8601 com `Z`).
- Dinheiro: `BigDecimal` com escala 2. Nunca `double`.
- Erros HTTP: `ProblemDetail` (RFC 9457) com propriedade `code` (ver `specs/05-backend-api.md` §Erros).
- Logs estruturados com `correlationId` no MDC. Nunca logue dados bancários completos (mascarar conta).

### TypeScript (frontend)
- `strict: true`. Sem `any`.
- Chamadas HTTP só em `src/api/`. Componentes não chamam `fetch` diretamente.
- Estado de servidor via TanStack Query. Sem Redux.
- Formulários: react-hook-form + zod.
- Componentes UI: shadcn/ui. Toasts: sonner.

### Testes
- Nome de teste descreve comportamento: `deveRetornarOperacaoExistenteQuandoIdempotencyKeyRepetida()`.
- Testes de integração do backend: `@SpringBootTest` + Testcontainers (Postgres) + WireMock (Central).
- Cada requisito crítico tem ao menos um teste rastreável (matriz em `specs/08-testing.md`).

## 8. Quando parar e perguntar

- Requisito ambíguo ou conflitante.
- Necessidade de nova dependência não listada em `specs/02-architecture.md` §Bibliotecas.
- Teste que parece especificar comportamento errado.
- Qualquer mudança em ADR, contrato ou máquina de estados.
- Ao final de cada fase (checkpoint de revisão humana).
