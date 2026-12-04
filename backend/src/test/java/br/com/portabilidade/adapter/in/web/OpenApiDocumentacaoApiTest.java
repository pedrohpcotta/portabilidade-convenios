package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import br.com.portabilidade.adapter.in.scheduler.EnvioOperacaoWorker;
import br.com.portabilidade.adapter.out.central.CentralStub;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;

/**
 * D53/D54 — o /v3/api-docs serve de fonte para os tipos gerados do frontend (D52): campos obrigatórios e anuláveis
 * declarados de acordo com as respostas reais, ProblemDetail com o enum de ErrorCode e o enum de motivos de rejeição.
 */
class OpenApiDocumentacaoApiTest extends OperacaoApiTestBase {

    private static final Path SPEC_04 = Path.of("..", "specs", "04-central-contract.md");
    private static final Set<String> SO_DOCUMENTACAO = Set.of("ProblemDetail", "ErroDeCampo", "MotivoRejeicao");

    @Autowired
    private EnvioOperacaoWorker envioWorker;

    private JsonNode schemas;
    private JsonNode doc;

    @BeforeEach
    void lerDocumento() {
        doc = get("/v3/api-docs").corpo();
        schemas = doc.get("components").get("schemas");
    }

    @Test
    void todaPropriedadeDosSchemasDaApiEObrigatoria() {
        List<String> semRequired = new ArrayList<>();
        schemas.fields().forEachRemaining(e -> {
            if (SO_DOCUMENTACAO.contains(e.getKey()) || !e.getValue().has("properties")) {
                return;
            }
            Set<String> props = new TreeSet<>();
            e.getValue().get("properties").fieldNames().forEachRemaining(props::add);
            Set<String> required = new TreeSet<>();
            e.getValue().path("required").forEach(n -> required.add(n.asText()));
            if (!required.equals(props)) {
                semRequired.add(e.getKey() + " " + props + " != " + required);
            }
        });
        assertThat(semRequired).isEmpty();
    }

    @Test
    void camposNulosDasRespostasReaisSaoExatamenteOsDeclaradosAnulaveis() {
        agendaPadrao();
        stub.conveniosRetorna(CONVENIOS);
        JsonNode operacao = respostaOk(criar(novaChave(), "PAR-1"));
        JsonNode outra = respostaOk(criar(novaChave(), "PAR-2"));
        stub.envioFalha(422, CentralStub.erro("PARCELA_INDISPONIVEL"));
        envioWorker.processarLote();   // as duas viram REJEITADA na fase ENVIO; PAR-1 e PAR-2 voltam a ficar livres
        JsonNode rejeitada = respostaOk(get("/api/v1/operacoes/" + outra.get("id").asText()));
        assertThat(rejeitada.get("status").asText()).isEqualTo("REJEITADA");
        respostaOk(criar(novaChave(), "PAR-1"));   // de novo SOLICITADA: PAR-1 inelegível na agenda abaixo
        JsonNode agenda = respostaOk(get("/api/v1/beneficiarios/" + BENEFICIARIO + "/agenda"));
        JsonNode pagina = respostaOk(get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO));
        JsonNode autorizacoes = respostaOk(get("/api/v1/autorizacoes?beneficiarioId=" + BENEFICIARIO));
        JsonNode configuracao = respostaOk(get("/api/v1/configuracao"));

        Set<String> nulosVistos = new HashSet<>();
        List<String> problemas = new ArrayList<>();
        conferir(agenda, "AgendaConsultada", nulosVistos, problemas);
        conferir(operacao, "OperacaoResponse", nulosVistos, problemas);
        conferir(rejeitada, "OperacaoResponse", nulosVistos, problemas);
        conferir(pagina, "PaginaResponse", nulosVistos, problemas);
        autorizacoes.forEach(a -> conferir(a, "AutorizacaoResponse", nulosVistos, problemas));
        conferir(configuracao, "ConfiguracaoResponse", nulosVistos, problemas);

        assertThat(problemas).isEmpty();
        // nenhum campo declarado anulável sem motivo: cada um apareceu nulo em alguma resposta real acima
        assertThat(nulosVistos).containsExactlyInAnyOrderElementsOf(anulaveisDeclarados());
    }

    @Test
    void problemDetailPublicaOEnumDeErrorCode() {
        JsonNode pd = schemas.get("ProblemDetail");
        assertThat(pd).as("schema ProblemDetail").isNotNull();
        List<String> codes = new ArrayList<>();
        pd.get("properties").get("code").get("enum").forEach(n -> codes.add(n.asText()));
        assertThat(codes).containsExactly(Arrays.stream(ErrorCode.values()).map(Enum::name).toArray(String[]::new));
        assertThat(pd.get("properties").get("errors").get("items").get("$ref").asText())
                .isEqualTo("#/components/schemas/ErroDeCampo");
    }

    @Test
    void todaOperacaoDeclaraOProblemDetailComoRespostaDeErro() {
        List<String> semErro = new ArrayList<>();
        doc.get("paths").fields().forEachRemaining(p -> p.getValue().fields().forEachRemaining(m -> {
            JsonNode schema = m.getValue().path("responses").path("default").path("content")
                    .path("application/problem+json").path("schema").path("$ref");
            if (!"#/components/schemas/ProblemDetail".equals(schema.asText())) {
                semErro.add(m.getKey() + " " + p.getKey());
            }
        }));
        assertThat(semErro).isEmpty();
    }

    @Test
    void motivoRejeicaoTemOsMotivosDaSpec04() throws IOException {
        List<String> doSchema = new ArrayList<>();
        schemas.get("MotivoRejeicao").get("enum").forEach(n -> doSchema.add(n.asText()));

        assertThat(doSchema).containsExactlyInAnyOrderElementsOf(motivosDaSpec04());
    }

    /** Lista de `CODIGO` da seção "Motivos de rejeição vistos pelo backend" da spec 04. */
    private static Set<String> motivosDaSpec04() throws IOException {
        List<String> linhas = Files.readAllLines(SPEC_04);
        int inicio = linhas.indexOf("### Motivos de rejeição vistos pelo backend (D54)");
        assertThat(inicio).as("seção de motivos na spec 04").isNotNegative();
        Set<String> motivos = new TreeSet<>();
        Pattern codigo = Pattern.compile("^- `([A-Z_]+)`");
        for (String linha : linhas.subList(inicio + 1, linhas.size())) {
            if (linha.startsWith("#")) {
                break;
            }
            Matcher m = codigo.matcher(linha);
            if (m.find()) {
                motivos.add(m.group(1));
            }
        }
        assertThat(motivos).hasSizeGreaterThanOrEqualTo(7);
        return motivos;
    }

    private static JsonNode respostaOk(Resposta r) {
        assertThat(r.status()).as(r.bruto()).isBetween(200, 202);
        return r.corpo();
    }

    private Set<String> anulaveisDeclarados() {
        Set<String> anulaveis = new TreeSet<>();
        schemas.fields().forEachRemaining(s -> s.getValue().path("properties").fields().forEachRemaining(p -> {
            if (anulavel(p.getValue()) && !SO_DOCUMENTACAO.contains(s.getKey())) {
                anulaveis.add(s.getKey() + "." + p.getKey());
            }
        }));
        return anulaveis;
    }

    private static boolean anulavel(JsonNode propriedade) {
        for (JsonNode t : propriedade.path("type")) {
            if ("null".equals(t.asText())) {
                return true;
            }
        }
        return false;
    }

    /** Percorre o JSON pelo schema: campo obrigatório ausente ou nulo não declarado vira problema. */
    private void conferir(JsonNode valor, String nomeSchema, Set<String> nulosVistos, List<String> problemas) {
        JsonNode schema = schemas.get(nomeSchema);
        Set<String> required = new HashSet<>();
        schema.path("required").forEach(n -> required.add(n.asText()));
        schema.path("properties").fields().forEachRemaining(p -> {
            String campo = nomeSchema + "." + p.getKey();
            if (!valor.has(p.getKey())) {
                if (required.contains(p.getKey())) {
                    problemas.add("ausente: " + campo);
                }
                return;
            }
            JsonNode v = valor.get(p.getKey());
            if (v.isNull()) {
                nulosVistos.add(campo);
                if (!anulavel(p.getValue())) {
                    problemas.add("nulo sem ser anulável: " + campo);
                }
                return;
            }
            String ref = p.getValue().path("$ref").asText(p.getValue().path("items").path("$ref").asText());
            if (ref.isEmpty()) {
                return;
            }
            String filho = ref.substring(ref.lastIndexOf('/') + 1);
            if (v.isArray()) {
                v.forEach(item -> conferir(item, filho, nulosVistos, problemas));
            } else {
                conferir(v, filho, nulosVistos, problemas);
            }
        });
    }
}
