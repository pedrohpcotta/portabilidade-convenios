package br.com.portabilidade.adapter.in.web;

import java.util.List;

/**
 * Motivos que podem chegar em {@code OperacaoResponse.motivoRejeicao} (spec 04, "Motivos de rejeição vistos pelo
 * backend", D54): os da consulta de status e os códigos 422 do envio que viram rejeição (D47). Só documentação: o
 * campo continua uma string, e o frontend tem fallback para motivo desconhecido.
 */
public final class MotivosRejeicao {

    public static final List<String> CONHECIDOS = List.of(
            "MARGEM_CONSIGNAVEL_INSUFICIENTE",
            "PARCELA_LIQUIDADA_PELO_CEDENTE",
            "DIVERGENCIA_DADOS_BANCARIOS",
            "CEDENTE_NAO_ANUIU",
            "PARCELA_INDISPONIVEL",
            "ASSINATURA_OPERACAO_INVALIDA",
            "IDEMPOTENCY_KEY_REUTILIZADA");

    private MotivosRejeicao() {
    }
}
