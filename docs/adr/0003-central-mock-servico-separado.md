# ADR-0003 — Mock da Central como serviço Spring separado

- **Status:** Aceita · 2026-12-03
- **Contexto:** o desafio exige simular a Central com resposta assíncrona (202 + protocolo), atraso de confirmação e falhas (timeout, rejeição). As opções eram endpoints no próprio backend, WireMock standalone ou um serviço dedicado.
- **Decisão:** serviço Spring Boot independente (porta 8081), com estado em memória, falhas configuráveis em runtime (`/admin/simulacao`) e cenários determinísticos por prefixo de `beneficiarioId`. Sem código compartilhado com o backend: o `HmacSigner` é duplicado de propósito, porque na vida real são organizações diferentes que só compartilham o contrato.
- **Consequências:** (+) integração HTTP real (timeouts, sockets, assinatura em ambos os sentidos); o comportamento com estado (agenda que muda após a portabilidade) é natural; demo controlável. (−) Mais um processo para subir (mitigado pelo compose); estado perdido no restart (aceitável para um mock).
- **Alternativas:** WireMock standalone (assíncrono com estado exigiria scenarios/extensions complexos), que segue usado **nos testes** do backend; endpoints no backend (mistura responsabilidades e não exercita a rede).
