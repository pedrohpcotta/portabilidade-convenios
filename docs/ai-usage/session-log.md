# Session log — Claude Code

Uma entrada por fase. Preenchida pelo Claude Code ao fim de cada fase e revisada pelo humano no checkpoint.

## Modelo de entrada

```
### Fase N — <nome> · <data>
**Tasks concluídas:** T.N.1, T.N.2 ...
**Testes:** X novos, Y total, todos verdes (comando usado: ...)
**Decisões tomadas durante a fase:** (se houver → também em decisions-log.md)
**Problemas/erros da IA e correções:** (ex.: "gerou teste com Thread.sleep; trocado por Awaitility")
**Feedback do humano no checkpoint:** (aprovado / ajustes pedidos)
**Pendências para a próxima fase:**
```

---

### Fase 0 — Especificação · 2026-12-03
**Feito no Claude (chat), antes de qualquer código:** análise do PDF, 4 decisões humanas, geração de `CLAUDE.md`,
9 specs, 10 ADRs e o plano de 10 fases (0–9) com checkpoints.
**Próximo passo:** Claude Code executa a Fase 0 (bootstrap) a partir de `docs/ai-usage/prompts.md` → Prompt 0.

### Fase 0 — Bootstrap · 2026-12-03
**Tasks concluídas:** revisão de kickoff (2 commits de docs) + T0.1 a T0.7.
**Testes:** 3 novos, 3 no total, todos verdes:
- `./mvnw -B -ntp verify` → backend 1/1 (contexto contra Postgres 16 real via Testcontainers + `@ServiceConnection`),
  central-mock 1/1 (contexto). BUILD SUCCESS.
- `cd frontend && npm test` → 1/1 (renderização do `App`). `npm run lint`, `npm run typecheck` e `npm run build` limpos.

**Como a sessão correu:**
1. **Kickoff sem código:** a IA leu CLAUDE.md, as 9 specs e as 10 ADRs e levantou 7 ambiguidades/conflitos e os riscos de
   ambiente. O humano recusou "padrões provisórios" e pediu que tudo fosse resolvido nas specs antes do código (D1–D7 em
   `decisions-log.md`, commit `docs: resolve ambiguidades levantadas na revisão de kickoff`).
2. **A IA corrigiu uma instrução do humano:** o texto original do D6 colocava REENVIO/RECONSULTA entre os eventos sem
   transição. Isso deixaria `FALHA_ENVIO → SOLICITADA` e `EXPIRADA → PENDENTE` sem evento (viola RNF-05/I-23). A IA
   parou e perguntou; o humano escolheu manter a spec (opção A).
3. **Refinamento pedido pelo humano:** os limites de consulta passados ao domínio foram agrupados no value object
   `LimitesConsulta` (D2).
4. **Bootstrap:** os POMs foram escritos à mão (sem Spring Initializr). Spring Boot 3.5.16, springdoc 2.8.17, WireMock
   3.13.2, ArchUnit 1.5.1, Maven Wrapper 3.9.16. O frontend foi gerado com create-vite 9.4: Vite 8, React 19.3,
   Tailwind 4.3, shadcn 4.24 (radix-nova), Vitest 5.

**Decisões tomadas durante a fase** (também em `decisions-log.md`):
- O template do Vite agora usa oxlint + TypeScript 7, e o typescript-eslint não suporta TS 7. A IA parou e perguntou; o
  humano escolheu ESLint 10 + typescript-eslint com TypeScript fixado em ~6.0 (lista aprovada).
- O `shadcn init` instalou `cn` (substituto oficial de clsx + tailwind-merge), `radix-ui` e a fonte Geist. A IA verificou
  a origem (repositório shadcn-ui, sem scripts de instalação) e corrigiu a lista em `02-architecture.md`.
- Config do backend: defaults de desenvolvimento só no perfil `local`, que é o perfil padrão (`spring.profiles.default`).
  O perfil base exige as variáveis de ambiente (CLAUDE.md §6).

**Problemas/erros da IA e correções:**
- Script de criação de pacotes usou array associativo de bash num shell zsh e falhou → refeito com `bash` explícito.
- Script que editava `tsconfig*.json` como JSON estrito falhou (os arquivos são JSONC, com comentários) → reescritos à mão.
- Nota sobre parâmetros de `registrarConsultaPendente` ficou no meio da lista de métodos em `03` → movida antes do commit.
- Os commits foram feitos sem `[x]` na T0.1 → corrigido com amend local (nada tinha sido publicado); as tasks seguintes já
  marcam `[x]` no próprio commit.

**Observações de ambiente:**
- O daemon do Docker estava parado; foi iniciado para o Testcontainers.
- A porta 5432 local está ocupada por um container de outro projeto. O compose foi validado com `POSTGRES_PORT=5433`
  (backend no perfil `local` respondeu `/actuator/health` UP). Quem tiver a 5432 livre usa o padrão.
- Avisos não bloqueantes nos testes Java com JDK 25: o Mockito se anexa dinamicamente como agente. Isso não acontece no CI (JDK 21).

**Feedback do humano no checkpoint:** Aprovado. Ajustes pedidos: (1) porta do Postgres parametrizada ponta a ponta;
(2) CI validado no GitHub antes da Fase 1. (Sem revisão independente nesta fase.)
**Ajustes pós-checkpoint (pedidos pelo humano):**
- `fix: T0.5 porta do Postgres parametrizada`: o backend lê as mesmas variáveis `POSTGRES_*` do compose e do
  `.env.example`; validado com `POSTGRES_PORT=5433` no compose e no backend ao mesmo tempo.
- Repositório privado `pedrohpcotta/portabilidade-convenios` criado com `gh`; push da `main` pelo alias SSH pessoal.
  **CI verde na primeira execução** (run 47231265355: job Java 59 s, job frontend ok), sem correções.
- Obs.: o login no `gh` foi feito com um token pessoal que acabou colado no chat. A IA recomendou revogá-lo e gerar outro.

**Pendências para a próxima fase:** Fase 1 (central-mock: HMAC, stores, agenda, operações, simulação, admin).
