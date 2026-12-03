# ADR-0010 — Java 21, Spring Boot 3.5, Postgres 16, Flyway e Testcontainers

- **Status:** Aceita · 2026-12-03
- **Contexto:** o banco é livre. As garantias de idempotência e auditoria dependem de recursos do banco (unique constraint, índice parcial, `SKIP LOCKED`, trigger, JSONB).
- **Decisão:** Postgres 16 em Docker; migrations com Flyway; testes de integração com Testcontainers, contra o mesmo banco de produção, sem H2. Java 21 LTS (records, sealed classes, pattern matching). Spring Boot 3.5.x pela maturidade do ecossistema e da documentação.
- **Consequências:** (+) os testes provam as garantias reais (H2 não tem trigger plpgsql nem o mesmo `SKIP LOCKED`). (−) Os testes exigem Docker. (−) A linha 3.5 do Spring Boot saiu do suporte OSS. A decisão segue aceita para o escopo do desafio, e a migração para 4.x é a **primeira evolução** listada no README. (Nota: o build usa `--release 21`; JDK mais novo localmente é aceito, e o CI usa Temurin 21.)
- **Evolução:** migrar para Spring Boot 4.x (Jackson 3, modularização) quando o ecossistema de libs usado estiver estável nela.
