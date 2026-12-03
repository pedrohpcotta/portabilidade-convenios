# Prompts para o Claude Code

Raiz do projeto: `/Users/pedrocotta/Documents/projetos/teste_cielo`. Abra o Claude Code sempre nela:

```bash
cd /Users/pedrocotta/Documents/projetos/teste_cielo && claude
```

Cole um prompt por sessão. Use `/clear` entre fases para manter o contexto focado:
o `CLAUDE.md` e as specs carregam tudo o que o agente precisa. Para fases grandes, comece em **plan mode**
(Shift+Tab) e aprove o plano antes da execução.

---

## Prompt 0 — Kickoff + Fase 0
```
A raiz do projeto é /Users/pedrocotta/Documents/projetos/teste_cielo (diretório atual).
Crie tudo dentro dela: backend/, central-mock/, frontend/ etc. — não crie uma subpasta extra para o repositório.
Leia CLAUDE.md por completo e depois todos os arquivos em specs/ e docs/adr/.
Não escreva código ainda. Primeiro me responda:
1. Um resumo em 10 linhas do que vamos construir.
2. Qualquer ambiguidade, conflito entre specs ou risco técnico que você enxergue.
3. Seu plano para a Fase 0 de specs/tasks.md.
Depois que eu aprovar, execute a Fase 0 task a task, seguindo o fluxo da seção 5 do CLAUDE.md,
e pare no Checkpoint 0.
```

## Prompt de fase (reutilizável — troque N)
```
Execute a Fase N de specs/tasks.md seguindo o CLAUDE.md.
Antes de começar, liste as tasks da fase, os requisitos (RF/RNF) e os testes (IDs de specs/08-testing.md)
que cada uma cobre. Nas tasks marcadas com testes, escreva os testes primeiro e me mostre eles falhando
antes de implementar.
Ao terminar: rode a suíte do módulo, atualize docs/ai-usage/session-log.md e pare no Checkpoint N
com um resumo do que mudou, dos testes adicionados e de qualquer decisão que precise da minha aprovação.
```

## Prompt de revisão (rodar no checkpoint, de preferência em sessão nova)
```
Você é um revisor sênior. Revise o diff da Fase N (git diff <commit-inicio>..HEAD) contra:
- os requisitos e testes da fase em specs/
- as regras invioláveis do CLAUDE.md
- os sinais típicos de código gerado por IA: testes que verificam mocks em vez de comportamento, catch genérico,
  Thread.sleep, lógica duplicada, nomes fora do glossário, dependências não aprovadas.
Liste os problemas por severidade, com arquivo e linha. Não corrija nada, só reporte.
```

## Prompt de correção de spec (quando algo mudar)
```
Precisamos mudar <X> porque <motivo>.
1. Atualize as specs afetadas (liste quais).
2. Registre em docs/ai-usage/decisions-log.md.
3. Ajuste os testes e só depois o código.
Mostre o diff das specs antes de tocar no código.
```

## Prompt de demo / validação final (Fase 8)
```
Simule um avaliador: clone o repositório num diretório temporário, siga APENAS o README,
suba tudo com docker compose, rode scripts/smoke.sh e execute manualmente os cenários
REJ, INDISP, TIMEOUT e LENTO via API. Reporte qualquer passo do README que falhou ou ficou ambíguo.
```
