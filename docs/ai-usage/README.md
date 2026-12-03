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

## Resultados (preencher ao final)
- Nº de fases concluídas / tasks:
- Nº de testes (backend / mock / frontend):
- Correções relevantes feitas pelo humano sobre a saída da IA:
- O que funcionou bem no harness:
- O que mudaria no processo:
