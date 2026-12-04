# 08 — Estratégia de Testes

## Pirâmide
| Nível | Ferramentas | Foco |
|---|---|---|
| Unitário (backend) | JUnit 5, AssertJ | domínio puro: máquina de estados, backoff, hash canônico, HMAC, mapeamento de erros |
| Arquitetura | ArchUnit | regras hexagonais |
| Integração (backend) | @SpringBootTest, Testcontainers Postgres, WireMock, Awaitility | idempotência, workers, falhas, trigger, SKIP LOCKED |
| Mock da Central | @SpringBootTest/MockMvc | HMAC, idempotência, ciclo assíncrono, cenários |
| Frontend | Vitest, RTL, user-event, MSW | seleção, idempotency key, polling, mensagens de erro |
| Smoke E2E | script `scripts/smoke.sh` (curl + jq) contra o docker compose | fluxo feliz + 1 rejeição |

Perfil `test` do backend: `poll-interval: 100ms`, `base-delay: 50ms`, `max-delay: 200ms` e `Clock` controlável
(`MutableClock` de teste) quando o teste depender de prazo. Os workers podem ser desligados por propriedade
(`app.workers.enabled=false`) nos testes que chamam os use cases diretamente.

WireMock: um helper `CentralStub` que gera respostas **assinadas corretamente** (reusa o `HmacSigner`), com
métodos como `agendaRetorna(...)`, `envioAceita(protocolo)`, `envioFalha(503)`, `envioTimeoutDepoisAceita(protocolo)`,
`statusPendente(retryAfter)`, `statusConfirmada()`, `respostaComAssinaturaInvalida()`, `respostaAssinadaParaOutraRequisicao()`.

**Golden vectors de HMAC (D22):** `hmac-test-vectors.json`, idêntico em `backend/src/test/resources` e
`central-mock/src/test/resources`, gerado por `scripts/gerar-hmac-vectors.sh` (openssl). Casos: GET sem corpo, POST com
corpo e `Idempotency-Key`, path com query string, resposta 401 assinada com `""` e campo `assinatura` da operação. Os dois
`HmacSigner` (sem código compartilhado) passam nos mesmos vetores, e um teste do backend garante que os dois arquivos
são idênticos byte a byte.
A assinatura da resposta depende do `X-Signature` da requisição. Use um `ResponseTransformer`/extension do WireMock
para assinar dinamicamente.

## Casos obrigatórios

### Backend — Unitários
- **U-01** `StatusOperacaoTest`: parametrizado com **todos os 49 pares** (de, para); permitido ⇔ tabela de `03-domain-model.md`.
- **U-02** `OperacaoTest`: cada método de comportamento gera o evento correto (tipo, statusAnterior, statusNovo);
  transição inválida lança `TransicaoInvalidaException` e **não** altera o estado.
- **U-03** `OperacaoTest`: `registrarFalhaEnvio` na 6ª tentativa leva a `FALHA_ENVIO`; não retentável leva direto.
- **U-04** `BackoffPolicyTest`: o delay nunca passa do cap; cresce exponencialmente (teto); é determinístico com seed.
- **U-05** `RequestHashTest`: ordem das parcelas não altera o hash; mudar a conta altera.
- **U-06** `HmacSignerTest`: vetor conhecido; corpo adulterado falha; timestamp fora da janela falha; comparação em tempo constante (uso de `MessageDigest.isEqual`).
- **U-07** `CentralErrorMapperTest`: cada linha da tabela de `06-integration-resilience.md` §4 vira a exceção e a retentabilidade corretas.
- **U-08** `ElegibilidadeTest`: as três regras de inelegibilidade e a prioridade quando mais de uma se aplica
  (`EM_OPERACAO_LOCAL` > `STATUS_NAO_ABERTA` > `DATA_PASSADA`); `dataDesconto == hoje` é inelegível (`DATA_PASSADA`),
  com "hoje" em `America/Sao_Paulo`.

### Backend — Arquitetura
- **A-01** `ArchitectureTest`: as regras de `02-architecture.md` §Regras de dependência.

### Backend — Integração (Testcontainers + WireMock)
**Idempotência (RNF-02)**
- **I-01** mesma chave e payload 2× → 1 operação; a 2ª resposta é 200 com `Idempotent-Replayed: true`; existe o evento `REQUISICAO_DUPLICADA_IGNORADA`.
- **I-02** mesma chave e payload diferente → 422 `IDEMPOTENCY_KEY_REUTILIZADA`.
- **I-03** 10 threads concorrentes com a mesma chave (`ExecutorService` + `CountDownLatch`) → `count(operacao) == 1`; todas as respostas têm o mesmo `id`.
- **I-04** chaves diferentes com a mesma parcela → a 2ª recebe 409 `PARCELA_EM_OUTRA_OPERACAO`.
- **I-05** Central com timeout na 1ª chamada e 202 na 2ª → operação `PENDENTE` com protocolo; WireMock verifica que **todas** as chamadas usaram o mesmo `Idempotency-Key` (= operacao.id).
- **I-06** reenvio manual após `FALHA_ENVIO` usa o mesmo `Idempotency-Key`.

**Falhas de integração (RNF-04, RF-06)**
- **I-07** agenda com a Central em 503 → 503 `CENTRAL_INDISPONIVEL`.
- **I-08** agenda com delay > read-timeout → 504 `CENTRAL_TIMEOUT`.
- **I-09** agenda com assinatura de resposta inválida → 502 `CENTRAL_RESPOSTA_INVALIDA`.
- **I-10** agenda com JSON malformado → 502.
- **I-11** envio sempre 503 → após `max-tentativas`: `FALHA_ENVIO`, com N eventos `ENVIO_TENTATIVA_FALHOU` + 1 `ENVIO_FALHOU_DEFINITIVO`.
- **I-12** envio 400 → `FALHA_ENVIO` imediato (1 tentativa).
- **I-13** envio 422 `PARCELA_INDISPONIVEL` → `REJEITADA` (fase ENVIO); parcelas liberadas (nova operação com a mesma parcela é aceita).
- **I-14** opt-in com a Central fora → nada persistido.
- **I-15** requisição sem assinatura válida é rejeitada pelo **mock** (teste no módulo central-mock).

**Transições e assíncrono (RNF-03, RF-04, RF-07)**
- **I-16** fluxo feliz: 202 → 204 (Retry-After 1) ×2 → 200 CONFIRMADA ⇒ `CONCLUIDA`, carteira com as parcelas, eventos na ordem
  `OPERACAO_SOLICITADA, ENVIO_ACEITO, OPERACAO_CONFIRMADA, CONTA_RECEBIMENTO_ATUALIZADA`.
- **I-17** 200 REJEITADA → `REJEITADA` com motivo; parcelas liberadas; carteira vazia.
- **I-18** `Retry-After` respeitado: `proximaTentativaEm >= agora + retryAfter`.
- **I-19** consulta sempre 204 até estourar o prazo (MutableClock) → `EXPIRADA`; `reconsulta` volta para `PENDENTE`.
- **I-20** reenviar em status diferente de `FALHA_ENVIO` → 409 `ACAO_NAO_PERMITIDA`.
- **I-21** dois workers concorrentes (duas chamadas paralelas do método de batch) → cada operação é enviada **uma** vez (WireMock `verify(1, ...)`).

**Auditoria (RNF-05)**
- **I-22** `UPDATE operacao_evento ...` e `DELETE ...` via `JdbcTemplate` lançam exceção (trigger).
- **I-23** todo status persistido tem um evento correspondente (invariante verificada ao fim de I-16, I-17 e I-19).

### Central mock
- **M-01** HMAC: requisição válida passa; corpo adulterado → 401; timestamp velho → 401; resposta assinada corretamente.
- **M-02** idempotência: mesma chave → mesmo protocolo + `Idempotent-Replayed`; corpo diferente → 422.
- **M-03** ciclo: 202 → 204 com Retry-After → (após latência) 200 com resultado; parcelas mudam de status.
- **M-04** cenários determinísticos REJ, INDISP, TIMEOUT, RECUSA, INVALIDA.
- **M-05** agenda determinística: mesmo beneficiário gera a mesma agenda; só convênios autorizados; 403 sem autorização.
- **M-06** `assinatura` de operação inválida → 422.

### Frontend
- **F-01** Agenda: inelegíveis com checkbox desabilitado; total soma só as selecionadas.
- **F-02** Nova operação: duplo clique em "Confirmar" → MSW recebe **1** requisição (ou várias, todas com a **mesma** `Idempotency-Key`).
- **F-03** Retry após 503 reusa a mesma chave.
- **F-04** Detalhe: polling para quando `terminal = true` (MSW devolve PENDENTE ×2 e depois CONCLUIDA; contar as requisições).
- **F-05** REJEITADA exibe o motivo traduzido; FALHA_ENVIO exibe o botão Reenviar, que chama o endpoint.
- **F-06** Erro 503 na agenda mostra a mensagem amigável e o botão "Tentar novamente".
- **F-07** Validação do formulário de conta (zod).

## Matriz de rastreabilidade

| Requisito | Testes |
|---|---|
| RF-01 | I-14, M-05, (unit de use case) |
| RF-02 | U-08, I-07..I-10, F-01, F-06 |
| RF-03 | I-01..I-04, F-02, F-07 |
| RF-04 | U-01..U-03, I-16..I-20, F-04 |
| RF-05 | I-01, I-11, I-16, I-23 |
| RF-06 | U-07, I-07..I-13, F-05, F-06 |
| RF-07 | I-16, I-17 |
| RF-08 | (teste de controller de listagem com filtros) |
| RNF-01 | U-06, I-09, I-15, M-01, M-06 |
| RNF-02 | U-05, I-01..I-06, M-02, F-02, F-03 |
| RNF-03 | U-04, I-11, I-16, I-18, I-19, I-21 |
| RNF-04 | U-07, I-07..I-13 |
| RNF-05 | U-02, I-22, I-23 |
| RNF-06 | A-01 |
