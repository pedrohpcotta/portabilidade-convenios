# ADR-0005 — Processamento assíncrono com workers persistidos e `FOR UPDATE SKIP LOCKED`

- **Status:** Aceita · 2026-12-03
- **Contexto:** a Central responde 202 e confirma depois. O backend precisa enviar, reenviar com backoff e consultar até a confirmação, sobrevivendo a restarts e sem processar a mesma operação em duas instâncias.
- **Decisão:** a tabela `operacao` funciona como fila (`status` + `proxima_tentativa_em`). Dois workers `@Scheduled` (envio e consulta) selecionam lotes com `FOR UPDATE SKIP LOCKED` e processam cada operação em transação própria. A criação dispara um envio imediato após o commit (`@TransactionalEventListener` + `@Async`) para reduzir a latência do caminho feliz.
- **Consequências:** (+) zero infraestrutura extra; durável; escala horizontalmente; fácil de explicar e testar. (−) Transação aberta durante a chamada HTTP (até 3 s), aceitável neste volume. Em escala, migrar para lease (`processando_ate`) ou mensageria (SQS/Kafka) com outbox de verdade.
- **Alternativas:** `@Async` + retry em memória (perde o estado no restart); Kafka/RabbitMQ (infra desproporcional ao desafio); Quartz (mais pesado sem ganho real aqui).
