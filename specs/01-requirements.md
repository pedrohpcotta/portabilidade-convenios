# 01 — Requisitos

Formato EARS. "O SISTEMA" = backend + frontend, salvo indicação. Cada requisito tem critérios de aceite (CA)
verificáveis por teste. IDs são estáveis: referencie-os em tasks, commits e testes.

---

## Requisitos Funcionais

### RF-01 — Registrar autorização (opt-in)
QUANDO o usuário informar `beneficiarioId`, escolher um `convenioId` e aceitar o termo de consentimento,
O SISTEMA DEVE registrar a autorização na Central e persistir localmente vinculada a um identificador único.

- CA-01.1: Sem `aceiteTermo = true` → 400 `ACEITE_TERMO_OBRIGATORIO`.
- CA-01.2: Sucesso → 201 com `{ id, autorizacaoCentralId, beneficiarioId, convenioId, termoVersao, aceitoEm }`.
- CA-01.3: Opt-in já existente para o mesmo par (beneficiário, convênio) → 200 com o registro existente,
  sem nova chamada à Central (idempotente por chave natural).
- CA-01.4: Persistir evidência de consentimento: `termoVersao`, `aceitoEm`, `canal` (`WEB`).
- CA-01.5: Falha na Central → erro mapeado (RF-06) e **nada** persistido localmente.

### RF-02 — Consultar agenda de descontos
QUANDO o usuário consultar a agenda de um beneficiário com ao menos uma autorização ativa,
O SISTEMA DEVE exibir as parcelas futuras com valor, data de desconto, convênio de origem, status e elegibilidade.

- CA-02.1: Sem autorização local → 403 `AUTORIZACAO_AUSENTE` (não chama a Central).
- CA-02.2: Cada parcela retorna `parcelaId, convenioId, convenioNome, valor, dataDesconto, status, credorAtual, elegivel, motivoInelegibilidade`.
- CA-02.3: Parcela é **elegível** se e somente se: `status = ABERTA`, `dataDesconto > hoje`, e não está reservada
  por uma operação ativa local. Caso contrário, `motivoInelegibilidade` ∈ {`STATUS_NAO_ABERTA`, `DATA_PASSADA`, `EM_OPERACAO_LOCAL`}.
  Quando mais de um motivo se aplica, retorna-se **o primeiro** na prioridade
  `EM_OPERACAO_LOCAL` > `STATUS_NAO_ABERTA` > `DATA_PASSADA` (ex.: parcela da nossa operação ativa, que a Central
  mostra como `EM_PORTABILIDADE`, retorna `EM_OPERACAO_LOCAL`). "Hoje" é a data em `America/Sao_Paulo`.
- CA-02.4: Agenda ordenada por `dataDesconto` asc.

### RF-03 — Iniciar operação de portabilidade
QUANDO o usuário selecionar uma ou mais parcelas elegíveis e informar a conta de recebimento de destino,
O SISTEMA DEVE criar uma operação de portabilidade e responder imediatamente, sem esperar a Central.

- CA-03.1: Header `Idempotency-Key` obrigatório (UUID) → ausente: 400 `IDEMPOTENCY_KEY_OBRIGATORIA`.
- CA-03.2: Sucesso → 202 com a operação em status `SOLICITADA` e header `Location`.
- CA-03.3: Lista de parcelas vazia, duplicada ou com parcela inelegível → 422 com código específico.
- CA-03.4: Parcela já reservada por outra operação ativa → 409 `PARCELA_EM_OUTRA_OPERACAO`.
- CA-03.5: Conta validada: `banco` 3 dígitos, `agencia` 4 dígitos, `conta` 1–12 dígitos + `-` + dígito verificador.
- CA-03.6: `credorCessionario` vem de configuração do backend, nunca do cliente.

### RF-04 — Acompanhar status da operação
ENQUANTO a operação não estiver em estado terminal, O SISTEMA DEVE acompanhar a confirmação na Central de forma
assíncrona e refletir o status atualizado ao usuário.

- CA-04.1: Status internos: `SOLICITADA, PENDENTE, CONFIRMADA, CONCLUIDA, REJEITADA, FALHA_ENVIO, EXPIRADA`
  (máquina de estados em `03-domain-model.md`).
- CA-04.2: Status exibidos ao usuário agrupados: **Pendente** (SOLICITADA, PENDENTE), **Confirmada** (CONFIRMADA, CONCLUIDA),
  **Rejeitada** (REJEITADA), **Falha** (FALHA_ENVIO, EXPIRADA).
- CA-04.3: O frontend atualiza o status sem reload (polling a cada 2 s) e para quando o status é terminal.
- CA-04.4: QUANDO a operação estiver em `FALHA_ENVIO`, O SISTEMA DEVE permitir **reenviar** (mesma chave de idempotência na Central).
- CA-04.5: QUANDO a operação estiver em `EXPIRADA`, O SISTEMA DEVE permitir **reconsultar** o status.

### RF-05 — Trilha de eventos por operação
O SISTEMA DEVE registrar e exibir, por operação, a sequência de eventos: quando foi solicitada, cada mudança de status,
cada tentativa falha de integração, e o retorno da Central (HTTP status, protocolo, motivo).

- CA-05.1: Cada evento tem `tipo, statusAnterior, statusNovo, origem (USUARIO|SISTEMA|CENTRAL), detalhe (JSON), ocorridoEm`.
  Em eventos sem mudança de status, `statusAnterior = statusNovo = status atual` (ver `03-domain-model.md` §Eventos).
- CA-05.2: Eventos exibidos em ordem cronológica na tela de detalhe.
- CA-05.3: Reenvio duplicado (replay idempotente) gera evento `REQUISICAO_DUPLICADA_IGNORADA`.

### RF-06 — Tratar rejeição e falhas de integração
SE a Central rejeitar a operação ou estiver indisponível, responder com timeout ou responder algo inesperado,
ENTÃO O SISTEMA DEVE registrar o ocorrido e exibir ao usuário uma mensagem clara com o motivo e a ação possível.

- CA-06.1: Rejeição → status `REJEITADA` com `motivoRejeicao` visível na UI e as parcelas liberadas.
- CA-06.2: Indisponibilidade/timeout em consultas síncronas (opt-in, agenda) → 503/504 com `code`
  `CENTRAL_INDISPONIVEL` / `CENTRAL_TIMEOUT`; UI exibe mensagem e botão "tentar novamente".
- CA-06.3: Resposta inesperada (corpo inválido, status não previsto, assinatura inválida) → 502 `CENTRAL_RESPOSTA_INVALIDA`.
- CA-06.4: Falhas no envio/consulta assíncronos não geram erro para o usuário imediatamente: viram eventos e retries;
  só após esgotar tentativas viram `FALHA_ENVIO`/`EXPIRADA`.

### RF-07 — Atualizar conta de recebimento após confirmação
QUANDO a Central confirmar a operação, O SISTEMA DEVE registrar as parcelas portadas na carteira do cessionário
com a conta de recebimento de destino e mover a operação para `CONCLUIDA`.

- CA-07.1: Transição `CONFIRMADA → CONCLUIDA` na mesma transação da inserção na carteira, com evento `CONTA_RECEBIMENTO_ATUALIZADA`.
- CA-07.2: Consultando a agenda depois, as parcelas aparecem com `status = PORTADA` e `credorAtual` = cessionário (efeito no mock).
- CA-07.3: Endpoint/tela de carteira lista parcelas portadas com conta (mascarada).

### RF-08 — Painel de auditoria
O SISTEMA DEVE oferecer um painel com todas as operações, filtrável por beneficiário e status, com acesso à trilha de cada uma.

- CA-08.1: Paginação (20 por página), ordenação por `criadaEm` desc.
- CA-08.2: Colunas: id curto, beneficiário, qtd. parcelas, valor total, status, protocolo, criada em, última atualização.

---

## Requisitos Não Funcionais

### RNF-01 — Integridade das mensagens (HMAC)
Toda requisição do backend à Central DEVE ser assinada com HMAC-SHA256, e toda resposta da Central DEVE ser assinada
e verificada pelo backend. Detalhes em `04-central-contract.md` §Assinatura.
- CA: assinatura inválida na requisição → Central responde 401. Assinatura inválida na resposta → backend trata como
  `CENTRAL_RESPOSTA_INVALIDA`. Timestamp fora de ±300 s → rejeitado. Comparação em tempo constante.
- CA: o corpo da operação inclui o campo `assinatura` (HMAC dos campos de negócio), validado pela Central.

### RNF-02 — Idempotência
Reenvios da mesma solicitação (rede, duplo clique, retry) NÃO DEVEM gerar operações duplicadas no backend nem na Central.
- CA: mesma `Idempotency-Key` + mesmo payload → mesma operação (200, header `Idempotent-Replayed: true`).
- CA: mesma chave + payload diferente → 422 `IDEMPOTENCY_KEY_REUTILIZADA`.
- CA: 10 requisições concorrentes com a mesma chave → exatamente 1 operação persistida.
- CA: o backend envia à Central `Idempotency-Key = operacao.id` em **todas** as tentativas; a Central devolve o mesmo protocolo.
- CA: cenário "Central processou mas a resposta se perdeu (timeout)" → retry obtém o mesmo protocolo, uma única operação na Central.

### RNF-03 — Confirmação assíncrona com retry e backoff
- CA: envio e consulta executados por workers em background, com agendamento persistido no banco (`proxima_tentativa_em`).
- CA: backoff exponencial com *full jitter*: `delay = random(0, min(cap, base × 2^tentativa))`.
- CA: `Retry-After` da Central é respeitado (delay efetivo = max(Retry-After, backoff)).
- CA: envio: base 1 s, cap 30 s, máx. 6 tentativas → `FALHA_ENVIO`. Consulta: base 2 s, cap 30 s, máx. 30 tentativas
  ou 10 min → `EXPIRADA`. Valores configuráveis.
- CA: múltiplas instâncias do backend não processam a mesma operação ao mesmo tempo (`FOR UPDATE SKIP LOCKED`).

### RNF-04 — Tratamento explícito de erros de integração
- CA: hierarquia de exceções tipadas: `CentralIndisponivelException`, `CentralTimeoutException`,
  `CentralRespostaInvalidaException`, `CentralRejeicaoException`, `CentralErroClienteException`.
- CA: classificação retentável vs. não retentável documentada em `06-integration-resilience.md` e testada.
- CA: timeouts explícitos no cliente HTTP (connect 2 s, read 3 s).

### RNF-05 — Trilha de auditoria imutável
- CA: tabela `operacao_evento` append-only; trigger no Postgres bloqueia UPDATE e DELETE (teste comprova).
- CA: toda transição de status gera evento na mesma transação.
- CA: entidade JPA de evento é `@Immutable` e sem setters.

### RNF-06 — Qualidade e manutenibilidade
- CA: arquitetura hexagonal com regras verificadas por ArchUnit.
- CA: testes automatizados para idempotência, falhas de integração e transições de estado (matriz em `08-testing.md`).
- CA: CI (GitHub Actions) executando testes de backend, mock e frontend.

### RNF-07 — Executabilidade e documentação
- CA: `docker compose up --build` sobe tudo (postgres, central-mock, backend, frontend).
- CA: README com execução, decisões, bibliotecas, simulação da Central, trade-offs e evoluções.
- CA: documentação do harness de IA em `docs/ai-usage/`.

### RNF-08 — Observabilidade mínima
- CA: `X-Correlation-Id` gerado/propagado (frontend → backend → Central) e presente nos logs.
- CA: Actuator `/actuator/health` em backend e mock.
- CA: dados bancários mascarados em logs e no painel (`*****-6`).
