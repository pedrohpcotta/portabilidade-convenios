# Log de decisões (humano ↔ IA)

Formato: data · decisão · opções consideradas · motivo · impacto nas specs.

---

### 2026-12-03 — Análise do desafio e formato de trabalho
- **Contexto:** o desafio (PDF) foi lido e analisado com o Claude (chat). A IA levantou os pontos de maior peso na avaliação: idempotência, HMAC, assíncrono com backoff, trilha imutável, tratamento de falhas, testes e documentação do uso de IA.
- **Decisão:** trabalhar em Spec-Driven Development, com o Claude Code executando fases a partir de specs revisadas.
- **Formato escolhido:** `CLAUDE.md` + `specs/` (requisitos EARS, design, contratos) + ADRs + `tasks.md` faseado com checkpoints.
- **Opções descartadas:** GitHub Spec Kit (mais cerimônia para um desafio de prazo curto); documento único (pior para dar contexto focado por fase).

### 2026-12-03 — Stack do backend
- **Decisão:** Java 21 + Spring Boot 3.5 + Postgres 16 (Flyway, Testcontainers).
- **Opções:** H2 (zero infra, mas sem trigger plpgsql, índice parcial e `SKIP LOCKED` fiel); Java 17.
- **Motivo:** as garantias de idempotência e auditoria dependem do banco; testar contra o banco real prova as garantias.

### 2026-12-03 — Simulação da Central
- **Decisão:** serviço Spring separado (`central-mock`, porta 8081).
- **Opções:** endpoints no próprio backend; WireMock standalone.
- **Motivo:** integração HTTP real com HMAC nos dois sentidos, comportamento com estado e demo controlável (taxas + prefixos). O WireMock segue nos testes de integração do backend.

### 2026-12-03 — Stack do frontend
- **Decisão:** Vite + React + TypeScript + TanStack Query + shadcn/ui.
- **Opções:** MUI; Axios puro + CSS simples.
- **Motivo:** o TanStack Query resolve polling condicional, cache e retry de mutation; o shadcn entrega UI de qualidade rápido.

### 2026-12-03 — Decisões de design propostas pela IA e aceitas pelo humano
- Estados internos extras além dos 3 do desafio (`SOLICITADA`, `CONCLUIDA`, `FALHA_ENVIO`, `EXPIRADA`), exibidos agrupados em Pendente/Confirmada/Rejeitada/Falha.
- `Idempotency-Key` da Central = `operacao.id` (reenvio manual seguro).
- Rejeição síncrona (422 no envio) tratada como `REJEITADA`; 400/401 como `FALHA_ENVIO`.
- Cenários determinísticos por prefixo de `beneficiarioId` no mock, para demo e testes.
- "Atualização da conta de recebimento" modelada como inclusão na **carteira** do cessionário + transição `CONFIRMADA → CONCLUIDA`; o mock reflete as parcelas como `PORTADA`.

---
<!-- Novas decisões abaixo. Toda mudança de contrato/spec feita durante a implementação DEVE ser registrada aqui. -->
