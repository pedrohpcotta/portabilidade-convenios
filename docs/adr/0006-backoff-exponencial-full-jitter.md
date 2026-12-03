# ADR-0006 — Retry com backoff exponencial, full jitter e agendamento persistido

- **Status:** Aceita · 2026-12-03
- **Contexto:** retries imediatos ou com intervalo fixo amplificam a indisponibilidade da Central (thundering herd). A Central pode indicar `Retry-After`.
- **Decisão:** `delay = random(0, min(cap, base × 2^tentativa))` (full jitter, segundo o artigo da AWS Architecture Blog), com `max(Retry-After, delay)` quando houver o header. O próximo horário é gravado em `proxima_tentativa_em`, não num `sleep` em thread. Classificação explícita de erros retentáveis × não retentáveis. Limites configuráveis (envio: 6 tentativas; consulta: 30 tentativas ou 10 min).
- **Consequências:** (+) carga espalhada no tempo; sobrevive a restart; testável com `RandomGenerator` injetável. (−) Latência maior no pior caso, mitigada pelo envio imediato no caminho feliz.
- **Alternativas:** Resilience4j Retry (em memória e bloqueante: bom para chamadas síncronas, ruim para jobs de minutos). Fica como opção para circuit breaker na Fase 9.
