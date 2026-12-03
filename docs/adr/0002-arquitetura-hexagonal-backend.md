# ADR-0002 — Arquitetura hexagonal (ports & adapters) no backend

- **Status:** Aceita · 2026-12-03
- **Contexto:** a regra de negócio central (máquina de estados, idempotência, retry) precisa ser testável sem HTTP nem banco, e a integração com a Central é o ponto mais volátil (hoje um mock, amanhã um sistema real com mTLS).
- **Decisão:** camadas `domain` (Java puro), `application` (casos de uso + ports) e `adapter` (web, scheduler, central, persistence). Regras verificadas por ArchUnit no build.
- **Consequências:** (+) domínio testado em milissegundos; trocar o client da Central não toca o domínio; regras de dependência explícitas e verificadas. (−) Mais classes (mappers domínio↔JPA) do que um CRUD em camadas tradicional.
- **Alternativas:** camadas clássicas controller/service/repository com entidades JPA como domínio (mais rápido, mas mistura persistência e regra de transição).
