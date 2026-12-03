# ADR-0008 — Trilha de eventos append-only garantida pelo banco

- **Status:** Aceita · 2026-12-03
- **Contexto:** toda mudança de estado precisa ser auditável e nunca sobrescrita.
- **Decisão:** tabela `operacao_evento` separada do estado atual, gravada na **mesma transação** da transição. A imutabilidade é garantida em três níveis: entidade JPA `@Immutable` sem setters; repositório sem métodos de update/delete; **trigger no Postgres** que bloqueia UPDATE e DELETE (testado).
- **Consequências:** (+) a garantia não depende da disciplina do código; trilha legível por humanos (detalhe em JSONB com o retorno da Central). (−) O estado atual fica duplicado (`operacao.status` + eventos), o que é aceitável: o estado é a projeção mais recente, os eventos são o histórico.
- **Alternativas:** event sourcing completo (complexidade desproporcional); Envers/auditoria por revisão (registra linhas, não fatos de negócio).
