# ADR-0007 — Integridade via HMAC-SHA256 com requisição canônica e timestamp

- **Status:** Aceita · 2026-12-03
- **Contexto:** o desafio pede assinatura e verificação de integridade das mensagens, aceitando forma simplificada (HMAC) no lugar de certificado digital.
- **Decisão:** HMAC-SHA256 sobre `METHOD\nPATH\nTIMESTAMP\nIDEMPOTENCY_KEY\nSHA256(BODY)`, em headers. As respostas também são assinadas e amarradas à assinatura da requisição. Janela de ±300 s contra replay. Comparação em tempo constante. Além disso, o campo `assinatura` no corpo da operação (exigido pelo contrato) assina os campos de negócio. Segredo e key-id vêm de variáveis de ambiente.
- **Consequências:** (+) detecta adulteração e replay nos dois sentidos; o padrão é similar ao AWS SigV4 e a webhooks do Stripe e GitHub. (−) O segredo é simétrico e compartilhado, sem não-repúdio. Em produção: mTLS + assinatura assimétrica (ICP-Brasil/JWS) e rotação de chaves por `key-id`.
- **Alternativas:** assinar só o corpo (não protege método, path nem replay); JWS (mais complexo sem ganho no escopo).
