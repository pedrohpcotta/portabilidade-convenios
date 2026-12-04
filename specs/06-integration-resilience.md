# 06 — Integração e Resiliência

## 1. Idempotência em duas camadas (RNF-02, ADR-0004)

### Camada 1 — Frontend → Backend
1. O frontend gera **uma** `Idempotency-Key` (UUID v4) quando a tela de confirmação monta (`useRef`).
   Duplo clique, retry automático do TanStack Query ou reenvio manual usam **a mesma chave**.
   A chave só é regenerada se o usuário alterar a seleção de parcelas ou a conta.
2. `IniciarPortabilidadeUseCase`:
   ```
   hash = requestHash(payload)
   existente = repo.findByIdempotencyKey(key)
   se existente:
       se existente.requestHash == hash → registra evento REQUISICAO_DUPLICADA_IGNORADA; retorna (replay=true)
       senão → 422 IDEMPOTENCY_KEY_REUTILIZADA
   valida autorização local, parcelas (agenda ao vivo), elegibilidade
   try:
       transação { insert operacao + operacao_parcela + evento OPERACAO_SOLICITADA }
   catch DataIntegrityViolation:
       se violou uk idempotency_key → (corrida de requisições concorrentes) relê por key e aplica a regra do replay
       se violou uk_parcela_ativa → 409 PARCELA_EM_OUTRA_OPERACAO
   notificador.operacaoSolicitada(id)   # NotificadorOperacaoPort, dentro da transação
       → o adapter publica OperacaoSolicitada; o listener AFTER_COMMIT dispara o envio imediato (otimização de latência)
   ```
   A unicidade é garantida **pelo banco** (unique constraint), não por `if` em memória. É isso que resolve a corrida.
   A violação é identificada pelo nome da constraint.

### Camada 2 — Backend → Central
- O backend envia `Idempotency-Key: {operacao.id}` em **toda** tentativa de envio, inclusive nos reenvios manuais.
- A Central mantém `idempotencyKey → (requestHash, protocolo)`. O replay devolve o mesmo protocolo.
- Cenário crítico: a Central processou, mas a resposta se perdeu (timeout). O backend registra a falha retentável e
  tenta de novo, a Central devolve o mesmo protocolo e a operação fica única nos dois lados. Coberto por teste com WireMock
  (primeira chamada com delay maior que o timeout, segunda com 202, mesmo protocolo) e pelo cenário `TIMEOUT` do mock.

## 2. Workers assíncronos (RNF-03, ADR-0005)

Padrão *outbox-like*: o estado da fila é a própria tabela `operacao` (`status` + `proxima_tentativa_em`).
Nada fica só em memória, e um restart retoma de onde parou.

### Seleção com lock
```sql
select * from operacao
where status = :status and proxima_tentativa_em <= :agora
order by proxima_tentativa_em
limit :batch
for update skip locked
```
Cada operação é processada **numa transação própria**, nesta ordem: lock da linha, chamada HTTP, atualização de
estado + evento, commit. Na implementação (D43), o lote é um laço de "reivindicar a próxima": cada volta é uma
transação com `limit 1 for update skip locked` (mais `and id = :id` no envio imediato e `and id not in (:ignorar)` para
não repetir uma operação no mesmo lote), até `batch-size` voltas ou até não sobrar linha livre.

**Falha inesperada (D44):** uma exceção que não é falha classificada da Central desfaz só a transação daquela operação
(o estado não muda, então não há status sem evento). O worker loga ERROR, pula a operação neste lote e segue com as
outras; ela volta no ciclo seguinte. Uma falha fora do processamento (ex.: banco fora ao reivindicar) encerra o lote
sem lançar. Manter a transação aberta durante a chamada HTTP (até 3 s) é um trade-off aceito para
ter exclusão mútua simples. A alternativa, um lease com coluna `processando_ate`, fica documentada como evolução.

### `EnvioOperacaoWorker` (`@Scheduled(fixedDelay = poll-interval)`)
Para cada `SOLICITADA` vencida → `EnviarOperacaoUseCase`:
- 202 → `aceitarProtocolo(protocolo, agora, limitesConsulta)` (`prazoConsultaAte = agora + prazo-maximo`), `proximaTentativaEm = agora + base-delay consulta`.
- 422 da Central → `rejeitar(motivo, fase=ENVIO)` (rejeição síncrona) e libera as parcelas.
- Erro retentável → `tentativasEnvio++`; se `< max` → `proximaTentativaEm = agora + backoff(tentativas)`;
  senão → `FALHA_ENVIO`.
- Erro não retentável (400/401/404, ou rejeição que não é 422, como o 403 de autorização) → `FALHA_ENVIO` imediato (D47).
- `Retry-After` (429/503) → `proximaTentativaEm = agora + max(retryAfter, backoff)`.

Também é disparado logo após o commit da criação, para o caminho feliz não esperar o próximo ciclo:
1. `IniciarPortabilidadeUseCase` chama `NotificadorOperacaoPort.operacaoSolicitada(operacaoId)` dentro da transação.
2. `SpringNotificadorOperacaoAdapter` (`adapter/out/notificacao`) publica o record `OperacaoSolicitada(operacaoId)`
   (definido em `application/port/out`) via `ApplicationEventPublisher`.
3. Um listener em `adapter/in/scheduler` (`@TransactionalEventListener(AFTER_COMMIT)` + `@Async`) chama o mesmo
   método do worker, filtrando pelo id.

Assim `application` não depende de `org.springframework.context` e a regra do ArchUnit fica como está.
O reenvio manual (`POST /operacoes/{id}/reenvio`) passa pelo mesmo caminho: grava `REENVIO_SOLICITADO` e notifica
dentro da transação, e o listener envia depois do commit. A reconsulta não notifica: deixa `proximaTentativaEm = agora`
e o worker de consulta pega no próximo poll (D49).

O agendamento e o listener só existem com `app.workers.enabled=true` (D45). O listener roda no executor
`envioImediatoExecutor` (2–4 threads, fila 100): se o executor estiver cheio, a tarefa é descartada e o scheduler envia
no próximo ciclo. O MDC de quem disparou segue para a thread, então o `correlationId` do POST chega à Central (D46).
O lock `SKIP LOCKED` evita processamento duplo entre o listener e o scheduler.

### `ConsultaStatusWorker`
Para cada `PENDENTE` vencida → `ConsultarStatusOperacaoUseCase`:
- 200 CONFIRMADA → `confirmar()` e, **na mesma transação**, `ConcluirOperacaoUseCase`: insere na carteira e chama `concluir()`.
- 200 REJEITADA → `rejeitar(motivo, fase=CONSULTA)` e libera as parcelas.
- 204 + Retry-After → `registrarConsultaPendente(agora + max(retryAfter, backoff(tentativas)))`.
- Erro retentável → `registrarFalhaConsulta` com backoff. Erro **não retentável** (400/401/404) tem o mesmo tratamento,
  logado como ERROR (D48): os limites levam a operação a `EXPIRADA`, e o usuário pode reconsultar.
- Falha ao gravar na carteira desfaz a transação inteira, inclusive o `confirmar()`: a operação continua `PENDENTE`
  e a próxima consulta tenta de novo (D44).
- **Nos dois casos acima** (204 e erro retentável), o agregado verifica os limites depois de incrementar
  `tentativasConsulta`: se `tentativasConsulta >= max` ou `agora > prazoConsultaAte` → `EXPIRADA` com evento
  `OPERACAO_EXPIRADA`. Um 204 dentro dos limites não gera evento.

## 3. Backoff (`domain/shared/BackoffPolicy`)
```java
record BackoffPolicy(Duration base, Duration max) {
  Duration delay(int tentativa, RandomGenerator rnd) {
    long teto = Math.min(max.toMillis(), base.toMillis() * (1L << Math.min(tentativa, 20)));
    return Duration.ofMillis(rnd.nextLong(teto + 1));   // full jitter
  }
}
```
O `RandomGenerator` é injetável, para os testes serem determinísticos.
Com `Retry-After`: `efetivo = max(retryAfter, delay)`.

## 4. Cliente da Central (`adapter/out/central`)
- `RestClient` sobre `JdkClientHttpRequestFactory` com connect-timeout de 2 s e read-timeout de 3 s.
- Um `ClientHttpRequestInterceptor` assina a requisição (HMAC) e propaga `X-Correlation-Id`.
- A resposta é lida como `byte[]`. A assinatura é verificada **antes** da desserialização. Depois disso, o JSON é
  desserializado e os campos obrigatórios são validados (ex.: `protocolo` não vazio).
- **Verificação da resposta (D27)**, em **toda** resposta, inclusive de erro, nesta ordem: (1) `X-Signature` e
  `X-Timestamp` presentes; (2) `X-Timestamp` dentro de ±`app.central.clock-skew-tolerance` (anti-replay); (3) HMAC
  amarrado ao `X-Signature` **da própria requisição**. O interceptor que assina é o mesmo que verifica, então a amarração
  vale por construção. Só depois vêm o status, a desserialização e os campos obrigatórios.
- **`X-Correlation-Id` (D29):** vem do MDC (`correlationId`); fora de requisição web (workers), é gerado um UUID por chamada.
- **Campo `assinatura` do envio (D24):** calculado pelo client com o mesmo `HmacSigner`/secret. O port recebe só os campos
  de negócio.
- **Port e exceções (D23):** `application/port/out/central/` (`CentralConveniosPort`, records de entrada e saída, `StatusCentral`
  sealed e a hierarquia `CentralIntegracaoException`), tudo Java puro.

### Mapeamento de erros → exceções tipadas (RNF-04)

| Situação | Exceção | Retentável? | HTTP p/ frontend (chamadas síncronas) |
|---|---|---|---|
| Connection refused / unknown host / 503 / 502 / 500 | `CentralIndisponivelException` | ✅ | 503 `CENTRAL_INDISPONIVEL` |
| Read/connect timeout | `CentralTimeoutException` | ✅ | 504 `CENTRAL_TIMEOUT` |
| 429 | `CentralIndisponivelException` (com retryAfter) | ✅ | 503 |
| Assinatura de resposta inválida, JSON malformado, campo obrigatório ausente, status não previsto | `CentralRespostaInvalidaException` | ✅ (no máx. as tentativas configuradas) | 502 `CENTRAL_RESPOSTA_INVALIDA` |
| 422 com código de negócio | `CentralRejeicaoException(codigo, mensagem)` | ❌ | mapeado por caso (ex.: na criação → 422 `PARCELA_INELEGIVEL`) |
| 400 / 401 / 404 inesperados | `CentralErroClienteException` | ❌ | 502 (é bug ou configuração nossa; logar como ERROR) |
| 403 `AUTORIZACAO_NAO_ENCONTRADA` | `CentralRejeicaoException` | ❌ | 403 `AUTORIZACAO_AUSENTE` |

Todas estendem `CentralIntegracaoException` (sealed) com `boolean retentavel()`, `Integer httpStatus()`,
`Optional<Duration> retryAfter()`. O `GlobalExceptionHandler` traduz para `ProblemDetail`.

**Detalhes do mapeamento (D25, D26, D28):**
- Status esperados por endpoint: `GET /convenios` 200 · `POST /autorizacoes` 201 · agenda 200 · envio 202 · status 200 ou 204.
- **504** → `CentralTimeoutException` (retentável). 403 com código diferente de `AUTORIZACAO_NAO_ENCONTRADA` →
  `CentralErroClienteException`. 422 sem `codigo` legível → `CentralRespostaInvalidaException`.
- Qualquer outro status (2xx inesperado, 3xx, 418…) → "status não previsto" → `CentralRespostaInvalidaException`.
- Transporte: `HttpTimeoutException` (connect ou read) → `CentralTimeoutException`; `ConnectException`, host
  desconhecido ou conexão fechada → `CentralIndisponivelException`.
- `Retry-After` ausente, não numérico, negativo ou em formato de data é **ignorado** (WARN). No 204, o resultado é
  `Pendente(app.consulta.base-delay)`; no 429, `retryAfter()` vazio. O status continua válido.

## 5. Concorrência e consistência
- Lock otimista (`@Version`) em `Operacao` como defesa adicional contra atualizações concorrentes.
  Os comandos do usuário (reenviar/reconsultar) também passam pelo lock pessimista do worker, via `findByIdForUpdate`.
- O índice único parcial `uk_parcela_ativa` impede que a mesma parcela entre em duas operações ativas, mesmo sob corrida.
- O evento e a mudança de status são gravados na mesma transação. Não existe status sem evento.
