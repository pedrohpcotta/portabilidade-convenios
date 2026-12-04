# 07 — Frontend

React 19 + Vite + TypeScript strict + TanStack Query v5 + React Router + shadcn/ui + Tailwind.
Idioma da UI: pt-BR. Moeda `Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })`.
`VITE_API_URL` (padrão `http://localhost:8080/api/v1`).

## Layout
Header com o nome da plataforma e navegação: **Beneficiário** · **Painel de auditoria** · **Carteira**.
Um campo "Beneficiário atual" persistido na URL (`?beneficiarioId=`), para cada tela ter link compartilhável.
No detalhe da operação, sem `?beneficiarioId`, o campo assume o beneficiário da própria operação (D69).

## Telas

### 1. Beneficiário / Opt-in — `/` (RF-01)
- Input `beneficiarioId` com botão "Buscar".
- Card "Autorizações": lista de autorizações (convênio, aceito em, versão do termo).
- Botão **"Registrar autorização"** abre um Dialog com select de convênio (`GET /convenios`), o texto curto do termo (com a versão de
  `GET /configuracao`) e um checkbox obrigatório "Autorizo a consulta da minha agenda de descontos…". Submit → `POST /autorizacoes`.
- Com ≥ 1 autorização: botão **"Ver agenda"** → `/beneficiarios/:id/agenda`.
- Dica visível em texto pequeno: "Para simular cenários use prefixos REJ, INDISP, TIMEOUT, LENTO, RECUSA, INVALIDA".

### 2. Agenda — `/beneficiarios/:id/agenda` (RF-02)
- Tabela: checkbox · convênio · data de desconto · valor · credor atual · status (badge) · elegibilidade.
- Checkbox **desabilitado** para inelegíveis, com tooltip do motivo.
- Rodapé fixo: "N parcelas selecionadas · Total R$ X" e botão **"Portar selecionadas"** (desabilitado com 0).
- Estado de erro (403 → CTA "Registrar autorização"; 503/504 → ErrorAlert com "Tentar novamente").
- Skeleton durante o carregamento.

### 3. Nova operação — `/beneficiarios/:id/operacoes/nova` (RF-03)
Recebe as parcelas selecionadas via state da rota (sem state → redireciona para a agenda).
- Resumo das parcelas e do total.
- `ContaRecebimentoForm` (react-hook-form + zod): banco (3 dígitos), agência (4), conta (`^\d{1,12}-\d$`).
- Credor cessionário exibido como informação, não editável, lido de `GET /configuracao` (D68).
- Botão **"Confirmar portabilidade"**:
  - `idempotencyKey = useRef(crypto.randomUUID())`, regenerada só se a seleção ou a conta mudarem.
  - Botão desabilitado + spinner enquanto `isPending` (primeira defesa contra o duplo clique; a defesa real é a chave).
  - Mutation com `retry: 2` para erros de rede/5xx, **sempre com a mesma chave**.
  - Sucesso (202 ou 200 replay) → navega para `/operacoes/:id`. Replay mostra o toast "Solicitação já registrada".
  - 409/422 → ErrorAlert com a mensagem mapeada e link de volta para a agenda.

### 4. Detalhe da operação — `/operacoes/:id` (RF-04, RF-05, RF-06, RF-07)
- `useQuery` com `refetchInterval: (q) => q.state.data?.terminal ? false : 2000`.
- **StatusBadge** (cores: Pendente = amarelo, Confirmada = verde, Rejeitada = vermelho, Falha = laranja).
- **OperacaoStepper**: Solicitada → Enviada à Central (protocolo) → Confirmada → Conta de recebimento atualizada.
  Em rejeição ou falha, o passo correspondente fica em vermelho.
- Cards: dados da operação, parcelas, conta (mascarada), protocolo, tentativas, próxima tentativa
  ("Nova consulta à Central em 4 s").
- **Alertas:**
  - REJEITADA → Alert destrutivo com `motivoRejeicao` traduzido (mapa em `lib/errorMessages.ts`) e o texto
    "As parcelas foram liberadas e podem ser incluídas em nova operação."
  - FALHA_ENVIO → Alert com o último erro e o botão **"Reenviar"** (`acoesDisponiveis`).
  - EXPIRADA → Alert e o botão **"Consultar novamente"**.
  - Não terminal e com o **último evento da trilha** sendo `ENVIO_TENTATIVA_FALHOU` ou `CONSULTA_FALHOU` → aviso
    discreto "Instabilidade na Central — tentando novamente automaticamente" (D67: `tentativasConsulta` também conta as
    consultas normais que voltam pendente, então "tentativas > 0" acusaria instabilidade numa operação saudável).
- **EventTimeline**: lista vertical com ícone por origem (usuário/sistema/central), tipo traduzido, transição
  `A → B`, horário (HH:mm:ss) e o `detalhe` expansível (JSON formatado, para mostrar "o retorno da Central").

### 5. Painel de auditoria — `/auditoria` (RF-08)
- Filtros: beneficiário (texto) e status (multi-select pelos 7 status internos).
- Tabela paginada (20) com as colunas do CA-08.2. Linha clicável abre o detalhe.
- Polling leve (`refetchInterval: 5000`) para ver as mudanças ao vivo durante a demo.

### 6. Carteira — `/carteira` (RF-07)
- Lista de parcelas portadas do beneficiário atual, com conta de recebimento mascarada e a data de inclusão.

## Camada de API (`src/api/client.ts`)
- Tipos gerados do OpenAPI do backend (`npm run gen:api` → `src/api/schema.d.ts`, D52); `src/api/types.ts` só cria
  aliases. Nenhum DTO é redigitado.
- Wrapper de `fetch` que adiciona `X-Correlation-Id` (UUID por requisição) e `Content-Type`.
- Erro HTTP → lança `ApiError { status, code, title, detail, correlationId, errors }`, lido do ProblemDetail.
- Erro de rede (`TypeError`) → `ApiError { status: 0, code: 'REDE_INDISPONIVEL' }`.
- `lib/errorMessages.ts`: mapa `code → mensagem amigável pt-BR` (todos os códigos de `05-backend-api.md` e os motivos de
  rejeição da Central). Fallback: `detail` do ProblemDetail.
- ErrorAlert mostra o `correlationId` em texto pequeno ("Código para suporte: …"), o que ajuda na apresentação.

## Tratamento global
- `QueryClient` com `retry` desabilitado para 4xx e até 2 tentativas para 5xx/rede.
- Toast global (sonner) para erros de mutation sem tratamento local.
- ErrorBoundary na raiz das rotas.

## Testes (Vitest + RTL + MSW)
Ver `08-testing.md` §Frontend.
