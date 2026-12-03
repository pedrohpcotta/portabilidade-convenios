# ADR-0009 — Frontend com TanStack Query e polling condicional

- **Status:** Aceita · 2026-12-03
- **Contexto:** a UI precisa refletir o status assíncrono sem reload.
- **Decisão:** `refetchInterval` de 2 s enquanto `terminal = false` (o backend informa explicitamente quando parar). Mutations com `retry` reusando a mesma `Idempotency-Key`. UI com shadcn/ui + Tailwind; formulários com react-hook-form + zod.
- **Consequências:** (+) simples, robusto a reconexão, sem infraestrutura de push; o backend continua stateless para o cliente. (−) Requisições a mais durante a espera, irrelevantes neste volume.
- **Alternativas:** SSE/WebSocket (melhor UX e menos tráfego; fica como evolução na Fase 9); Redux (desnecessário: o estado é quase todo de servidor).
