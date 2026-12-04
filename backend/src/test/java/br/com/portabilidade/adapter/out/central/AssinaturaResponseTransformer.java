package br.com.portabilidade.adapter.out.central;

import com.github.tomakehurst.wiremock.extension.ResponseTransformerV2;
import com.github.tomakehurst.wiremock.http.HttpHeader;
import com.github.tomakehurst.wiremock.http.HttpHeaders;
import com.github.tomakehurst.wiremock.http.Response;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.time.Clock;

/**
 * Faz o WireMock responder como a Central: toda resposta é assinada na hora, com o HmacSigner do backend e o
 * {@code X-Signature} da requisição recebida (04 §Resposta). O parâmetro {@code assinatura} do stub escolhe um modo
 * defeituoso para os testes de falha.
 */
public final class AssinaturaResponseTransformer implements ResponseTransformerV2 {

    static final String NOME = "assinatura-central";
    static final String PARAMETRO = "assinatura";

    public enum Modo { VALIDA, CORROMPIDA, OUTRA_REQUISICAO, AUSENTE, TIMESTAMP_VELHO }

    private final HmacSigner signer;
    private final Clock relogio;

    AssinaturaResponseTransformer(HmacSigner signer, Clock relogio) {
        this.signer = signer;
        this.relogio = relogio;
    }

    @Override
    public String getName() {
        return NOME;
    }

    @Override
    public boolean applyGlobally() {
        return true;
    }

    @Override
    public Response transform(Response response, ServeEvent serveEvent) {
        Object parametro = serveEvent.getTransformerParameters().getOrDefault(PARAMETRO, Modo.VALIDA.name());
        Modo modo = Modo.valueOf(parametro.toString());
        if (modo == Modo.AUSENTE) {
            return response;
        }
        long agora = relogio.instant().getEpochSecond();
        String timestamp = Long.toString(modo == Modo.TIMESTAMP_VELHO ? agora - 301 : agora);
        String assinaturaRequisicao = modo == Modo.OUTRA_REQUISICAO
                ? signer.assinarRequisicao("GET", "/outra", timestamp, null, null)
                : serveEvent.getRequest().getHeader("X-Signature");
        String assinatura = signer.assinarResposta(response.getStatus(), timestamp, assinaturaRequisicao,
                response.getBody());
        if (modo == Modo.CORROMPIDA) {
            assinatura = signer.assinarResposta(response.getStatus(), timestamp, assinaturaRequisicao,
                    "corrompida".getBytes());
        }
        HttpHeaders headers = response.getHeaders()
                .plus(new HttpHeader("X-Timestamp", timestamp))
                .plus(new HttpHeader("X-Signature", assinatura));
        return Response.Builder.like(response).but().headers(headers).build();
    }
}
