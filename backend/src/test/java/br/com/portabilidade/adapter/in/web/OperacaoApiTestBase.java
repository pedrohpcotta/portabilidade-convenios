package br.com.portabilidade.adapter.in.web;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Agenda padrão e montagem do POST /operacoes. */
public abstract class OperacaoApiTestBase extends ApiTestBase {

    protected static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    protected static final Map<String, String> CONTA = Map.of("banco", "341", "agencia", "1234", "conta", "56789-0");

    /** PAR-1 e PAR-2 elegíveis; PAR-3 de outro credor; PAR-HOJE vence hoje. */
    protected void agendaPadrao() {
        autorizar(BENEFICIARIO, "CONV-001");
        stub.agendaRetorna(BENEFICIARIO, "[" + String.join(",",
                parcela("PAR-1", "ABERTA", HOJE.plusMonths(1), "350.25"),
                parcela("PAR-2", "ABERTA", HOJE.plusMonths(2), "350.25"),
                parcela("PAR-3", "EM_PORTABILIDADE", HOJE.plusMonths(3), "200.00"),
                parcela("PAR-HOJE", "ABERTA", HOJE, "100.00")) + "]");
    }

    protected static String parcela(String id, String status, LocalDate data, String valor) {
        return """
                {"parcelaId":"%s","convenioId":"CONV-001","valor":%s,"dataDesconto":"%s","status":"%s",
                 "credorAtual":"BANCO-ALFA"}""".formatted(id, valor, data, status);
    }

    protected static Map<String, Object> corpo(Map<String, String> conta, String... parcelas) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("beneficiarioId", BENEFICIARIO);
        corpo.put("parcelas", List.of(parcelas));
        corpo.put("contaRecebimento", conta);
        return corpo;
    }

    protected Resposta criar(String chave, Map<String, Object> corpo) {
        return post("/api/v1/operacoes", corpo, chave == null ? Map.of() : Map.of("Idempotency-Key", chave));
    }

    protected Resposta criar(String chave, String... parcelas) {
        return criar(chave, corpo(CONTA, parcelas));
    }

    protected static String novaChave() {
        return UUID.randomUUID().toString();
    }
}
