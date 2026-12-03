# ADR-0001 — Monorepo com três aplicações independentes

- **Status:** Aceita · 2026-12-03
- **Contexto:** a entrega é um único repositório público com backend, frontend e o mock da Central. Avaliadores precisam rodar tudo com poucos comandos.
- **Decisão:** um monorepo com `backend/`, `central-mock/` e `frontend/`. Um `pom.xml` agregador na raiz serve só para buildar os dois módulos Java juntos, sem dependência entre eles. O `docker-compose.yml` sobe tudo.
- **Consequências:** (+) um clone e um comando para rodar; CI único; specs e código versionados juntos. (−) Os módulos não versionam separadamente, o que não importa no escopo do desafio.
- **Alternativas:** um repositório por aplicação (mais atrito para o avaliador); módulo Maven compartilhado com o HMAC (rejeitado na ADR-0003).
