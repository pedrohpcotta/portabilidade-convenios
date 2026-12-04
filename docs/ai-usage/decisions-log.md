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

### 2026-12-03 — Revisão de kickoff pelo Claude Code
- **Origem:** levantado pela IA (leitura completa de CLAUDE.md, specs e ADRs antes de qualquer código), decidido pelo humano.
- **Princípio:** as ambiguidades foram resolvidas nas specs antes do código (SDD), sem "padrões provisórios".

| # | Ambiguidade / conflito | Decisão | Specs alteradas |
|---|---|---|---|
| D1 | A regra do ArchUnit proíbe `org.springframework.context` em `application`, mas o use case precisa disparar o envio after-commit | Novo port out `NotificadorOperacaoPort` + record `OperacaoSolicitada` em `application/port/out`; o adapter `out/notificacao` publica o evento Spring; o listener fica em `adapter/in/scheduler`. Regra do ArchUnit inalterada | 02, 06 §1–2 |
| D2 | Um 204 da consulta podia nunca levar a `EXPIRADA` (`registrarConsultaPendente` não verificava limites) | `registrarConsultaPendente` verifica `tentativasConsulta >= max` OU `agora > prazoConsultaAte` → `EXPIRADA` + `OPERACAO_EXPIRADA`; senão segue sem evento. `agora` e os limites chegam ao domínio por parâmetro; por pedido do humano, max de tentativas + prazo ficam agrupados no value object `LimitesConsulta` (record em `domain/operacao`), também usado por `aceitarProtocolo`/`reconsultar` para calcular `prazoConsultaAte` | 02, 03, 06 §2 |
| D3 | Prioridade dos motivos de inelegibilidade quando mais de um se aplica | `EM_OPERACAO_LOCAL` > `STATUS_NAO_ABERTA` > `DATA_PASSADA` (retorna o primeiro). `dataDesconto == hoje` → `DATA_PASSADA` (decorre do `>` estrito; confirmado pelo humano) | 01 CA-02.3, 08 U-08 |
| D4 | Fuso do "hoje" | Datas de negócio em `America/Sao_Paulo` (Clock com `app.zone`); `Instant` em UTC, ISO-8601 com `Z` | 02 §Configuração, CLAUDE.md §7 |
| D5 | Assinatura da resposta 401 sem `X-Signature`; secret do campo `assinatura` | Assinar com `""` no lugar da assinatura da requisição; o campo `assinatura` usa o mesmo secret do HMAC dos headers | 04 |
| D6 | `statusAnterior`/`statusNovo` em eventos sem transição | `statusAnterior = statusNovo = status atual`, **só** para `REQUISICAO_DUPLICADA_IGNORADA`, `ENVIO_TENTATIVA_FALHOU` e `CONSULTA_FALHOU`. `REENVIO_SOLICITADO` e `RECONSULTA_SOLICITADA` registram a própria transição (`FALHA_ENVIO → SOLICITADA`, `EXPIRADA → PENDENTE`), como a spec já dizia. **Correção originada na revisão da IA:** a instrução inicial do humano incluía REENVIO/RECONSULTA entre os eventos sem transição; a IA detectou que isso deixaria as transições `FALHA_ENVIO → SOLICITADA` e `EXPIRADA → PENDENTE` sem evento, violando o RNF-05 e o I-23. O humano escolheu a opção A (manter a spec) | 01 CA-05.1, 03 §Eventos |
| D7 | `session-log.md` já existia com uma entrada "Fase 0" | Acrescentar a entrada "Fase 0 — Bootstrap", sem recriar o arquivo | tasks T0.7 |

**Ambiente e versões**
- JDK 25 local com `--release 21` aceito; CI com Temurin 21. `.java-version` / `.sdkmanrc` (21) e `.nvmrc` (22) no repo (tasks T0.1).
- Spring Boot: mantida a última 3.5.x. ADR-0010 **não reaberta**: acrescentado em Consequências que a linha 3.5 saiu do suporte OSS e que a migração para 4.x é a primeira evolução do README.
- Teste de contexto do backend com Testcontainers + `@ServiceConnection` aprovado; o README (Fase 8) documenta que os testes exigem Docker (tasks T8.3).
- Dependências de ferramenta/transitivas do frontend (ESLint e `@types`, `@vitejs/plugin-react`, `@tailwindcss/vite`, libs do `shadcn init`) aprovadas e listadas em 02 §Bibliotecas.
- Repo git aninhado em `~/Documents` aceito; commits com identidade local do repo e trailer `Co-Authored-By: Claude` (evidência de uso de IA).

### 2026-12-03 — Revisão da Fase 1 (central-mock)
- **Origem:** levantado pela IA no plano da Fase 1; aprovado pelo humano junto com o plano.

| # | Lacuna na spec 04 | Decisão |
|---|---|---|
| D8 | "400 dados inválidos" / "400 se ausente" sem `codigo` | `DADOS_INVALIDOS`, `IDEMPOTENCY_KEY_OBRIGATORIA`, `RECURSO_NAO_ENCONTRADO`, `ERRO_INTERNO`; erros sempre assinados |
| D9 | `taxaTimeout` e `taxaRespostaInvalida` processam ou não? | Não processam. Timeout dorme e responde 504 `CENTRAL_TIMEOUT`; resposta inválida = JSON truncado ou assinatura errada (50/50). Só `taxaTimeoutAposProcessar` processa |
| D10 | Regra do `Retry-After` | `ceil(segundos até confirmarEm)` limitado a [1, 5] |
| D11 | `requestHash` e ordem das validações do POST de operação | Hash da mesma string canônica do campo `assinatura`; ordem chave → corpo → replay → assinatura → autorização → parcelas |
| D12 | Detalhes dos cenários | Prefixo nunca sofre falha aleatória; `TIMEOUT` por `Idempotency-Key`; contador `INVALIDA` por protocolo |
| D13 | Testabilidade do sono e IDs de parcela | `duracaoTimeout` configurável + `Pausador` injetável; `parcelaId` via `UUID.nameUUIDFromBytes` |
| D14 | Assinatura de resposta por filtro; config de chaves | `HmacResponseSigningFilter` (no lugar do advice citado na 02); `central.hmac.*` com as mesmas env vars do backend |

### 2026-12-03 — Interpretações da IA na implementação da Fase 1 (para confirmação no checkpoint)
- **Origem:** decididas pela IA durante as T1.2–T1.8, dentro do que a spec 04 e as decisões D8–D14 permitem. Nenhuma muda
  o contrato visível ao backend. Se o humano discordar de alguma, ela vira uma decisão formal e a spec 04 é atualizada.

| # | Ponto | Interpretação implementada |
|---|---|---|
| I1 | `taxaRejeicao` com `habilitada=false` | Continua valendo: é resultado de negócio, não falha de infraestrutura. `habilitada=false` desliga só as 4 taxas de falha. Os testes usam `taxa-rejeicao: 0.0` |
| I2 | Cenários × `taxaRejeicao` | Cenários ignoram a taxa: `REJ` sempre rejeita (`MARGEM_CONSIGNAVEL_INSUFICIENTE`), `LENTO` confirma em 60 s e os demais confirmam |
| I3 | "Resposta inválida" com assinatura errada | ~~No POST de operação, sem processar: 202 com um protocolo aleatório não registrado.~~ **Alterada pelo humano no Checkpoint 1:** o endpoint processa normalmente (no POST, grava a operação e o vínculo da `Idempotency-Key` com o protocolo real) e só a assinatura da resposta sai corrompida. O retry com a mesma chave recebe o protocolo verdadeiro com `Idempotent-Replayed: true`. Spec 04 §Falhas aleatórias atualizada. O corpo JSON truncado continua sem processar |
| I4 | Erros 4xx do próprio Spring (405, 415, 406…) | Mantêm o status HTTP; o `codigo` é `RECURSO_NAO_ENCONTRADO` para 404/405 e `DADOS_INVALIDOS` para os demais |
| I5 | `INDISP`/`RECUSA` × validações | Avaliados depois da validação do corpo e antes da idempotência: nada é processado nem registrado |
| I6 | `PUT /admin/simulacao` | Substitui a configuração inteira (todos os campos obrigatórios), não é um patch |

**Checkpoint 1:** I1, I2, I4, I5 e I6 aprovadas pelo humano. I3 alterada (ver a linha acima), com teste escrito antes e
visto falhando.

**Checkpoint 2:** o humano estendeu a I3 à variante do **corpo truncado**: o endpoint também processa normalmente e só a
resposta vem danificada; no POST, o retry com a mesma chave recebe o protocolo verdadeiro com `Idempotent-Replayed: true`.
Detalhe de implementação decidido pela IA: o status real do endpoint é mantido (202 no POST, e não mais 200) e a
assinatura é válida sobre os bytes truncados, para que o defeito fique só no corpo. O truncamento saiu do handler de
exceção e foi para o `HmacResponseSigningFilter`, depois do processamento. Teste escrito antes e visto falhando.

### 2026-12-04 — Revisão da Fase 6 (frontend: base, opt-in e agenda)
- **Origem:** o humano aprovou o `openapi-typescript` como devDependency e pediu o script `gen:api` com snapshot
  versionado, tipos derivados sem redigitar DTOs, `errorMessages` com teste de cobertura do schema, a política de retry
  do QueryClient, as query keys centralizadas e as fixtures do MSW copiadas do backend real. As lacunas abaixo foram
  levantadas pela IA no plano da Fase 6 e aprovadas junto com ele.

| # | Lacuna | Decisão |
|---|---|---|
| D52 | Tipos do frontend | `openapi-typescript` (dev) gera `src/api/schema.d.ts` a partir de `frontend/openapi.json`, snapshot versionado do `/v3/api-docs` (chaves ordenadas, sem `servers`). `npm run gen:api` atualiza o snapshot se o backend estiver no ar; `gen:api:check` (CI) regenera offline e exige diff vazio. `OpenApiSnapshotTest` no backend compara o documento servido com o snapshot. O pacote declara peer `typescript ^5`; um `overrides` no `package.json` faz ele usar o TS 6 do projeto (sem `--legacy-peer-deps`), e a geração foi conferida |
| D53 | Nada `required` no OpenAPI | Customizer marca todas as propriedades dos schemas como `required` (o Jackson serializa todos os campos) e `null` no tipo só dos anuláveis, listados num mapa no `OpenApiConfig` (os records do domínio não podem ter anotação de Swagger). Teste com respostas reais: nulo não declarado quebra, e todo anulável declarado tem que aparecer nulo em alguma resposta |
| D54 | `ErrorCode` e motivos de rejeição fora do schema | Schemas `ProblemDetail` (com `code` = enum `ErrorCode`) e `ErroDeCampo`, resposta `default` `application/problem+json` em toda operação, e `MotivoRejeicao` (só documentação; o campo segue `string`). A lista dos motivos está na spec 04 ("Motivos de rejeição vistos pelo backend") e um teste a confere contra o schema |
| D55 | Erro de rede no cliente | `REDE_INDISPONIVEL` (status 0) existe só no frontend: `ApiErrorCode = ErrorCode \| 'REDE_INDISPONIVEL'` |
| D56 | Fixtures do MSW | Capturadas do backend real por `frontend/scripts/capturar-fixtures.sh` e versionadas em `src/test/fixtures/`; os handlers só leem essas fixtures |

### 2026-12-04 — Revisão da Fase 7 (frontend: operação, acompanhamento, auditoria e carteira)
- **Origem:** o humano pediu no Checkpoint 6: chave em `useRef` regenerada só quando a seleção ou a conta mudam (com
  teste nos dois sentidos), F-02/F-03/F-07, toast de replay, polling até `terminal`, stepper distinguindo rejeição no
  envio e na consulta, contagem regressiva, ações com a trilha revalidada, timeline com tradução de todo `TipoEvento`,
  auditoria e carteira, code splitting por rota e o roteiro de demo executado. As lacunas abaixo foram levantadas pela IA
  no plano da Fase 7 e aprovadas junto com ele.

| # | Lacuna | Decisão |
|---|---|---|
| D57 | Quando regenerar a `Idempotency-Key` | `useRef<{impressao, chave}>`; impressão = parcelas ordenadas + banco + agência + conta. No submit: igual → mesma chave; diferente → UUID novo |
| D58 | Retry da criação | Até 2 retries só para rede/5xx, com a chave como variável da mutation (retries e duplo clique reusam); botão desabilitado com spinner; erro tratado na tela |
| D59 | "Último erro" de `FALHA_ENVIO` | Lido da trilha (`ultimoErro` de `ENVIO_FALHOU_DEFINITIVO` ou `erro` do último `ENVIO_TENTATIVA_FALHOU`), traduzido por `MENSAGENS_ERRO_INTEGRACAO` com fallback para a `mensagem` |
| D60 | Stepper | 4 passos; estado por `status` + `fase` do último `OPERACAO_REJEITADA` (ENVIO → passo 2 vermelho; CONSULTA → passo 3 vermelho); `FALHA_ENVIO` passo 2 laranja; `EXPIRADA` passo 3 laranja |
| D61 | Contagem regressiva | Hook com tick de 1 s a partir de `proximaTentativaEm`; "a qualquer momento" abaixo de 1 s; some em terminal |
| D62 | Depois de Reenviar/Consultar | `setQueryData` com o 202 e `invalidateQueries` do detalhe (trilha com o evento novo); polling recomeça porque `terminal` volta a false; lista da auditoria invalidada |
| D63 | Estado da auditoria | Filtros e página na URL; status em `fieldset` de checkboxes; polling 5 s com `keepPreviousData` |
| D64 | Fixtures das telas novas | Capturadas do backend real pelo `capturar-fixtures.sh`; a `EXPIRADA` com o backend em `APP_CONSULTA_PRAZO_MAXIMO=15s` e o prefixo `LENTO` |
| D65 | Code splitting | `React.lazy` por página com `Suspense` no `Layout`; critério: build sem o aviso de chunk > 500 kB |
| D66 | Credor cessionário na tela 3 (nenhum endpoint o expõe antes da criação) | `VITE_CREDOR_CESSIONARIO`, com o default do backend (`NOVA-CREDORA-SA`), no mesmo padrão do `VITE_API_URL`; é só informação, e o detalhe mostra o valor real do `OperacaoResponse`. Levantada na implementação da T7.1. **Substituída pela D68** (Checkpoint 7) |
| D67 | Aviso "Instabilidade na Central" (spec 07: "pendente com `tentativas > 0`") | `tentativasConsulta` também conta as consultas normais que voltam "ainda pendente" (a fixture real do `LENTO` concluída tem 6 consultas e nenhuma falha), então a regra literal acusaria instabilidade numa operação saudável. O aviso aparece quando a operação não é terminal e o último evento da trilha é `ENVIO_TENTATIVA_FALHOU` ou `CONSULTA_FALHOU`. Levantada na implementação da T7.2. **Aprovada no Checkpoint 7**; spec 07 atualizada na T8.0 |

### 2026-12-04 — Revisão da Fase 8 (empacotamento e documentação)
- **Origem:** no Checkpoint 7 o humano aprovou a D67 (spec 07 atualizada) e substituiu a D66: o credor cessionário passa
  a vir de um endpoint do backend, para não haver duas fontes de configuração. Pediu também o "Beneficiário atual" no
  detalhe, Dockerfiles não-root, compose com healthchecks e portas via `.env`, smoke test, README e a simulação do
  avaliador. As lacunas abaixo foram levantadas pela IA no plano da Fase 8 e aprovadas junto com ele.
- **Mudança de contrato (spec 05):** novo `GET /api/v1/configuracao` → `{ credorCessionario, termoVersao }`.

| # | Lacuna | Decisão |
|---|---|---|
| D68 | Como o front obtém credor cessionário e versão do termo (substitui a D66) | `GET /api/v1/configuracao`, lido de `app.credor-cessionario` e `app.termo-versao`, por um port de entrada `ConsultarConfiguracao` (o controller só depende de `application.port`, ArchUnit). O front lê com `staleTime: Infinity`: credor na tela 3 (só informativo; se falhar, o envio segue) e versão do termo no diálogo de opt-in. Saem `lib/config.ts` e `VITE_CREDOR_CESSIONARIO` |
| D69 | "Beneficiário atual" em `/operacoes/:id` | Quando a operação carrega e a URL não tem `?beneficiarioId`, a página grava o da operação com `replace`; um beneficiário já presente na URL não é sobrescrito |
| D70 | Perfil Spring nos contêineres | `SPRING_PROFILES_ACTIVE=docker` (sem arquivo próprio): nenhum default do perfil `local` vale; tudo vem do compose. `CENTRAL_KEY_ID` e `CENTRAL_HMAC_SECRET` saem do `.env` (default de dev no compose) e a mesma variável alimenta backend e mock |
| D71 | URL da API e CORS com portas parametrizadas | `VITE_API_URL=http://localhost:${BACKEND_PORT}/api/v1` como build arg (o navegador fala direto com o backend); `CORS_ALLOWED_ORIGINS` inclui `http://localhost:${FRONTEND_PORT}` |
| D72 | Determinismo do smoke | Reset do mock no início, depois `habilitada:false` (desliga só as falhas aleatórias; os prefixos continuam valendo); reset de novo na saída; beneficiários únicos por execução |
| D73 | Clone limpo sem colidir com o ambiente de dev | O compose fixa `name: portabilidade`; a simulação do avaliador roda com `COMPOSE_PROJECT_NAME=portabilidade-avaliacao` para não reutilizar o volume de dev (único desvio do README, registrado no session-log) |

### 2026-12-04 — `overrides` do openapi-typescript para o TypeScript 6
- **Origem:** levantado pela IA na Fase 6 (D52); o humano pediu o registro no Checkpoint 6.
- **Contexto:** o projeto fixa o TypeScript em ~6.0 (decisão da T0.4). O `openapi-typescript` 7.13 (última versão) declara
  peer `typescript ^5.x`, e o `npm install` recusa com ERESOLVE.
- **Decisão:** `"overrides": { "openapi-typescript": { "typescript": "$typescript" } }` no `frontend/package.json`, que
  faz o pacote usar o TypeScript do projeto. Escolhido no lugar de `--legacy-peer-deps`, que relaxaria a checagem de
  peers de todas as dependências, e de rebaixar o TypeScript, que quebraria a decisão da T0.4.
- **Risco:** o pacote usa a API de AST do compilador para imprimir o `.d.ts`; uma mudança dessa API no TS 6 poderia
  gerar tipos errados ou quebrar a geração. Mitigação: a geração roda no CI (`gen:api:check`, com diff vazio exigido) e
  o `tsc -b` compila o `schema.d.ts` gerado. Hoje a saída foi conferida (campos obrigatórios, `| null`, enums). É só
  ferramenta de desenvolvimento: nada dela vai para o bundle.
- **Como reverter:** quando sair uma versão do `openapi-typescript` com peer que aceite o TS 6, remover o bloco
  `overrides`, `npm install -D openapi-typescript@<versão>` e rodar `npm run gen:api:check` (diff vazio). Se o TS 6
  quebrar a geração antes disso, a alternativa é fixar uma cópia do TypeScript 5 só para o script
  (`npx -p typescript@5 -p openapi-typescript …`), registrando aqui.

### 2026-12-04 — Revisão da Fase 5 (backend assíncrono)
- **Origem:** o listener after-commit + @Async chamando o mesmo método do worker com SKIP LOCKED, a transação por
  operação com isolamento de falhas, a conclusão na mesma transação da carteira, a lista de testes (I-05, I-06, I-11..I-13,
  I-16..I-21, I-23) e a T5.5 com o teste de caos vieram do humano no Checkpoint 4. As lacunas abaixo foram levantadas
  pela IA no plano da Fase 5 e aprovadas pelo humano junto com o plano. O critério (b) do caos foi esclarecido pelo
  humano: "só (a) e (b)", com (b) valendo para as operações que receberam protocolo.

| # | Lacuna | Decisão |
|---|---|---|
| D43 | "Uma transação por operação" × um SELECT de lote que trava N linhas numa transação só | Laço de "reivindicar a próxima": cada volta é uma transação com `limit 1 for update skip locked` (filtro opcional por id e lista `ignorar`), até o `batch-size`. O listener usa o mesmo método com o id |
| D44 | Exceção inesperada no meio do lote | Embrulhada em `ProcessamentoOperacaoException(operacaoId)`, rollback só dela, log ERROR, o id vai para `ignorar` e o lote segue; ela volta no ciclo seguinte. Falha fora do processamento encerra o lote sem lançar |
| D45 | Listener × testes e perfis | `app.workers.enabled` liga o agendamento e o listener; os beans dos workers existem sempre (os testes chamam `processarLote()`) |
| D46 | Executor do `@Async` | `envioImediatoExecutor` (2–4 threads, fila 100), descarta e loga na rejeição; `TaskDecorator` copia o MDC (correlationId do POST chega à Central) |
| D47 | Classificação no envio | 202 → `PENDENTE`; 422 → `REJEITADA` (fase ENVIO); retentável → nova tentativa com backoff (Retry-After respeitado); outro não retentável → `FALHA_ENVIO` imediato. `ErroIntegracao.tipo` = código do catálogo (`CENTRAL_REJEICAO:<codigo>` para rejeições) |
| D48 | Erro não retentável na consulta | Tratado como `registrarFalhaConsulta`; os limites levam a `EXPIRADA` |
| D49 | Disparo após reenvio e reconsulta | Reenvio notifica (envio imediato pelo listener); reconsulta fica para o próximo poll |
| D50 | Endpoints de ação | `POST /operacoes/{id}/reenvio` e `/reconsulta` → 202; status errado → 409 `ACAO_NAO_PERMITIDA`; id inexistente → 404 |
| D51 | Relógio nos testes da I-19 | `MutableClock` `@Primary` nos testes assíncronos; o stub da Central assina com o mesmo relógio (`RelogioAjustavel`). Sem mudança em produção |

### 2026-12-03 — Revisão da Fase 4 (backend: casos de uso síncronos e API)
- **Origem:** o comportamento do `POST /operacoes` (não chama o envio da Central, só persiste e notifica), o tratamento da
  corrida (constraint pelo nome, releitura em transação nova, `uk_parcela_ativa` → 409), o I-03 com 10 threads e o teste
  do catálogo de erros vieram do humano no Checkpoint 3. As lacunas abaixo foram levantadas pela IA no plano da Fase 4 e
  aprovadas pelo humano junto com o plano, exceto a D42, decidida pelo humano durante a T4.1.

| # | Lacuna | Decisão |
|---|---|---|
| D30 | O ArchUnit proíbe `org.springframework.dao` em `application`, então o use case não pode capturar `DataIntegrityViolationException` | O adapter de persistência captura a exceção, identifica a constraint pelo **nome** e lança `UnicidadeVioladaException(Restricao)` (Java puro, em `application.port.out`). Constraint desconhecida → relança a original |
| D31 | A unique de `idempotency_key` não tinha nome explícito | V5 renomeia para `uk_operacao_idempotency_key`, `uk_operacao_protocolo` e `uk_carteira_parcela` (sem editar a V2, por causa do checksum do Flyway) |
| D32 | Dois testes da Fase 2 esperavam a `DataIntegrityViolationException` crua | Passam a exigir `UnicidadeVioladaException` com a restrição específica (mais rígidos) |
| D33 | Ordem das validações do `POST /operacoes` | header → corpo (400) → parcelas vazias/duplicadas (422) → replay/reuso da chave (antes da Central) → autorização local (403) → agenda na Central (503/504/502) → reservada localmente (409) → inelegível ou fora da agenda (422) → insert |
| D34 | `Idempotency-Key` presente mas que não é UUID | 400 `IDEMPOTENCY_KEY_OBRIGATORIA` |
| D35 | A Central não devolve `convenioNome` na agenda | Junta com `GET /convenios` (cache de 10 min); se essa chamada falhar, propaga o erro da Central |
| D36 | Convênio inexistente no opt-in (o 404 da Central viraria 502) | Valida antes contra a lista em cache → 400 `VALIDACAO` em `convenioId` |
| D37 | `termoVersao` / `aceitoEm` | `app.termo-versao` (v1); `aceitoEm` pelo `Clock` do backend; `canal = WEB` |
| D38 | Ordenação e paginação do `GET /operacoes` | Ordenação fixa `criadaEm desc, id desc`; `size` padrão 20, máximo 100; `page >= 0`; violação ou `status` desconhecido → 400 `VALIDACAO` |
| D39 | `X-Correlation-Id` recebido | Aceito se casar com `[A-Za-z0-9-]{1,64}`; senão, gera UUID (evita log injection) |
| D40 | Rota inexistente / método não suportado | ProblemDetail padrão do Spring + `correlationId`, sem `code` |
| D41 | Origens do CORS | `app.cors.allowed-origins` (5173 e 3000); expõe `X-Correlation-Id`, `Location`, `Idempotent-Replayed` |
| D42 | Conflito: a 06 §4 manda o `GlobalExceptionHandler` (adapter web) traduzir as `CentralIntegracaoException`, que moram em `application.port.out.central` (D23), mas a regra de ArchUnit proibia o web de depender de qualquer coisa em `port.out` | **Exceção estreita** (decisão do humano): a regra continua proibindo `adapter.in.web → adapter.out / application.port.out`, exceto as classes atribuíveis a `CentralIntegracaoException`. Novas fixtures provam que a regra ainda pega um port de saída e aceita só as falhas da Central. Spec 02 atualizada |

### 2026-12-03 — Repositório fora do iCloud
- **Origem:** risco levantado pela IA na Fase 3; decidido e executado pelo humano no Checkpoint 3.
- **Contexto:** em `~/Documents` (sincronizado pelo iCloud) apareceram cópias `* 2` dentro de `target/` (239 arquivos,
  que quebraram o surefire com `TestcontainersConfiguration 5 (wrong name …)`) e no `.git` (`index 2`, `index 3`).
- **Opções:** manter em `~/Documents` e rodar `clean` sempre; excluir a pasta do iCloud; mover para fora da pasta sincronizada.
- **Decisão:** mover para `/Users/pedrocotta/dev/teste_cielo`. As cópias `* 2` foram apagadas pelo humano; `CLAUDE.md`
  e `docs/ai-usage/prompts.md` passaram a apontar para o novo caminho.
- **Impacto nas specs:** nenhum.

### 2026-12-03 — Revisão da Fase 3 (backend: cliente da Central)
- **Origem:** D22 (golden vectors), a amarração da verificação à requisição de origem, os timeouts reais e os casos do
  U-07 vieram do humano no Checkpoint 2. As demais lacunas foram levantadas pela IA no plano da Fase 3 e aprovadas pelo
  humano junto com o plano.

| # | Lacuna | Decisão |
|---|---|---|
| D22 | Interoperabilidade do HMAC sem compartilhar código | Golden vectors `hmac-test-vectors.json`, idênticos nos recursos de teste do backend e do central-mock, gerados uma vez por `scripts/gerar-hmac-vectors.sh` (openssl). Os dois `HmacSigner` passam nos mesmos vetores; teste de bytes idênticos. Garante que as duas implementações falam o mesmo contrato sem acoplar código (ADR-0003) |
| D23 | Onde ficam o port, os DTOs e as exceções da Central | `application/port/out/central/`, Java puro |
| D24 | Campo `assinatura` do envio | Calculado no client; o port recebe só os campos de negócio |
| D25 | Retry-After ausente ou inválido | Ignorado (WARN): 204 → `Pendente(base-delay da consulta)`; 429 → sem `retryAfter` |
| D26 | Status por endpoint e não previstos | Tabela da 06 §4 + 504 → Timeout; 403 com outro código → ErroCliente; 422 sem `codigo` e qualquer status não previsto → RespostaInvalida |
| D27 | Ordem da verificação da resposta | Headers presentes → janela do timestamp (±300 s) → HMAC amarrado ao `X-Signature` da própria requisição → status → desserialização → campos obrigatórios |
| D28 | Exceções de transporte | Timeout (connect/read) → Timeout; connect refused, host desconhecido, conexão fechada → Indisponível |
| D29 | `X-Correlation-Id` nos workers | Do MDC; se ausente, um UUID por chamada |

### 2026-12-03 — Revisão da Fase 2 (backend: domínio e persistência)
- **Origem:** D15 e D16 (parte) vieram de pedido do humano no Checkpoint 1 (todo método retornando
  `List<EventoOperacao>`, assinaturas com `LimitesConsulta` e `agora`). As demais lacunas foram levantadas pela IA no plano
  da Fase 2 e aprovadas pelo humano junto com o plano.

| # | Lacuna / conflito na spec 03 | Decisão |
|---|---|---|
| D15 | "Retornam o `EventoOperacao` gerado" × lista só nos métodos de consulta | Todo método retorna `List<EventoOperacao>` imutável (possivelmente vazia); `solicitar` devolve `OperacaoCriada(operacao, eventos)` |
| D16 | Domínio sem relógio, mas eventos e `atualizadaEm` precisam de instante; U-03 precisa do máximo de envio | `Instant agora` em todo método; novo `LimitesEnvio(maxTentativas)`, simétrico a `LimitesConsulta` |
| D17 | Detalhes de evento sem parâmetro (`replay`, `fase`, `httpStatus`, erro) | `ErroIntegracao`; `aceitarProtocolo(protocolo, replay, proximaConsulta, agora, limites)`; `rejeitar(motivo, FaseRejeicao, httpStatus, agora)` com origem sempre CENTRAL; `detalhe` = `Map` serializado pelo adapter |
| D18 | `REQUISICAO_DUPLICADA_IGNORADA` sem método | `registrarRequisicaoDuplicada(idempotencyKey, agora)`, em qualquer status, sem transição |
| D19 | Método no status errado sem ser transição | `TransicaoInvalidaException`; valida antes de mutar (estado intacto) |
| D20 | Diagrama `SOLICITADA → SOLICITADA` × tabela "—" | Vale a tabela; o laço é evento sem transição (nota no diagrama) |
| D21 | `ativa` e lock otimista no mapeamento | `ativa = status != REJEITADA` no mapper; o adapter atualiza a entidade gerenciada com `@Version`; `char(n)` via `columnDefinition` |

### 2026-12-03 — Frontend: ESLint + TypeScript 6.0 (T0.4)
- **Origem:** levantado pela IA durante a T0.4, decidido pelo humano.
- **Contexto:** o template atual do Vite (`create-vite` 9.4) troca o ESLint pelo **oxlint** e traz **TypeScript 7** (nativo). O `typescript-eslint` só suporta TypeScript `< 6.1`, então ESLint e TS 7 não funcionam juntos.
- **Opções:** (a) ESLint 10 + typescript-eslint com TypeScript fixado em ~6.0; (b) oxlint + TS 7, como no template (exigiria mudar a lista aprovada).
- **Decisão:** (a). Segue a lista aprovada em `02-architecture.md` e mantém o ecossistema maduro. Removidos o oxlint e o `.oxlintrc.json` do template.
- **Também registrado:** o `shadcn init` (preset radix-nova) instalou `cn` (pacote oficial do shadcn que substitui clsx + tailwind-merge), `radix-ui` (pacote único no lugar de `@radix-ui/*`) e `@fontsource-variable/geist`. A lista de dependências de ferramenta em `02` foi corrigida para refletir o que foi instalado de fato.
