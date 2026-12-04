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

### Fase 2 — Backend: domínio e persistência · 2026-12-03
**Tasks concluídas:** ajuste da I3 (pedido no Checkpoint 1) + plano (plan mode, aprovado com D15–D21) + commit de docs +
T2.1 a T2.6.
**Testes:** backend 209 (eram 1), central-mock 116, todos verdes. `./mvnw -B -ntp verify` na raiz: BUILD SUCCESS.
**CI:** verde no push da fase, https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47238334548

**Testes primeiro (domínio e persistência, pedido do humano):**
| Task | Ponto | Vermelho mostrado |
|---|---|---|
| T2.1 | U-01 (49 pares contra a cópia literal da tabela da 03), U-02 (cada evento + 54 combinações inválidas status × ação com estado intacto), U-03, conta | 89 de 90 falhando contra esqueletos. O verde era a contagem dos 49 pares |
| T2.2 | U-04, U-05 (vetor do `shasum`), U-08 (prioridade e "hoje" em SP) | 20 de 21. O verde era a ordem do enum |
| T2.3 | Flyway V1–V4 (versões, tabelas, trigger, índice parcial) | 5/5 |
| T2.4 | Ida e volta domínio↔JPA, lock otimista, `uk_parcela_ativa`, trilha em jsonb, autorização e carteira | 9/9 |
| T2.5 | `SKIP LOCKED` com duas transações reais em threads, coordenadas por `CountDownLatch` | 5/5 |
| T2.6 | A-01, I-22, I-23 base | Sem vermelho genuíno possível: o trigger (T2.3) e os pacotes já existiam. A eficácia foi provada por **mutação** |

**Mutações conferidas (o teste tem que quebrar):**
- sem `skip locked` na query → os 3 testes concorrentes falham por bloqueio;
- `@Embeddable` plantado em `domain` → o A-01 acusa;
- V3 sem o trigger → os 2 testes do I-22 falham.

Além disso, cada regra do ArchUnit roda contra fixtures que violam de propósito e **tem** que acusá-las.

**Decisões tomadas durante a fase:** D15–D21 (`decisions-log.md`), aprovadas com o plano. Na implementação:
- `ContaRecebimento` subiu da T2.2 para a T2.1, porque o evento `OPERACAO_SOLICITADA` precisa da conta mascarada;
- `DadosOperacao` (record do estado completo) serve tanto à reconstituição pelo mapper quanto ao snapshot de "estado
  intacto" nos testes;
- a origem de cada evento ficou no próprio `TipoEvento`;
- o `detalhe` do evento volta do banco em tipos JSON (Instant como texto ISO-8601, decimais `BigDecimal`), e o jsonb
  não preserva a ordem das chaves. Isso está documentado no port.

**Problemas/erros da IA e correções:**
- As fixtures do ArchUnit foram criadas dentro de `br.com.portabilidade`. O entity scan pegou a `@Entity` de propósito
  e o `ddl-auto=validate` derrubou o contexto. Foram movidas para o pacote `arquiteturafixture`, fora da raiz.
  Na mudança, um `git mv -k` em arquivos não versionados não moveu nada, sem dar erro. A IA percebeu pelo `rmdir`
  que falhou e moveu os arquivos de fato.
- `assertThat(tx.execute(...))` não compilava (sobrecarga ambígua com o genérico do `TransactionTemplate`). Trocado por
  variáveis locais tipadas.
- A primeira versão do helper do `SkipLockedTest` esperava 10 s quando a T1 falhava antes de travar. Agora propaga a
  falha da T1 na hora.
- Ao acompanhar o CI, um filtro `-c` com SHA montado errado não achou o run. Localizado pela API.
- O endpoint de jobs do GitHub devolveu 502 intermitente; a conclusão do run (success) foi lida pela API do run.

**Revisão independente:** os achados não foram colados no Checkpoint 1 (o placeholder veio vazio). Nesta fase também
não houve revisão independente.

**Dívida (severidade baixa):**
- Os ports têm só os métodos usados até agora. Consultas de parcelas reservadas e listagens do painel entram nas Fases 3–4.
- Uma violação de `uk_parcela_ativa` sai do adapter como `DataIntegrityViolationException`; a tradução para 409
  `PARCELA_EM_OUTRA_OPERACAO` fica na Fase 4.

**Feedback do humano no checkpoint:** Aprovado.
- **I3, variante do corpo truncado:** mesmo comportamento da assinatura errada. O mock processa normalmente e só a
  resposta vem danificada; o retry recebe o protocolo verdadeiro com `Idempotent-Replayed: true`. O teste antigo
  (`respostaInvalidaComCorpoTruncadoSemProcessar`), que especificava o comportamento revogado, foi **substituído** pelo
  novo por decisão do humano (mudança de spec, não enfraquecimento). O novo foi escrito antes e visto falhando (veio 200 sem
  processar). Spec 04 e decisions-log atualizados. central-mock: 117/117.
- **CI do commit do session-log (`042a7a4`):** conferido a pedido do humano. Verde:
  https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47240270563 (o ajuste da I3, `9c19cd5`, também:
  https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47240928991).
  _Correção:_ a primeira versão desta linha dizia que o push "não disparou nenhum run". Foi **conclusão errada da IA**:
  os runs foram criados com atraso (a API do GitHub estava devolvendo 502), depois que a IA tinha parado de esperar
  (150 s). A IA percebeu isso na Fase 3, ao listar os runs de novo. Lição: "ainda não apareceu" não é "não existe";
  conferir de novo antes de registrar como fato.
- **Revisão independente:** adiada pelo humano para o **fim da Fase 5**, cobrindo o backend inteiro.

**Pendências para a próxima fase:** Fase 3 (cliente da Central), começando em plan mode.

### Fase 3 — Backend: cliente da Central · 2026-12-03
**Tasks concluídas:** itens do Checkpoint 2 (I3 com corpo truncado, CI, revisão adiada) + plano (plan mode, aprovado com
D22–D29) + commit de docs + T3.1, T3.3, T3.2, T3.4 e T3.5, nesta ordem.
**Testes:** backend 358 (eram 225), central-mock 125 (eram 117), todos verdes. `./mvnw -B -ntp clean verify` na raiz:
BUILD SUCCESS.
**CI:** verde no push da fase (`f87e6b9`), https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47242951337 (Java 2m46s, Frontend 17s)

**Testes primeiro (pedido do humano):**
| Task | Ponto | Vermelho mostrado |
|---|---|---|
| T3.1 | Binding e validação de `app.*`, connect/read-timeout | 16/16 (depois de fortalecer os negativos, ver erros) |
| T3.3 | U-07: 52 casos (status, Retry-After, 204, transporte, JSON, campo obrigatório) | 52/52 |
| T3.2 | U-06 (RFC 4231, adulteração, janela, `MessageDigest.isEqual` via ArchUnit), golden vectors, interceptor | 31 de 34. Os verdes eram os 2 testes do **arquivo** de vetores (existência/igualdade), que não dependem do signer |
| T3.4 + T3.5 | Contrato do caminho feliz (9) e de falhas (37) contra o WireMock | 46/46, escritos todos antes do client |

**Pedidos do humano para a fase e onde estão:**
- Golden vectors (D22): `scripts/gerar-hmac-vectors.sh` (openssl + jq, determinístico) grava o mesmo
  `hmac-test-vectors.json` no backend e no central-mock: GET sem corpo, POST com corpo e Idempotency-Key, path com query,
  401 assinada com `""`, 202 amarrada ao POST, 204 sem corpo, campo `assinatura`. O signer do mock passou de primeira
  (8/8), o que valida o gerador contra uma implementação existente. O do backend foi escrito do zero e passou depois.
  `HmacVectorsTest#arquivoEIdenticoAoDoCentralMock` compara os dois arquivos byte a byte.
- Verificação antes de desserializar, amarrada à requisição de origem (D27): o `HmacClientInterceptor` assina e verifica
  com a **mesma** assinatura que acabou de gerar. Testes com resposta assinada para outra requisição, corpo alterado,
  timestamp velho e headers ausentes, inclusive num 422.
- `CentralStub` com `ResponseTransformerV2` global que assina cada resposta com o `HmacSigner` do backend.
- U-07 com todas as linhas pedidas (429 + Retry-After, 418, 204 sem Retry-After, Retry-After inválido, protocolo vazio,
  connection refused), repetidas pela rede em `CentralConveniosHttpClientFalhasTest`.
- Timeouts de verdade: `fixedDelay` de 5 s contra read-timeout de 3 s → `CentralTimeoutException` em 3,01 s (dentro de
  `assertTimeoutPreemptively` de 6 s). Connection refused numa porta fechada: < 1 s.
- Idempotency-Key e X-Correlation-Id: depois de **cada** teste do client, `verify` do WireMock garante que nenhuma
  requisição saiu sem X-Key-Id/X-Timestamp/X-Signature/X-Correlation-Id (nem envio sem Idempotency-Key), e o stub refaz o
  HMAC de cada requisição recebida. O timeout seguido de aceite confere as duas tentativas com a mesma chave.

**Mutações conferidas:** sem a verificação da resposta no interceptor, 6 testes de falha quebram; sem `setReadTimeout`,
os 2 testes de timeout estouram o `assertTimeoutPreemptively`.

**Decisões tomadas durante a fase:** D22–D29 (`decisions-log.md`), aprovadas com o plano. Na implementação:
- **T3.3 antes da T3.2:** o interceptor da T3.2 lança `CentralRespostaInvalidaException`, que nasce na T3.3. Os commits
  seguem essa ordem e a da T3.3 explica o motivo.
- A fábrica estática do client ficou em `RestClientConfig.centralConveniosClient(...)`, não no adapter: a dependência
  vai de `config` para o adapter, nunca ao contrário. Os testes montam exatamente a pilha de produção sem subir o Spring.
- `ClockConfig` (`Clock.system(app.zone)`), já previsto na spec 02, entrou na T3.4 porque o client precisa dele.
- O corpo das requisições é serializado uma única vez em bytes: o que o interceptor assina é exatamente o que vai na rede.

**Problemas/erros da IA e correções:**
- Os testes negativos do `AppProperties` usavam `hasFailed()` e passavam por qualquer motivo (13 de 14 já estavam
  "verdes" contra o esqueleto, que falhava por nem ter `@ConfigurationProperties`). Foram fortalecidos para exigir a falha de validação **daquele** campo; aí os 14 ficaram
  vermelhos pelo motivo certo.
- A suíte do backend quebrou no surefire com `TestcontainersConfiguration 5 (wrong name …)`. Causa: o repositório fica
  em `~/Documents`, sincronizado pelo iCloud, que criou cópias como `Classe 2.class` dentro de `target/` (239 arquivos;
  também há `.git/index 2` e `.git/index 3`). Resolvido com `./mvnw clean`. **Risco para o humano decidir:** manter o
  repositório numa pasta sincronizada pode voltar a corromper `target/` ou `.git/`. Sugestão: mover para fora do
  iCloud.
- A conclusão errada sobre o CI da Fase 2 (corrigida acima).

**Feedback do humano no checkpoint:** Aprovado.
- **Repositório movido para fora do iCloud:** o humano moveu o repositório de `~/Documents/projetos/teste_cielo` para
  `~/dev/teste_cielo` e apagou as cópias `* 2` do `.git` e dos `target/`. Motivo: a sincronização do iCloud criava cópias
  (`Classe 2.class`, `.git/index 2`) que quebravam o surefire e ameaçavam o `.git` (ver o problema relatado acima).
  A IA atualizou as referências ao caminho antigo em `CLAUDE.md` e `docs/ai-usage/prompts.md` e rodou
  `./mvnw clean verify` na nova pasta antes de começar a Fase 4 (decisions-log, "Repositório fora do iCloud").
**Pendências para a próxima fase:** Fase 4 (conforme `specs/tasks.md`).

### Fase 4 — Backend: casos de uso síncronos e API · 2026-12-03
**Tasks concluídas:** passo 0 (caminho novo + `clean verify`, `c3298ae`), plano em plan mode (aprovado com D30–D41; D42
decidida pelo humano na T4.1) e T4.1 a T4.6, um commit por task (`abb055a` … `9b2a10b`).
**Testes:** backend 519 (eram 358), central-mock 125, todos verdes. `./mvnw clean verify` na raiz: BUILD SUCCESS.
**CI:** verde no push da fase (`511a6f6`), https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47256002622

**Pedidos do humano para a fase e onde estão:**
- `POST /operacoes` não chama o envio da Central: reconsulta a agenda (fora de transação), persiste `SOLICITADA` +
  `OPERACAO_SOLICITADA` e chama o `NotificadorOperacaoPort` (o adapter publica `OperacaoSolicitada`; nenhum listener
  ainda). Central fora → 503 e nada criado. `OperacaoCriacaoApiTest` faz `verify(0)` de `POST /operacoes-portabilidade`
  depois de cada teste.
- Corrida (I-03): o adapter identifica a constraint **pelo nome** (D30; V5 nomeia as uniques, D31). A transação da criação
  faz rollback e o use case relê e aplica o replay numa transação **nova** (hash igual: 200 + evento de duplicata nessa
  transação; diferente: 422). `uk_parcela_ativa` → 409. `OperacaoCorridaApiTest`: 10 threads com `CountDownLatch` →
  `count(operacao) == 1`, mesmo id em todas, um 202, `REQUISICAO_DUPLICADA_IGNORADA == número de 200`. O log mostrou os 9
  perdedores passando pela constraint. Para não depender da sorte da corrida, há também variantes determinísticas com
  `@MockitoSpyBean` (chave com hash igual, chave com hash diferente e parcela), que exigem `salvar` chamado 2×.
- I-14 (opt-in com a Central fora não grava nada), I-07..I-10 pela API (status + `code` + `correlationId` no corpo igual
  ao do header).
- Elegibilidade = agenda + reservas locais, com 409 antes de 422 (D3/D33).
- Catálogo: `ErrorCodeCatalogoTest` lê a tabela da spec 05 e exige enum ↔ spec nos dois sentidos, com o status HTTP. O
  `GlobalExceptionHandler` faz `switch` exaustivo sobre a sealed `NegocioException`.
- `GET /operacoes`: filtro com vários status, paginação (20 + 5) e ordem `criadaEm desc` (D38). `statusExibicao`,
  `terminal` e `acoesDisponiveis` vêm só de `StatusOperacao`, com um teste por status.
- Mascaramento: `MascaramentoApiTest` (`OutputCaptureExtension`) cobre criação, replay, consultas, carteira e erros de
  validação da conta; nenhum log nem corpo contém a conta. **Mutação conferida:** com o `toString` da conta expondo o
  número, o teste quebra.
- CORS para 5173 e 3000 (D41), `/v3/api-docs` com todos os paths e `/swagger-ui.html` → UI.

**Verificação manual (jars + Postgres do compose + central-mock, perfil `local`):** convênios → opt-in 201 → agenda
(elegíveis e `EM_PORTABILIDADE` como `STATUS_NAO_ABERTA`) → `POST /operacoes` 202 e o mesmo POST de novo 200 com
`Idempotent-Replayed: true` e o mesmo `Location` → outra chave com as mesmas parcelas 409 → `GET
/operacoes?status=SOLICITADA&status=PENDENTE` → detalhe com `*****-0` e trilha `OPERACAO_SOLICITADA,
REQUISICAO_DUPLICADA_IGNORADA` → Swagger 302 para a UI. Zero ocorrências da conta no log do backend. A porta 5432 estava
ocupada por um container de outro projeto (`poc-titularidade-postgres-1`), que não foi tocado; o Postgres deste projeto
subiu com `POSTGRES_PORT=55432`.

**Decisões tomadas durante a fase:** D30–D42 (`decisions-log.md`). Na implementação:
- **D42 (decisão do humano):** a 06 §4 manda o handler web traduzir as `CentralIntegracaoException`, mas o ArchUnit
  proibia `adapter.in.web → application.port.out`. Exceção estreita só para essa hierarquia, com fixtures que provam que
  a regra continua pegando o resto do port de saída. Spec 02 atualizada.
- Validação manual do corpo no `POST /operacoes` (via `Validator`) para conferir o header antes do corpo (D33);
  `ConstraintViolationException` sai no mesmo formato `VALIDACAO`.
- Logs na camada `application` usam `System.Logger`: o ArchUnit não permite SLF4J ali. O Boot faz a ponte para o SLF4J e o
  `correlationId` do MDC aparece.
- Specs atualizadas nos commits das tasks: 02 (D42), 03 (V5), 05 (D34, D38, D40, D41).

**Problemas/erros da IA e correções:**
- **T4.1 sem vermelho de verdade:** testes e produção foram escritos em sequência antes da primeira execução, então o
  "vermelho" foi só erro de compilação. A partir da T4.2: esqueleto que compila → testes vermelhos pelo motivo certo →
  implementação.
- `AutorizacaoApiTest` passava sozinho e falhava na suíte: o contexto Spring em cache guardava a porta de um WireMock
  já parado. Corrigido com um único `WireMockServer` por JVM, resetado a cada teste.
- SLF4J no use case quebrou o ArchUnit (trocado por `System.Logger`). `PSQLException` não compila (o driver é escopo
  runtime), então a tradução usa só o `getConstraintName` do Hibernate.
- Construtores errados das exceções da Central nos testes; `"x".repeat(65)` dentro de anotação; `assertThat` ambíguo
  com `Optional` vindo de `tx.execute`: todos erros de compilação, corrigidos na hora.
- Na T4.6, o helper `chamar` do `ApiTestBase` fazia parse JSON de qualquer corpo e quebrava com HTML/texto; agora só faz
  parse quando o Content-Type é JSON.
- `AppProperties.cors` ausente fazia a falha apontar para `cors`, não para `cors.allowedOrigins`. Resolvido com
  `@DefaultValue` (o teste não foi afrouxado).

**Feedback do humano no checkpoint:** "Aprovado. Destaques: I-03 com caminho determinístico além da corrida real; teste de
mascaramento validado com mutação. Ponto de atenção registrado pela própria IA: TDD não seguido na T4.1 (vermelho só de
compilação), corrigido a partir da T4.2."
**Pendências para a próxima fase:** Fase 5 (workers de envio e consulta, listener do `OperacaoSolicitada`), conforme
`specs/tasks.md`.

### Fase 5 — Backend: assíncrono · 2026-12-04
**Tasks concluídas:** push + CI da Fase 4, plano em plan mode (aprovado com D43–D51; o humano esclareceu o critério (b)
do caos) e T5.1 a T5.5, um commit por task (`d4b4a80` … `1028e5b`).
**Testes:** backend 562 (eram 519), central-mock 125, todos verdes. `./mvnw clean verify` na raiz: BUILD SUCCESS.
**CI:** verde no push da fase (`1028e5b`), https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47332465392 (Java 1m59s, Frontend 18s)

**Pedidos do humano para a fase e onde estão:**
- **Listener after-commit + @Async chamando o MESMO método do worker, filtrado por id, com SKIP LOCKED (D43):** o lote é
  um laço de "reivindicar a próxima" (`limit 1 for update skip locked`, uma transação por operação), e o
  `EnvioImediatoListener` usa o mesmo `processarProxima` com o id. Exclusão mútua com teste determinístico: com a linha
  travada por outra transação, o disparo por id devolve vazio sem HTTP; depois de enviada, o lote não a encontra.
  `EnvioImediatoApiTest` (workers ligados, poll de 1 h) mostra o envio imediato com exatamente 1 POST e o correlationId
  do POST chegando à Central.
- **Uma exceção numa operação não derruba o lote (D44):** a operação A explode (spy no port de eventos), B, do mesmo
  lote, vira `PENDENTE`; A fica intacta e é processada no ciclo seguinte. **Mutação conferida:** sem o tratamento no
  laço, o teste quebra.
- **I-05, I-06, I-11 (5 + 1 eventos, 6 POSTs), I-12, I-13** (REJEITADA na fase ENVIO, parcelas liberadas, nova operação
  com as mesmas parcelas aceita), todos com o `Idempotency-Key` conferido no WireMock.
- **CONFIRMADA → CONCLUIDA na mesma transação da carteira:** com a carteira falhando (spy), a operação continua
  `PENDENTE`, sem `OPERACAO_CONFIRMADA`, e a consulta seguinte conclui.
- **I-16** (ordem exata dos eventos), **I-17**, **I-18** (`proximaTentativaEm >= agora + Retry-After`, sem consulta
  antes disso), **I-19** com `MutableClock` (204 → prazo estourado → `EXPIRADA` → reconsulta → `PENDENTE` → CONFIRMADA →
  `CONCLUIDA`, mais uma variante por tentativas), **I-20** (409 em `PENDENTE`, `FALHA_ENVIO` e `CONCLUIDA`; 404).
- **I-21:** dois `processarLote()` em paralelo, com a Central demorando 300 ms → `verify(exactly(1))` por operação no
  envio e por protocolo no ciclo de consulta. **Mutação conferida:** sem o `skip locked`, os dois testes recebem 2
  chamadas por operação e quebram.
- **I-23** (`InvarianteAuditoria`, direto no banco) ao fim de I-16, I-17 e I-19 e de quase todos os cenários
  assíncronos.

**T5.5: primeira integração real backend ↔ central-mock (sem WireMock).** Jars com o perfil `local`, Postgres do
compose em `POSTGRES_PORT=55432` (o container de outro projeto na 5432 não foi tocado). Uma operação por cenário,
via curl:

| Cenário | Status final | Trilha de eventos |
|---|---|---|
| `REJ` | `REJEITADA` (`MARGEM_CONSIGNAVEL_INSUFICIENTE`) | SOLICITADA → ENVIO_ACEITO → OPERACAO_REJEITADA (fase CONSULTA) |
| `INDISP` | `FALHA_ENVIO` (6 tentativas) | SOLICITADA → 5× ENVIO_TENTATIVA_FALHOU (CENTRAL_INDISPONIVEL) → ENVIO_FALHOU_DEFINITIVO (TENTATIVAS_ESGOTADAS) |
| `TIMEOUT` | `CONCLUIDA` | SOLICITADA → ENVIO_TENTATIVA_FALHOU (CENTRAL_TIMEOUT) → ENVIO_ACEITO (replay=true, mesmo protocolo) → OPERACAO_CONFIRMADA → CONTA_RECEBIMENTO_ATUALIZADA |
| `LENTO` | `CONCLUIDA` (6 consultas 204, sem evento) | SOLICITADA → ENVIO_ACEITO → OPERACAO_CONFIRMADA → CONTA_RECEBIMENTO_ATUALIZADA |
| `RECUSA` | `REJEITADA` (`PARCELA_INDISPONIVEL`) | SOLICITADA → OPERACAO_REJEITADA (fase ENVIO), sem protocolo |
| `INVALIDA` | `CONCLUIDA` | SOLICITADA → ENVIO_ACEITO → 2× CONSULTA_FALHOU (CENTRAL_RESPOSTA_INVALIDA) → OPERACAO_CONFIRMADA → CONTA_RECEBIMENTO_ATUALIZADA |
| aleatório | `CONCLUIDA` | SOLICITADA → ENVIO_ACEITO → OPERACAO_CONFIRMADA → CONTA_RECEBIMENTO_ATUALIZADA |

Todas chegaram a `terminal=true` em cerca de 70 s. Reenvio manual do `INDISP`: 202 → `SOLICITADA` → mais 6 tentativas →
`FALHA_ENVIO` de novo (trilha: 10× ENVIO_TENTATIVA_FALHOU, 2× ENVIO_FALHOU_DEFINITIVO, 1× REENVIO_SOLICITADO). O mock
não loga a `Idempotency-Key`, então a mesma chave nesse caminho fica provada pela I-06 (WireMock), não por esta rodada.

**Teste de caos (`scripts/chaos.sh`, 20 operações, taxas padrão do mock):** exit 0.
- Distribuição: 15 `CONCLUIDA`, 5 `REJEITADA` (taxa de rejeição de 20%).
- (a) nenhuma presa em `SOLICITADA`/`PENDENTE`/`CONFIRMADA`.
- (b) 20 protocolos distintos para 20 operações com protocolo.
- Falhas que de fato aconteceram, contadas no banco: 3 envios com 503 e 2 com timeout, os 2 timeouts depois de processar
  terminaram em `replay=true` com o mesmo protocolo (idempotência da camada 2 sob falha real), e 12 consultas falharam
  (9 indisponibilidade, 2 timeout, 1 assinatura inválida).

**Achado na integração real:** uma operação que ficou em `SOLICITADA` no banco desde o teste manual do Checkpoint 4
(quando ainda não havia worker) foi retomada pelo worker no restart (durabilidade da ADR-0005). O mock, que guarda tudo
em memória, tinha perdido o opt-in e respondeu 403 → `FALHA_ENVIO` imediato (D47), com log ERROR. O comportamento está
certo; fica o registro de que reiniciar o mock com operações em andamento leva a esse caso.

**Decisões tomadas durante a fase:** D43–D51 (`decisions-log.md`), aprovadas com o plano. Na implementação:
- `ConfiguracaoWorkers` virou um record separado de `ConfiguracaoAplicacao` (o plano dizia ampliar este), para não
  mexer nos construtores dos testes da Fase 4.
- O agendamento usa `SchedulingConfigurer` com os `Duration` tipados de `AppProperties`, em vez de `@Scheduled` com
  string; a tarefa tem nome legível (aparece no `ScheduledTaskHolder`, testado). `spring.task.scheduling.pool.size: 2`
  deixa envio e consulta em paralelo.
- `ErroIntegracao.tipo` de rejeição: `CENTRAL_REJEICAO:<codigo>`.
- Não há MDC `operacaoId` nos logs dos workers (a camada `application` não usa SLF4J); o id vai na mensagem.
- Specs atualizadas: 06 §2 (D43–D49) e 05 (D50).

**Problemas/erros da IA e correções:**
- **T5.1:** criei um helper de I-23 no `AssincronoTestBase` sem ver que a Fase 2 já tinha o `InvarianteAuditoria`. Na
  T5.2 o helper passou a delegar a ele.
- **T5.1:** o adapter de persistência da reivindicação foi escrito junto com o esqueleto, então os testes novos do
  `SkipLockedTest` já nasceram verdes (não houve vermelho para eles). Os testes de use case e de API da T5.1 tiveram
  vermelho pelo motivo certo (`UnsupportedOperationException` dos esqueletos).
- **T5.4:** o I-21 é verificação de uma implementação já pronta e passou de primeira; o vermelho foi substituído por uma
  mutação (remover o `skip locked`), que o teste pegou.
- Rascunho do use case de envio com `catch ... when`, que não existe em Java; reescrito antes de compilar.
- Erros de compilação corrigidos na hora: `assertThat` ambíguo com `Optional` vindo de `tx.execute` (de novo, como na
  Fase 4), tipo do `ScenarioMappingBuilder` do WireMock.
- Um helper de teste da I-20 precisava de uma parcela livre que a agenda padrão não tinha; os casos de 409 foram
  separados em testes independentes.
- `cenarios.sh` usou `declare -A`, que o bash 3.2 do macOS não tem; o `chaos.sh` já foi escrito compatível.
- Infra de teste com relógio mutável: o HMAC do stub passou a seguir o mesmo relógio do backend (D51), e a verificação
  das requisições ao fim do teste deixou de checar a janela de tempo (que é testada no client, U-06), senão as
  requisições do início de um teste que avança 10 min ficavam "velhas".

**Feedback do humano no checkpoint:** "Aprovado. Evidências fortes: integração real com os 7 cenários, teste de caos sem
duplicatas, mutações provando SKIP LOCKED e isolamento de falhas. Revisão independente do backend feita em sessão
separada (ver docs/ai-usage/reviews/)."
**Pós-checkpoint (pedidos do humano antes da Fase 6):**
- **Revisão independente do backend:** o relatório `docs/ai-usage/reviews/revisao-backend-fase5.md` citado no feedback
  não está no repositório (nem local, nem no `origin/main`). O humano decidiu: push agora e tratar os achados quando o
  arquivo chegar, antes de começar a Fase 6. **Pendente.**
- **Critério (c) do `chaos.sh`** (nenhuma parcela em duas operações ativas): o script não verificava. Agora cada
  beneficiário recebe dois POSTs concorrentes (chaves diferentes, mesma parcela), e o script exige uma operação por
  beneficiário e nenhuma parcela repetida entre as não `REJEITADA`. Rodada: exit 0; 20 operações (14 `CONCLUIDA`,
  6 `REJEITADA`), 15 POSTs concorrentes recusados com 409 pela `uk_parcela_ativa`; (a), (b) e (c) OK.
- **`operacaoId` no MDC dos workers:** o use case avisa o worker do id logo depois do lock (callback no port); o
  `LoteDeOperacoes` põe o id no MDC e o remove no `finally`, por operação. Padrão de log `[correlationId] [op:id]`.
  Conferido no log real: envio imediato com o correlationId do POST e o `op:`, consulta do scheduler com o `op:`.
  Testes vistos vermelhos antes (`LoteDeOperacoesTest`, `LogDosWorkersApiTest`). Backend: 567 testes.
- **CI:** verde (`a8f83b1`), https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47346300202

**Pendências para a próxima fase:** achados da revisão independente (quando o relatório chegar); depois a Fase 6
(frontend: base, opt-in e agenda), conforme `specs/tasks.md`.

### Fase 6 — Frontend: base, opt-in e agenda · 2026-12-04
**Contexto:** o humano liberou a Fase 6 com a revisão independente do backend (`docs/ai-usage/reviews/
revisao-backend-fase5.md`) ainda pendente, porque o arquivo não está no repositório. Os achados dela continuam em aberto.
**Tasks concluídas:** plano em plan mode (aprovado com D52–D56); um commit de backend para o contrato OpenAPI; T6.1 a
T6.4, um commit por task; uma correção de texto achada no navegador.
**Testes:** backend 575 (eram 567), central-mock 125, frontend 65 (vitest + RTL + MSW). `./mvnw clean verify`, `npm run
lint`, `typecheck`, `build` e `gen:api:check` verdes.
**CI:** o primeiro push falhou (bug da I-03, abaixo); depois da correção ficou verde:
https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47360475747

**Pedidos do humano para a fase e onde estão:**
- **Tipos gerados (D52):** `openapi-typescript` (dev) com `npm run gen:api`, que atualiza o snapshot `frontend/openapi.json`
  com o backend no ar e gera `src/api/schema.d.ts`. `src/api/types.ts` só tem aliases. O CI roda `gen:api:check`
  offline (diff vazio), e o `OpenApiSnapshotTest` do backend quebra se o contrato mudar sem regenerar o snapshot.
  - Para os tipos servirem, o backend passou a publicar `required`/`null` (D53), `ProblemDetail` com o enum de
    `ErrorCode` e o enum `MotivoRejeicao` (D54). Antes disso, tudo saía opcional e sem os códigos de erro.
  - O nulo foi conferido contra respostas reais: um nulo não declarado quebra, e todo campo declarado anulável precisa
    aparecer nulo em alguma resposta.
- **`lib/errorMessages.ts`:** mensagem para todo `ErrorCode`, motivo de rejeição e motivo de inelegibilidade. O teste lê o
  `openapi.json` e falha se surgir um código sem mensagem. O tipo `Record` também faz o `tsc` falhar.
- **QueryClient:** sem retry em 4xx e até 2 retries em 5xx/rede (contado no MSW: 503 e rede = 3 chamadas; 403/404 = 1).
  Query keys centralizadas em `api/queryKeys.ts`. Toast global para mutation sem tratamento local.
- **`beneficiarioId` na URL:** `?beneficiarioId=` ou o `:beneficiarioId` do caminho, num campo do header preservado nos
  links. Tela de opt-in com Dialog de consentimento. Agenda com seleção, rodapé de total e tooltip de inelegibilidade.
- **MSW com fixtures reais:** `frontend/scripts/capturar-fixtures.sh` (D56) captura do backend + mock rodando: convênios,
  autorizações, agenda com `STATUS_NAO_ABERTA` e `EM_OPERACAO_LOCAL`, e os ProblemDetails reais de 400, 403 e 503. O
  `DATA_PASSADA` não aparece porque o mock só gera datas futuras.
- **Testes F-01 e F-06 e testes do client:** ApiError a partir do ProblemDetail real, rede → `REDE_INDISPONIVEL`,
  `X-Correlation-Id` UUID novo por requisição. O MSW roda com `onUnhandledFrame: 'error'`; conferi com o backend real no
  ar que uma rota sem handler não chega à rede.
- **Acessibilidade:** labels em todos os campos, foco entra no Dialog e volta ao gatilho com Esc, aceite e checkboxes da
  agenda marcados por Tab + Espaço, tooltip num botão focável (um checkbox desabilitado não recebe foco), e o rodapé com
  `aria-live`.

**Verificação no navegador (Chrome, backend + mock reais):** estado vazio, validação do aceite no Dialog, opt-in com
toast e "Ver agenda", agenda real com total correto (2 parcelas, R$ 619,07), tooltips das inelegíveis e 403 com o CTA
"Registrar autorização". Nenhum erro no console.
- **Achado:** uma parcela já Portada (operação CONCLUIDA) mostrava "operação em andamento". O backend marca
  `EM_OPERACAO_LOCAL` para toda operação não rejeitada, com prioridade pela D3. A mensagem foi corrigida para "em
  andamento ou concluída".

**Decisões tomadas durante a fase:** D52–D56 (`decisions-log.md`). Na implementação:
- O `openapi-typescript` declara peer `typescript ^5`. Um `overrides` no `package.json` o faz usar o TS 6 do projeto, e a
  geração foi conferida.
- Os anuláveis do OpenAPI ficaram num mapa do `OpenApiConfig`, e não em `@Schema(nullable)` como dizia o plano: os
  records do domínio não podem depender do Swagger.
- Convênio em `NativeSelect` do shadcn (select nativo), e não no Select do Radix: acessível sem esforço e testável no
  jsdom. O `select.tsx` do Radix foi removido.
- `Toaster` direto do `sonner`: o componente do shadcn puxaria `next-themes`, que não está aprovado.
- Datas com `Intl.DateTimeFormat` (`America/Sao_Paulo`), e não `date-fns`, que não tem fuso sem outro pacote.
- Nova operação é um placeholder até a Fase 7: mostra as parcelas recebidas e, sem `state`, volta à agenda (spec 07).

**Problemas/erros da IA e correções:**
- **TDD:** na T6.1 o primeiro vermelho foi de módulo inexistente (o mesmo problema da T4.1). Criei esqueletos que
  compilam e só implementei depois de ver os 25 testes falharem por asserção. Da T6.2 em diante os esqueletos vieram
  primeiro: 14, 12 e 13 vermelhos por asserção.
- O teste "mutation tratada não gera toast" passava por vacuidade e depois falhou por vazamento do store global do
  sonner entre testes. Virou um spy em `toast.error`, com `toast.dismiss()` no `afterEach`.
- O `R$` entrou cru numa `RegExp` de teste (o `$` é âncora); corrigido com escape.
- O MSW v3 renomeou `onUnhandledRequest` para `onUnhandledFrame` (o typecheck pegou). O jsdom não tem `ResizeObserver`
  (usado pelo Checkbox do Radix): entrou um polyfill mínimo no setup.
- `setState` dentro de `useEffect` no campo do header (lint): trocado por `key` no componente.
- Espaço não separável literal em dois testes (lint `no-irregular-whitespace`): trocado por ` `.

**Bug da Fase 4 achado pelo CI desta fase:** o push da Fase 6 quebrou no `OperacaoCorridaApiTest` (I-03, 10 POSTs
concorrentes com a mesma chave). Uma das respostas veio sem `id`. Não rodei o CI de novo esperando passar; fui atrás da
corrida:
- o perdedor checava a chave, o vencedor fazia commit nesse meio-tempo (a janela inclui a chamada da agenda à Central),
  e a avaliação de elegibilidade via as parcelas reservadas pelo vencedor e respondia **409
  `PARCELA_EM_OUTRA_OPERACAO`** em vez do replay;
- o teste determinístico da I-03 escondia o caminho, porque mockava também `parcelasReservadas` como vazio.

Dois testes novos reproduzem a janela sem esse mock e foram vistos vermelhos (409 em vez de 200 e de 422). Correção: se a
validação recusar por parcela em outra operação, o use case confere a chave de novo e, se a operação dela já existe,
segue para o replay (hash igual → 200, diferente → 422). O teste da corrida real também passou a mostrar os corpos quando
alguma resposta não é 200/202.

**Dívidas registradas:**
- Bundle de 419 kB num chunk só (aviso do Vite acima de 500 kB minificado sem gzip); code-splitting por rota fica para
  depois.
- `DATA_PASSADA` sem fixture real (o mock não gera); está coberto pelo teste de mensagens.

**Feedback do humano no checkpoint:** "Aprovado após validação manual no navegador (roteiro de 5 passos). Destaque: race
da I-03 detectada pelo CI, reproduzida com teste antes da correção e não mascarada com re-run." Observações do humano:
não preenchidas (a mensagem do checkpoint trazia o campo em branco).
**Pendências para a próxima fase:** achados da revisão independente do backend (quando o relatório chegar); Fase 7
(nova operação, acompanhamento e auditoria).

### Fase 7 — Frontend: operação, acompanhamento, auditoria e carteira · 2026-12-04
**Contexto:** antes da fase, o humano pediu o feedback do Checkpoint 6, o registro do `overrides` do openapi-typescript
(feito, decisions-log) e push com CI verde (run 47381168657). A revisão independente
(`docs/ai-usage/reviews/revisao-backend-fase5.md`) continua fora do repositório (nem local, nem no origin, nem no
disco); o humano decidiu seguir para a Fase 7 e tratá-la depois.

**Tasks concluídas:** plano em plan mode (aprovado com D57–D65); fixtures reais; T7.1 a T7.4, um commit cada (mais um
`style` corrigindo a formatação da T7.1); `docs/demo-roteiro.md` executado contra a stack.

**Testes:** frontend 134 (eram 65); backend 575 e central-mock 125, sem mudança. `./mvnw clean verify`, `npm run lint`,
`typecheck`, `build` (sem o aviso de chunk) e `gen:api:check` verdes. Todas as suítes novas foram vistas vermelhas por
asserção antes da implementação.
**CI:** verde, https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47392038558

**Pedidos do humano para a fase e onde estão:**
- Idempotency-Key em `useRef`, regenerada só quando seleção ou conta mudam, com teste nos dois sentidos:
  `useChaveIdempotencia` (D57) + `NovaOperacaoPage.test.tsx` (mesma chave após erro sem mudança; chave nova ao mudar a
  conta; outra seleção → outra chave).
- F-02 (duplo clique), F-03 (503 e rede repetem com a mesma chave; 4xx não repete), F-07, toast "Solicitação já
  registrada" com `Idempotent-Replayed` (D58).
- Polling de 2 s até `terminal` (F-04: exatamente 3 GETs e nenhum depois); stepper distinguindo rejeição no envio e na
  consulta (D60); contagem "Nova consulta / Novo envio à Central em X s" (D61); alertas e ações com a trilha revalidada
  depois (F-05, D62).
- EventTimeline com detalhe JSON expansível e tradução de todo `TipoEvento` (teste lê o `openapi.json`).
- Auditoria (filtros por beneficiário e vários status, paginação, polling de 5 s, estado na URL, D63) e Carteira.
- Code splitting com `React.lazy` por rota (D65): chunk principal de 673 kB (212 kB gzip, com aviso) para 476 kB (153 kB
  gzip), zod só nas telas com formulário, sem aviso no build.
- `docs/demo-roteiro.md` (~10 min, seis cenários + fechamento) executado no Chrome; o resultado por cenário está no fim
  do documento.

**Fixtures (D64):** `capturar-fixtures.sh` captura do backend + mock reais 21 arquivos novos: criação, replay, 409, 422,
404, LENTO em PENDENTE e CONCLUIDA, carteira, REJ, RECUSA, TIMEOUT (`replay=true`), INDISP (instável, FALHA_ENVIO,
409 da ação errada e o reenvio), EXPIRADA e reconsulta (backend reiniciado com `APP_CONSULTA_PRAZO_MAXIMO=15s` só para
essa captura) e uma página da auditoria.

**Decisões tomadas durante a fase:** D57–D65 aprovadas com o plano. Na implementação:
- D66: credor cessionário da tela 3 por `VITE_CREDOR_CESSIONARIO` (nenhum endpoint o expõe antes da criação).
- D67: o aviso de instabilidade usa "último evento é uma tentativa que falhou", não "tentativas > 0" da spec 07. O
  `tentativasConsulta` conta também as consultas normais que voltam pendente (a fixture real do LENTO concluída tem 6
  e nenhuma falha), e a regra literal acusaria instabilidade numa operação saudável. **Para revisão humana**, por
  divergir do texto da spec.

**Problemas/erros da IA e correções:**
- **Prettier sem configuração:** na T7.1 a IA rodou `npx prettier` (o projeto não tem config), que aplicou aspas duplas,
  ponto e vírgula e 80 colunas; isso entrou no commit da T7.1. Na T7.2 um `prettier --write src` reformatou o projeto
  inteiro, incluindo o `schema.d.ts` gerado e os componentes shadcn. Corrigido: arquivos alheios restaurados do HEAD,
  os da fase formatados com uma config equivalente ao estilo do repo (aspas simples, sem `;`, 120 colunas, fora do
  repositório) e um commit `style` separado para a T7.1.
- **Espaço não separável literal nos testes** (lint `no-irregular-whitespace`), quatro vezes: o ` ` que a IA
  escreve no comando é decodificado antes de chegar ao arquivo. Corrigido com um script que troca o caractere pelo
  escape.
- **Fixture da 422 de chave reutilizada:** o script pegava a mesma parcela duas vezes (corpo igual → replay 200);
  passou a usar a segunda elegível.
- **Teste de teclado no `<summary>`:** o jsdom não simula Enter/Espaço nele. O teste prova o foco pelo Tab e a abertura
  pelo clique; o Enter foi conferido no Chrome.
- **Asserção ambígua:** depois da timeline, a conta mascarada aparece também na trilha; o teste do card passou a
  olhar o campo "Conta".
- **Roteiro escrito antes de executar:** a execução mostrou que o backoff tem *full jitter* (a contagem não cresce
  sempre) e que os tempos eram outros (INDISP ~25 s, LENTO 60–90 s). O roteiro foi corrigido.
- **Pedido negado:** para mostrar o trigger append-only, a IA tentou um `UPDATE operacao_evento` via psql (o trigger
  recusaria); o modo automático negou e o CLAUDE.md proíbe UPDATE nessa tabela. Não repetido; o roteiro aponta a
  migration V3 e o teste I-22.

**Execução do roteiro (Chrome, stack real, falhas aleatórias do mock desligadas):** os seis cenários chegaram ao estado
esperado (feliz 12 s, REJ 5 s, INDISP falha em 24 s e Reenviar retoma, TIMEOUT com `replay=true` em 7 s, LENTO 90 s
com 21 GETs e auditoria ao vivo, INVALIDA 8 s), sem erros no console.

**Dívidas registradas:**
- No detalhe (`/operacoes/:id`), o "Beneficiário atual" do header fica vazio (a rota não tem o beneficiário).
- Chunk principal com 476 kB, abaixo do limite de 500 kB mas com pouca folga; separar vendors seria o próximo passo.
- Revisão independente do backend ainda não tratada (arquivo ausente).
- Mock em "modo demo" (`habilitada: false`) na stack local até `POST /admin/simulacao/reset`.

**Feedback do humano no checkpoint:** "Aprovado. Roteiro de demo executado de verdade no Chrome, com os 6 cenários no
estado esperado. D67 aprovada (aviso de instabilidade só quando o último evento é falha) — atualize a spec 07 para
refletir a regra. D66 substituída: credor cessionário passa a vir de um endpoint do backend, para não haver duas fontes
de configuração."
**Pendências para a próxima fase:** revisão independente do backend (quando o arquivo chegar); Fase 8 (empacotamento e
documentação).

### Fase 8 — Empacotamento e documentação · 2026-12-04
**Contexto:** Checkpoint 7 aprovado, com D67 aprovada (spec 07 atualizada) e D66 substituída por um endpoint do
backend. A fase foi planejada em plan mode (D68–D73 aprovadas com o plano). A revisão independente do backend
(`docs/ai-usage/reviews/revisao-backend-fase5.md`) continua fora do repositório.

**Tasks concluídas (um commit cada):**
- T8.0: `GET /api/v1/configuracao` (D68), "Beneficiário atual" no detalhe (D69), spec 07 com a D67;
- T8.2 antes da T8.1: o smoke é o teste do empacotamento;
- T8.1: Dockerfiles e compose;
- T8.3 e T8.4: README e resultados do harness;
- T8.5: simulação do avaliador.

**Testes:** backend 578 (eram 575: `ConfiguracaoApiTest` ×2, `UseCaseConfigTest`); central-mock 125; frontend 138
(eram 134). CI verde: https://github.com/pedrohpcotta/portabilidade-convenios/actions/runs/47416148294 (commit
`4bd64c5`); tag `v1.0.0` no commit deste link. Vistos vermelhos antes da implementação:
- `ConfiguracaoApiTest`, por asserção (esqueleto devolvendo vazio);
- os três testes novos do front (credor do endpoint, versão do termo, beneficiário no detalhe);
- `UseCaseConfigTest`;
- o smoke, com a stack fora (exit 1 e mensagem clara).

**Pedidos do humano e onde estão:**
- Endpoint de configuração com teste, OpenAPI, snapshot e tipos regenerados; a variável de ambiente sai:
  - `ConfiguracaoController` e o port `ConsultarConfiguracao`;
  - `OpenApiDocumentacaoApiTest` passou a conferir o schema;
  - `frontend/openapi.json` e `schema.d.ts` regenerados com o backend no ar;
  - `useConfiguracao`; sai `lib/config.ts`.
- Spec 05 e decisions-log no mesmo commit.
- "Beneficiário atual" no detalhe: a página grava `?beneficiarioId` da operação com `replace` e não sobrescreve um
  beneficiário que já está na URL (D69).
- Spec 07: regra da D67 e origem do credor.
- Dockerfiles multi-stage não-root:
  - Temurin 21 JRE com uid 10001;
  - `nginx-unprivileged` com fallback para `index.html`;
  - `.dockerignore` na raiz e no front.
- Compose:
  - healthcheck nos quatro serviços e `depends_on: service_healthy`;
  - portas via `.env` (padrão 5432/8080/8081/3000);
  - HMAC único por âncora YAML (D70);
  - `VITE_API_URL` no build e CORS com a porta do front (D71).
- `scripts/smoke.sh`: reset do mock no início e na saída, falhas aleatórias desligadas durante o teste (D72), feliz até
  `CONCLUIDA` (com a parcela na carteira) e `REJ` até `REJEITADA`, PASS/FAIL por passo e exit code.
- README com todas as seções pedidas; screenshots do detalhe capturadas com Chrome headless contra o compose
  (`docs/img/`).
- `docs/ai-usage/README.md` §Resultados com números conferidos.

**Problemas/erros da IA e correções:**
- **Bug real achado pelo smoke contra o compose:** o backend não subia no contêiner, porque `RandomGenerator.getDefault()`
  (L32X64MixRandom) fica no módulo `jdk.random`, que a JRE 21 da imagem não tem. Os testes locais não pegavam: no JDK 25
  local o algoritmo já está em `java.base`. Meu primeiro teste de regressão (checar o módulo do gerador) passou
  localmente pelo mesmo motivo; troquei por um teste independente da versão (o bean é `java.util.Random`, de
  `java.base` e thread-safe), visto vermelho, e só então a correção.
- **Healthcheck do front `unhealthy`:** o `wget localhost` resolvia para `::1`, e o nginx escutava só IPv4. O
  healthcheck passou a usar `127.0.0.1`, e o nginx ganhou `listen [::]:8080`.
- **Prettier com o glob largo de novo:** reformatou `client.test.ts`, `AgendaPage.test.tsx` e o `schema.d.ts` gerado, e
  mudou linhas existentes de dois arquivos. Restaurei tudo antes do commit (o `schema.d.ts` regenerado pelo script).
- **Teste existente ajustado:** o teste do credor na tela 3 passou de `getByText` a `findByText`, porque o valor agora
  chega por requisição. A asserção é a mesma (`NOVA-CREDORA-SA`).
- **Comando bloqueado:** um comando com vários heredocs num loop foi barrado pelo verificador de remoção (não apagava
  nada). Os arquivos foram escritos um a um.
- **Checagem de caminhos do README:** a primeira versão usava `ls` com três extensões e acusou falta em tudo (o `ls`
  falha se qualquer argumento não existe). Refeita com `test -e`; todos os caminhos citados existem.

**Simulação do avaliador (T8.5), com só o README:**
- **Clone:** pelo alias SSH o clone foi recusado, porque o agente SSH ofereceu primeiro a chave de outra conta do GitHub
  (o push anterior tinha passado). Não mexi na configuração SSH do usuário: clonei por HTTPS com a credencial do `gh`,
  no mesmo commit do `origin/main` (`f565ba8`), sem `.env`, `target/` ou `node_modules`.
- **Desvio único (D73):** `COMPOSE_PROJECT_NAME=portabilidade-avaliacao`, para não reutilizar o volume de dev
  (`name: portabilidade` é fixo). Os jars e o compose de dev foram parados antes, sem apagar volume. O cache de build do
  Docker desta máquina foi reaproveitado, então o tempo de build medido aqui não é o de uma máquina nova.
- `docker compose up --build` com os padrões falhou, como esperado, porque a 5432 é de outro projeto:
  `Bind for 0.0.0.0:5432 failed: port is already allocated`.
- Seguindo "Porta ocupada?" (`cp .env.example .env`, `POSTGRES_PORT=55432`), o compose subiu com os quatro serviços
  `healthy`. `scripts/smoke.sh` deu **SMOKE PASS (13 passos)**, exit 0. `/auditoria` direto pelo nginx, `/configuracao`
  e Swagger responderam 200. Depois, `down -v` só do projeto de avaliação.
- **Ajustes no README a partir da simulação:**
  - o tempo real do primeiro build (5 a 10 min, não "alguns minutos");
  - a opção `up --build -d --wait`;
  - a mensagem exata do erro de porta ocupada, para o avaliador reconhecer o caso.

**Dívidas registradas:**
- Imagens Java com ~520–590 MB (JRE Ubuntu completa). Um runtime com `jlink` reduziria, ao custo de lidar justamente
  com módulos como o `jdk.random`.
- Revisão independente do backend ainda não tratada (arquivo ausente).
- O alias SSH `github-personal` depende da ordem das chaves no agente; vale um `IdentitiesOnly yes` (decisão do humano).

**Feedback do humano no checkpoint:** "Aprovado. Entrega validada por clone limpo seguindo apenas o README. Destaque: bug
que só aparecia na JRE da imagem Docker (RandomGenerator), corrigido com teste de regressão independente da versão do
JDK."
**Pendências:** revisão independente do backend (quando o arquivo chegar). Fase 9 (extras) só com aprovação.
