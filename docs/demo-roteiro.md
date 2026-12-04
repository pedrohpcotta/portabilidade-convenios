# Roteiro de demonstração (~10 min)

Seis cenários, do caminho feliz às falhas da Central. Cada um traz o que fazer na tela, o que o público deve ver e os
pontos técnicos a citar. Os cenários com prefixo no `beneficiarioId` são determinísticos no mock
(`specs/04-central-contract.md` §Cenários determinísticos).

## Preparação (antes de começar, fora do tempo)

```bash
docker compose up -d postgres
./mvnw -pl central-mock spring-boot:run      # 8081
./mvnw -pl backend spring-boot:run           # 8080
cd frontend && npm run dev                   # 5173

# Caminho feliz previsível: desliga as falhas e a rejeição aleatórias do mock (os prefixos continuam valendo).
curl -s -X PUT localhost:8081/admin/simulacao -H 'Content-Type: application/json' \
  -d '{"habilitada":false,"taxaIndisponibilidade":0.1,"taxaTimeout":0.05,"taxaTimeoutAposProcessar":0.05,
       "taxaRespostaInvalida":0.03,"taxaRejeicao":0.2,"latenciaMinMs":3000,"latenciaMaxMs":10000,"duracaoTimeout":"PT5S"}'
```

- Abra duas abas: http://localhost:5173 (a demo) e http://localhost:5173/auditoria (o painel ao vivo).
- Use beneficiários **novos** a cada ensaio (ex.: troque os dígitos finais). A agenda do mock fica em memória, e uma
  parcela já portada não volta a ser elegível.
- Para restaurar o mock no fim: `curl -s -X POST localhost:8081/admin/simulacao/reset`.

## 1. Caminho feliz (2 min) — beneficiário `11122233344`

**Na tela:**
1. Em **Beneficiário**, busque `11122233344`. O estado vazio aparece ("nenhuma autorização"), e a URL ganha
   `?beneficiarioId=`.
2. **Registrar autorização**: escolha o convênio e tente **Autorizar** sem marcar o aceite (erro no campo). Marque o
   aceite e envie. O toast de sucesso aparece, e a autorização entra na lista.
3. **Ver agenda**: passe o mouse no ⓘ de uma parcela inelegível (se houver) e marque duas elegíveis. O rodapé soma o
   total.
4. **Portar selecionadas**: confira o resumo e o credor cessionário, preencha a conta (`341`, `1234`, `56789-0`) e
   clique em **Confirmar portabilidade**.
5. No detalhe, o stepper avança sozinho (Solicitada → Enviada, com protocolo → Confirmada → Conta atualizada) em
   3–10 s, e o badge vai de **Pendente** para **Confirmada**.
6. Mostre a **Trilha de auditoria** e abra "Ver retorno" do "Central aceitou a solicitação".

**Pontos técnicos:**
- **Idempotency-Key gerada no front** (`useRef`), igual enquanto seleção e conta não mudam, então duplo clique ou
  retry de rede não criam outra operação (D57/D58, testes F-02 e F-03).
- **HMAC** em toda chamada à Central (`X-Signature`), e o backend **verifica a assinatura da resposta** antes de usá-la
  (RNF-01).
- **Envio imediato + worker com `FOR UPDATE SKIP LOCKED`**: o POST responde 202 e um executor envia logo depois do
  commit. Se ele perder a vez, o worker de envio pega no próximo ciclo, e duas instâncias nunca pegam a mesma
  operação.
- A UI faz **polling de 2 s** até `terminal = true`, e para sozinha.

## 2. Rejeição da Central (1 min) — `REJ11122233344`

**Na tela:** repita autorização, agenda e confirmação com `REJ11122233344` (dá para trocar o beneficiário no campo do
header). Em poucos segundos aparece o alerta vermelho:
- "Portabilidade rejeitada pela Central", com o motivo traduzido (margem consignável insuficiente);
- "As parcelas foram liberadas e podem ser incluídas em nova operação".

No stepper, **Enviada à Central** está concluída (com protocolo) e **Confirmada pela Central** aparece como
**Falhou**: a rejeição veio **na consulta**. Volte à agenda: as parcelas estão elegíveis de novo.

**Pontos técnicos:** rejeição na consulta × no envio (o prefixo `RECUSA` recusa já no POST, com o stepper vermelho em
"Enviada"). Motivos da Central traduzidos num mapa testado contra o schema (`MotivoRejeicao`). A reserva das parcelas
é liberada só em `REJEITADA`.

## 3. Central fora do ar e Reenviar (2 min) — `INDISP11122233344`

**Na tela:** confirme uma operação com `INDISP11122233344`. Logo aparecem:
- "Instabilidade na Central — tentando novamente automaticamente";
- "Novo envio à Central em X s": backoff exponencial com *full jitter*, então o teto dobra a cada falha (1, 2, 4, 8 e
  16 s) e o atraso é sorteado entre 0 e esse teto (a contagem nem sempre cresce, e é proposital: evita que muitas
  operações retentem juntas);
- a trilha acumulando "Tentativa de envio à Central falhou".

Depois da 6ª tentativa (~25 s; varia pelo sorteio), o status vai a **Falha** (laranja), com o alerta "A Central de Convênios ficou
indisponível em todas as tentativas de envio" e o botão **Reenviar**. Clique: o status volta a **Pendente**
(Solicitada), a trilha ganha "Reenvio solicitado pelo usuário" e o polling recomeça (com `INDISP` vai falhar de novo,
e é o esperado).

**Pontos técnicos:**
- Backoff exponencial com teto e jitter, e **falhas transitórias não viram erro para o usuário**: o worker insiste sozinho.
- `FALHA_ENVIO` mantém as parcelas reservadas.
- O reenvio usa **a mesma Idempotency-Key** na Central: se algum envio anterior tivesse chegado lá, a Central devolve o
  mesmo protocolo.
- As ações vêm de `acoesDisponiveis` (o backend decide), e a tela revalida a trilha depois da ação.

## 4. Timeout após processar (1,5 min) — `TIMEOUT11122233344`

**Na tela:** confirme com `TIMEOUT11122233344`. O primeiro envio fica sem resposta (o mock processa e dorme 5 s, mais
que o read-timeout de 3 s). A trilha mostra "Tentativa de envio à Central falhou · Central não respondeu a tempo". No
retry, "Central aceitou a solicitação" traz o resumo **"A Central já tinha esta Idempotency-Key (replay=true) e devolveu
o mesmo protocolo"**. Abra "Ver retorno": `"replay": true`. A operação conclui normalmente.

**Pontos técnicos:** o caso que justifica a idempotência ponta a ponta. Sem a chave, o retry criaria **duas
portabilidades** na Central. Com ela, o backend recebe o mesmo protocolo e registra o replay na trilha. Nada é perdido
nem duplicado.

## 5. Central lenta: polling e backoff da consulta (2 min) — `LENTO11122233344`

**Na tela:** confirme com `LENTO11122233344` e **deixe a aba da auditoria visível** ao lado.
- O detalhe fica em **Pendente** por 60–90 s (o mock confirma aos 60 s; o resto é a espera até a consulta seguinte).
  "Nova consulta à Central em X s" conta para trás; o intervalo segue o backoff com jitter (teto de 2, 4, 8, 16 e 30 s)
  e respeita o `Retry-After` que a Central devolve. As consultas aparecem em "Consultas à Central".
- Abra o DevTools → Network: um `GET /operacoes/{id}` a cada 2 s, que **para** quando a operação conclui.
- Na auditoria (polling de 5 s), filtre por status **Pendente na Central** e veja a linha mudar para **Confirmada**
  sem recarregar.
- Ao concluir, abra **Carteira**: a parcela portada aparece com a conta mascarada e o link para a operação.

**Pontos técnicos:** a UI nunca bloqueia esperando a Central. O processamento é assíncrono (202 + workers), e o
"pendente" é um estado legítimo. São dois ritmos: o polling da UI (fixo, 2 s) e as consultas do backend (backoff,
com prazo máximo de 10 min, depois do qual a operação vai a `EXPIRADA` com **Consultar novamente**).

## 6. Resposta com assinatura inválida (1 min) — `INVALIDA11122233344`

**Na tela:** confirme com `INVALIDA11122233344`. A trilha mostra duas vezes "Consulta à Central falhou · resposta
inválida da Central", com o aviso de instabilidade, e depois "Central confirmou a portabilidade".

**Pontos técnicos:** **HMAC nos dois sentidos**. A resposta com assinatura errada é **descartada** e tratada como falha
transitória (nunca aplicada ao estado), e a consulta seguinte, válida, confirma. Comparação em tempo constante e
timestamp em ±300 s.

## Fechamento (30 s) — painel de auditoria

Na auditoria, marque **Rejeitada** e **Falha no envio**: aparecem as operações da demo. Abra uma e mostre a trilha.

**Pontos técnicos:**
- **Trilha append-only**: um trigger no Postgres recusa `UPDATE`/`DELETE` em `operacao_evento` (mostre
  `backend/src/main/resources/db/migration/V3__operacao_evento.sql` e o teste I-22; não rode um UPDATE ao vivo).
- Todo status persistido tem um evento correspondente (invariante I-23, conferida nos testes de integração).
- `correlationId` em cada requisição e nos logs, mostrado no "Código para suporte" dos erros.

---

## Resultado da execução (2026-12-04, stack local, falhas aleatórias desligadas)

Executado no Chrome contra backend, mock e frontend reais, cada cenário pela UI (opt-in → agenda → nova operação →
detalhe).

| # | Beneficiário | Resultado | Tempo até o final |
|---|---|---|---|
| 1 | `11122233344` | Estado vazio, erro do aceite, toast, tooltip de inelegível, total R$ 662,12. Pendente com protocolo em < 1 s (envio imediato), **Concluída**. Polling parou: 0 GET em ~20 s depois do terminal. "Ver retorno" abriu com Tab + Enter. | 12 s |
| 2 | `REJ11122233344` | **Rejeitada**, "Margem consignável insuficiente", "parcelas liberadas", stepper com falha em "Confirmada pela Central" ("na consulta"). A parcela voltou a ser elegível na agenda. | 5 s |
| 3 | `INDISP11122233344` | Aviso de instabilidade e "Novo envio à Central em 13 s" na 5ª tentativa; **Falha** com o alerta e Reenviar. Reenviar: toast, volta a Solicitada, trilha com "Reenvio solicitado pelo usuário", polling retomado. | 24 s até a falha |
| 4 | `TIMEOUT11122233344` | Tentativa 1 "Central não respondeu a tempo"; retry com **replay=true** e o mesmo protocolo; **Concluída**. | 7 s |
| 5 | `LENTO11122233344` | 21 GETs de polling (a cada 2 s) e 0 depois do terminal; auditoria mudou de Pendente para **Confirmada/Concluída** sozinha; parcela na Carteira. | 90 s |
| 6 | `INVALIDA11122233344` | Duas "Consulta à Central falhou · resposta inválida da Central", depois **Concluída**. | 8 s |
| — | Auditoria | Filtro Rejeitada + Falha no envio na URL (`status=REJEITADA&status=FALHA_ENVIO`), operações da demo listadas. Sem erros no console. | — |

**O que a execução corrigiu neste roteiro:** os tempos do `INDISP` (~25 s, não ~35 s) e do `LENTO` (60–90 s), e a
descrição do backoff, que tem *full jitter* (a contagem não cresce sempre). **Limitação observada:** no detalhe
(`/operacoes/:id`) o campo "Beneficiário atual" do header fica vazio, porque a rota não carrega o beneficiário na URL.
