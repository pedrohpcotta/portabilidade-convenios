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

### Fase 1 — Central mock · 2026-12-03
**Tasks concluídas:** plano (plan mode, aprovado com D8–D14) + commit de docs + T1.1 a T1.8 + `scripts/central-demo.sh`.
**Testes:** 114 novos no central-mock, 115 no módulo, todos verdes. `./mvnw -B -ntp verify` na raiz: backend 1/1 e
central-mock 115/115, BUILD SUCCESS.

**TDD — testes escritos antes e vistos falhando (pedido explícito do humano):**
| Task | Ponto | Vermelho mostrado |
|---|---|---|
| T1.1 | HMAC (`HmacSignerTest`, vetores gerados com openssl) | 19/19 falhando contra o esqueleto que lançava `UnsupportedOperationException` |
| T1.2 | Filtros HMAC (`HmacFiltersTest`) | 10/10 falhando (+2 testes pela rede real com `RANDOM_PORT`) |
| T1.5 | Idempotência e campo `assinatura` (M-02, M-06) | 12/12 falhando |
| T1.6 | Ciclo assíncrono (M-03) | 6/6 falhando: 2 por rota inexistente e 4 por `atualizar` não implementado |
| T1.7 | Sorteio de falhas e cenários (M-04) | 42 de 46 falhando. Os 4 que já passavam cobriam comportamento existente (decisão por taxa, sem falha, `/convenios`) |

T1.3, T1.4 e T1.8 não são pontos de TDD obrigatório pelo CLAUDE.md §5; testes e código entraram juntos.

**Desenho que atende aos pedidos do humano:**
- `ContentCachingResponseWrapper` no filtro mais externo assina **toda** resposta: erros do advice, o 401 do D5 (com `""`),
  `/admin` e `/actuator`.
- `RandomGenerator` e `Clock` injetados no `SimulacaoService`, `Clock` no `FinalizadorOperacoesJob`. Nos testes:
  `RandomFixo` (sorteio programado), `MutableClock` (tempo avançado à mão) e `PausadorDeTeste` (registra a pausa sem
  dormir). Nenhum `Thread.sleep` em teste: o job real roda e o teste espera com Awaitility.
- `simulacao.habilitada=false` no perfil `test`. Só `SimulacaoServiceTest` e `FalhasAleatoriasTest`, cujo objeto **é** a
  falha, ligam a simulação.

**Problemas/erros da IA e correções:**
- **Bug real achado pelos testes de borda (T1.7):** as faixas de falha eram acumuladas em `double`, e
  `0.10 + 0.05 = 0.15000000000000002` fazia o sorteio 0.15 cair em TIMEOUT, e não em TIMEOUT_APOS_PROCESSAR. Passou para
  `BigDecimal`. A mesma armadilha existia na validação "soma das taxas ≤ 1" do `SimulacaoProperties` e foi corrigida junto
  (coberta no `AdminControllerTest` com soma exatamente 1.0).
- T1.6: o primeiro "vermelho" não era legítimo. A config de teste declarava dois beans `@Primary` do tipo `Clock`
  (`MutableClock` já é um `Clock`), e o contexto nem subia. A IA olhou a causa raiz antes de seguir, corrigiu para um único
  bean e só então mostrou o vermelho certo.
- `MockMvcRequestBuilders.request(String, String)` não existe → `HttpMethod.valueOf`. `@ExceptionHandler(ErrorResponse.class)`
  não compila (é interface fora da hierarquia de `Throwable`) → `instanceof` no handler genérico. Um cast inválido no
  `AgendaControllerTest` foi trocado por uma checagem de ids.
- Helper de teste `enviar2` renomeado para `enviarComOutroBeneficiario` antes do commit.

**Decisões tomadas durante a fase:** D8–D14 (aprovadas com o plano) e as interpretações I1–I6 (`decisions-log.md`), que
**aguardam confirmação** neste checkpoint.

**Demonstração (Checkpoint 1):** `./mvnw -pl central-mock spring-boot:run` e depois `scripts/central-demo.sh`. O script faz
reset/PUT no admin → convênios → 2 autorizações → agenda → operação + replay (mesmo protocolo, `Idempotent-Replayed: true`)
→ polling com `Retry-After` até CONFIRMADA → parcelas PORTADA com o cessionário → cenário `REJ` até REJEITADA com as parcelas
ABERTA de novo → requisição adulterada → 401. A assinatura de **toda** resposta é verificada com openssl. Teste negativo:
com `CENTRAL_HMAC_SECRET=errado`, o script aborta na primeira resposta.

**Revisão independente:** não houve nesta fase. Todo o código foi escrito e revisado pela mesma sessão de IA.

**CI:** verde no push da fase, https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47234847398
(jobs Java e Frontend).

**Feedback do humano no checkpoint:** Aprovado, com um ajuste.
- Interpretações I1, I2, I4, I5 e I6 aprovadas.
- **I3 alterada:** a falha "assinatura errada" no POST de operação passa a processar normalmente (grava a operação e o
  vínculo da `Idempotency-Key`) e só corrompe a assinatura da resposta; o retry recebe o protocolo verdadeiro com
  `Idempotent-Replayed: true`. Teste
  `FalhasAleatoriasTest.respostaComAssinaturaErradaNoEnvioProcessaEORetryRecebeOProtocoloVerdadeiro` escrito antes e visto
  falhando (`Optional` vazio: a operação não era gravada); depois, a mudança. Spec 04 e decisions-log atualizados.
  central-mock: 116/116.
- **Revisão independente:** o modelo de feedback previa colar os achados de uma revisão independente, mas nenhum achado foi
  colado (o placeholder veio vazio). Nada a corrigir nem dívida registrada nesta rodada.
- **Segurança:** o humano revogou o token GitHub que tinha sido colado no chat na Fase 0. Daqui em diante, autenticação
  só via `gh auth login`, nunca token no chat. A regra foi adicionada ao CLAUDE.md §6.

**Pendências para a próxima fase:** Fase 2 (backend: domínio e persistência), começando em plan mode.
