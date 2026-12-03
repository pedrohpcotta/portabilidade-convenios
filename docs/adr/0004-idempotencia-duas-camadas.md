# ADR-0004 — Idempotência em duas camadas

- **Status:** Aceita · 2026-12-03
- **Contexto:** reenvios (duplo clique, retry de rede, retry do worker) não podem duplicar operações nem no backend nem na Central. O caso mais difícil é "a Central processou, mas a resposta se perdeu".
- **Decisão:**
  1. **Cliente → backend:** header `Idempotency-Key` gerado pelo frontend uma vez por intenção de envio. A unicidade é garantida por constraint no banco, e um `request_hash` canônico detecta a reutilização da chave com outro payload (422). A corrida de requisições concorrentes é resolvida capturando a violação da constraint e relendo o registro.
  2. **Backend → Central:** `Idempotency-Key = operacao.id`, igual em todas as tentativas e reenvios. A Central devolve o mesmo protocolo para a mesma chave.
  3. **Defesa de domínio:** o índice único parcial `uk_parcela_ativa` impede a mesma parcela em duas operações ativas, mesmo com chaves diferentes.
- **Consequências:** (+) seguro sob concorrência real, sem locks distribuídos; replay auditado (evento `REQUISICAO_DUPLICADA_IGNORADA`). (−) As chaves não expiram (num sistema real teriam TTL e limpeza, registrado como evolução).
- **Alternativas:** dedupe só por hash do payload (bloquearia recompras legítimas idênticas); lock em memória (não funciona com várias instâncias).
