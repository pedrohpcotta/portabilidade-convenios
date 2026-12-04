# Harness de IA — como a IA foi usada para construir esta solução

O desafio avalia **como** a IA foi usada. Esta pasta documenta o processo de ponta a ponta: specs, decisões,
prompts, restrições e os resultados que orientaram a implementação.

## Princípio: Spec-Driven Development (SDD) com humano no controle

```
 Desafio (PDF)
     │  leitura e análise com IA (Claude, chat)
     ▼
 Decisões do humano  ──────────────▶ decisions-log.md
     │  (stack, mock, front, formato)
     ▼
 Specs + ADRs + CLAUDE.md + tasks.md   ◀── revisão humana
     │
     ▼
 Claude Code executa fase a fase  ──▶ session-log.md
     │  TDD nos pontos críticos, commit por task
     ▼
 Checkpoint humano ao fim de cada fase (revisa diff, roda testes, aprova ou corrige spec)
```

## Papéis

| Ator | Papel |
|---|---|
| **Humano (candidato)** | Dono das decisões de produto e arquitetura; revisa cada fase; aprova mudanças de contrato |
| **Claude (chat)** | Analista e arquiteto assistente: lê o desafio, propõe opções com trade-offs, redige specs e ADRs |
| **Claude Code** | Implementador: segue `CLAUDE.md` e `specs/tasks.md`, escreve testes primeiro nos pontos críticos, para nos checkpoints |

## Artefatos do harness

| Arquivo | Para quê |
|---|---|
| `/CLAUDE.md` | Regras de trabalho do agente: fonte da verdade, fluxo, regras invioláveis, convenções |
| `/specs/*.md` | O quê construir: requisitos EARS com IDs, design, contratos, testes, tasks |
| `/docs/adr/*.md` | Por que cada decisão estrutural foi tomada |
| `prompts.md` | Os prompts usados em cada fase, copiáveis |
| `decisions-log.md` | Decisões humanas e mudanças de spec, com data e motivo |
| `session-log.md` | Diário das sessões do Claude Code: o que fez, o que errou, como foi corrigido |

## Restrições impostas à IA (guardrails)

1. **Sem requisito, sem código.** Todo código rastreia para um RF/RNF.
2. **Testes primeiro** em idempotência, integração e máquina de estados.
3. **Proibido enfraquecer testes** para fazê-los passar.
4. **Contrato congelado:** mudanças em contratos exigem atualizar a spec e registrar em `decisions-log.md`.
5. **Checkpoints obrigatórios:** a IA para ao fim de cada fase. Nada avança sem revisão humana.
6. **Dependências aprovadas:** só as libs listadas em `02-architecture.md`. Outras exigem pergunta.
7. **Garantias no banco, não na disciplina:** idempotência e imutabilidade asseguradas por constraints e trigger, verificadas por teste.

## Como a revisão humana funciona em cada checkpoint
- Ler o diff da fase (não só o resumo da IA).
- Rodar a suíte localmente.
- Conferir a matriz de rastreabilidade (`08-testing.md`): cada requisito da fase tem teste?
- Procurar os sinais típicos de código gerado por IA: testes que testam mocks em vez de comportamento, `catch` genérico,
  `Thread.sleep`, lógica duplicada, nomes inconsistentes com o glossário.
- Registrar no `session-log.md` o que foi aceito, rejeitado ou corrigido.

## Resultados

Números conferidos no repositório na tag `v1.0.0`.

| Métrica | Valor |
|---|---|
| Fases concluídas, cada uma com checkpoint humano | 9 (Fase 0 a Fase 8); a Fase 9 (extras) não foi iniciada |
| Tasks | 51, um commit por task (Conventional Commits) |
| Testes automatizados | backend 578 (unitários, integração com Testcontainers + WireMock, ArchUnit) · central-mock 125 · frontend 138 (Vitest + RTL + MSW) |
| Testes de sistema | `scripts/smoke.sh` (compose), `scripts/chaos.sh` (caos com as taxas reais do mock), roteiro de demo executado no navegador |
| Decisões registradas | 73 (D1–D73) no `decisions-log.md`, mais 10 ADRs |
| Bugs reais achados por teste, CI ou smoke antes de chegar ao humano | 3 (ver abaixo) |

**Bugs que os testes pegaram:**
1. **Fase 1:** faixas de falha somadas em `double` no mock (`0.10 + 0.05 = 0.15000000000000002`) mandavam um sorteio
   para a faixa errada. Pego por teste de borda e corrigido com `BigDecimal`.
2. **Fase 6:** corrida na idempotência (I-03). Com 10 POSTs concorrentes com a mesma chave, um perdedor respondia 409 em
   vez do replay. O **CI** pegou; a IA reproduziu com dois testes vermelhos antes de corrigir, em vez de rodar o CI de
   novo esperando passar.
3. **Fase 8:** o gerador aleatório padrão do JDK (`jdk.random`) não existe na JRE 21 da imagem Docker, e o backend não
   subia no contêiner. Pego pelo **smoke contra o compose**; um teste de regressão independente da versão do JDK entrou
   antes da correção.

**Correções e decisões do humano sobre a saída da IA:**
- Porta do Postgres parametrizada ponta a ponta e CI validado no GitHub antes da Fase 1 (Checkpoint 0).
- Mudança no comportamento da falha "assinatura errada" do mock: processar e corromper só a resposta, para o retry
  receber o protocolo verdadeiro (Checkpoint 1, interpretação I3).
- Validação manual no navegador antes de aprovar o frontend (Checkpoints 6 e 7) e o pedido de **executar** o roteiro de
  demo, não só escrevê-lo. A execução corrigiu afirmações erradas do roteiro sobre o backoff e os tempos.
- D67 aprovada (aviso de instabilidade pelo último evento) e D66 substituída por um endpoint de configuração
  (Checkpoint 7): uma fonte só de configuração.
- Critério (c) do teste de caos (nenhuma parcela em duas operações ativas), que o script não verificava.

**Erros da IA, por categoria** (todos no `session-log.md`, com a correção):
- **TDD com vermelho falso:** em duas tasks (T4.1, T6.1) o primeiro "vermelho" era erro de compilação. Daí em diante,
  esqueleto que compila → vermelho por asserção → implementação. Testes que passavam por vacuidade (`hasFailed()`, store
  global do sonner) foram fortalecidos, nunca afrouxados.
- **Ferramental:** scripts em zsh × bash 3.2 do macOS, JSONC tratado como JSON, prettier rodado sem a configuração do
  repositório (reformatou arquivos alheios, revertidos), espaço não separável decodificado dentro dos testes.
- **Afirmações sem verificar:** o roteiro de demo descrevia o backoff como monotônico antes de ser executado; uma
  conclusão errada sobre um run de CI na Fase 2. As duas foram corrigidas no próprio log.
- **Ambiente:** cópias do iCloud dentro de `target/` quebrando o surefire; recomendado tirar o repositório da pasta
  sincronizada.
- **Limites respeitados:** uma tentativa de `UPDATE` em `operacao_evento` para demonstrar o trigger foi negada pelo modo
  automático e não foi repetida (o CLAUDE.md proíbe). Um token colado no chat na Fase 0 levou à recomendação imediata
  de revogá-lo.

**O que funcionou bem no harness:**
- **Specs com IDs** (RF/RNF/CA, I-xx, F-xx): cada teste e cada commit aponta um requisito, e o README monta a tabela
  requisito → código → teste a partir disso.
- **Checkpoints obrigatórios e plan mode:** cada fase começa com as lacunas em tabela (D-n) para o humano aprovar.
  Nenhuma decisão de design foi tomada em silêncio.
- **Garantias no banco e em teste, não na disciplina:** trigger append-only, índice único parcial, ArchUnit, snapshot
  do OpenAPI comparado no CI (o contrato do front não diverge do backend).
- **Fixtures capturadas do sistema real:** os testes do front usam respostas reais do backend e do mock, não JSON
  inventado.
- **Execução de verdade como critério de pronto:** CI verde a cada fase, roteiro no navegador, smoke contra o compose e
  clone limpo seguindo só o README.

**O que eu mudaria no processo:**
- Exigir o vermelho por asserção desde a primeira task (o CLAUDE.md dizia "testes primeiro", mas não "esqueleto que
  compila").
- Rodar a stack em contêiner mais cedo (a falta do `jdk.random` só apareceu na Fase 8).
- Escrever roteiros e documentação **depois** de executar, ou marcá-los como rascunho até a execução.
- Ter a revisão independente como artefato versionado desde a primeira fase: o relatório da revisão do backend
  (Fase 5) não chegou ao repositório e ficou pendente.
