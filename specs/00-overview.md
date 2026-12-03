# 00 — Visão Geral

## Contexto de negócio

Uma empresa quer atuar como **nova credora (cessionária)** de convênios de desconto em folha,
assumindo o direito de receber parcelas que hoje pertencem a outro credor. Esse processo é a
**portabilidade de convênio**.

A plataforma se integra a uma **Central de Convênios** (sistema externo, aqui simulado), que concentra
as autorizações dos beneficiários e a agenda de descontos futuros.

## Fluxo ponta a ponta

```
Beneficiário       Frontend              Backend                    Central (mock)
    │  aceita termo   │                      │                            │
    │────────────────▶│ POST /autorizacoes   │  POST /autorizacoes (HMAC) │
    │                 │─────────────────────▶│───────────────────────────▶│ 201 autorizacaoId
    │                 │ GET agenda           │  GET /beneficiarios/{id}/agenda
    │                 │─────────────────────▶│───────────────────────────▶│ parcelas
    │ seleciona       │ POST /operacoes      │ persiste SOLICITADA        │
    │ parcelas+conta  │ (Idempotency-Key)    │ (worker) POST /operacoes-portabilidade
    │                 │─────────────────────▶│───────────────────────────▶│ 202 protocolo
    │                 │ 202 operacaoId       │ PENDENTE                   │
    │                 │ polling GET op       │ (poller) GET /operacoes-portabilidade/{protocolo}
    │                 │─────────────────────▶│───────────────────────────▶│ 204 Retry-After … 200 CONFIRMADA
    │                 │                      │ CONFIRMADA → atualiza conta de recebimento → CONCLUIDA
    │                 │ timeline de eventos  │ (cada passo vira evento append-only)
```

## Glossário

| Termo | Significado |
|---|---|
| Beneficiário | Pessoa que tem descontos em folha (servidor, aposentado). Identificado por `beneficiarioId`. |
| Convênio | Acordo entre órgão pagador e credor que permite o desconto em folha. `convenioId`. |
| Opt-in / Autorização | Consentimento do beneficiário para que a plataforma consulte sua agenda naquele convênio. |
| Agenda de descontos | Lista de parcelas futuras a serem descontadas em folha. |
| Parcela | Um desconto futuro: valor, data de desconto, convênio, status, credor atual. |
| Credor cedente | Credor atual da parcela (quem recebe hoje). |
| Credor cessionário | A nossa empresa, nova credora após a portabilidade. Configurado no backend. |
| Operação de portabilidade | Pedido de transferência de uma ou mais parcelas para o cessionário. |
| Protocolo | Identificador devolvido pela Central ao aceitar (202) uma operação. |
| Conta de recebimento | Conta bancária (banco/agência/conta) onde o cessionário receberá os repasses. |
| Carteira | Parcelas já portadas para o cessionário, com a conta de recebimento vigente. |
| Trilha de eventos | Registro append-only de tudo que aconteceu com uma operação. |

## Escopo

**Dentro:** opt-in, agenda, seleção de parcelas, operação de portabilidade idempotente, envio e acompanhamento
assíncronos com retry/backoff, HMAC, atualização da conta de recebimento, trilha de auditoria, painel, tratamento
de rejeições e falhas, mock da Central com latência e falhas configuráveis, testes automatizados, Docker Compose.

**Fora (documentado como evolução):** autenticação/autorização de usuários, multi-tenant, certificado digital real
(mTLS/ICP-Brasil), cancelamento de operação, liquidação financeira, mensageria (Kafka/SQS), observabilidade completa.

## Documentos desta pasta

| Arquivo | Conteúdo |
|---|---|
| `01-requirements.md` | Requisitos funcionais e não funcionais (EARS) com IDs e critérios de aceite |
| `02-architecture.md` | Módulos, camadas, componentes, bibliotecas |
| `03-domain-model.md` | Entidades, máquina de estados, eventos, schema do banco |
| `04-central-contract.md` | Contrato HTTP da Central, HMAC, comportamento do mock |
| `05-backend-api.md` | API REST do backend consumida pelo frontend |
| `06-integration-resilience.md` | Idempotência, workers, retry/backoff, mapeamento de erros |
| `07-frontend.md` | Telas, fluxos, componentes, estados de UI |
| `08-testing.md` | Estratégia de testes e casos obrigatórios + matriz de rastreabilidade |
| `tasks.md` | Plano de execução faseado para o Claude Code |
