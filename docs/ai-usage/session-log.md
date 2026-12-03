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
