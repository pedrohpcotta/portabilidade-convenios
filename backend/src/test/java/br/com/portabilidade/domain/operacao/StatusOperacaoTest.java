package br.com.portabilidade.domain.operacao;

import static br.com.portabilidade.domain.operacao.StatusOperacao.CONCLUIDA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.EXPIRADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.FALHA_ENVIO;
import static br.com.portabilidade.domain.operacao.StatusOperacao.REJEITADA;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** U-01 — os 49 pares (de, para) comparados com a tabela de 03-domain-model.md §Máquina de estados. */
class StatusOperacaoTest {

    /**
     * Cópia literal da tabela da spec 03. Linhas = "de", colunas = "para", na ordem
     * SOLICITADA, PENDENTE, CONFIRMADA, CONCLUIDA, REJEITADA, FALHA_ENVIO, EXPIRADA. "X" = ✅ ; "." = vazio ou "—".
     */
    private static final String[][] TABELA_DA_SPEC = {
            //            SOL  PEN  CNF  CNC  REJ  FAL  EXP
            {"SOLICITADA", ".", "X", ".", ".", "X", "X", "."},
            {"PENDENTE",   ".", ".", "X", ".", "X", ".", "X"},
            {"CONFIRMADA", ".", ".", ".", "X", ".", ".", "."},
            {"CONCLUIDA",  ".", ".", ".", ".", ".", ".", "."},
            {"REJEITADA",  ".", ".", ".", ".", ".", ".", "."},
            {"FALHA_ENVIO", "X", ".", ".", ".", ".", ".", "."},
            {"EXPIRADA",   ".", "X", ".", ".", ".", ".", "."},
    };

    private static final List<String> COLUNAS =
            List.of("SOLICITADA", "PENDENTE", "CONFIRMADA", "CONCLUIDA", "REJEITADA", "FALHA_ENVIO", "EXPIRADA");

    static Stream<Arguments> todosOsPares() {
        List<Arguments> pares = new ArrayList<>();
        for (String[] linha : TABELA_DA_SPEC) {
            for (int c = 0; c < COLUNAS.size(); c++) {
                pares.add(Arguments.of(StatusOperacao.valueOf(linha[0]), StatusOperacao.valueOf(COLUNAS.get(c)),
                        "X".equals(linha[c + 1])));
            }
        }
        return pares.stream();
    }

    @ParameterizedTest(name = "{0} → {1} permitido? {2}")
    @MethodSource("todosOsPares")
    void deveSeguirATabelaDaSpecEmCadaPar(StatusOperacao de, StatusOperacao para, boolean permitido) {
        assertThat(de.podeTransicionarPara(para)).isEqualTo(permitido);
    }

    @Test
    void tabelaCobreExatamenteOs49ParesDoEnum() {
        assertThat(todosOsPares().count()).isEqualTo(49);
        assertThat(Arrays.stream(TABELA_DA_SPEC).map(l -> l[0]).toList()).containsExactlyElementsOf(COLUNAS);
        assertThat(Arrays.stream(StatusOperacao.values()).map(Enum::name).toList()).containsExactlyElementsOf(COLUNAS);
    }

    @Test
    void terminaisSaoSoConcluidaERejeitadaESemSaida() {
        for (StatusOperacao s : StatusOperacao.values()) {
            boolean semSaida = Arrays.stream(StatusOperacao.values()).noneMatch(s::podeTransicionarPara);
            assertThat(s.terminal()).as(s.name()).isEqualTo(s == CONCLUIDA || s == REJEITADA).isEqualTo(semSaida);
        }
    }

    @Test
    void terminaisParaPollingIncluemFalhaEnvioEExpirada() {
        EnumSet<StatusOperacao> esperado = EnumSet.of(CONCLUIDA, REJEITADA, FALHA_ENVIO, EXPIRADA);
        for (StatusOperacao s : StatusOperacao.values()) {
            assertThat(s.terminalParaPolling()).as(s.name()).isEqualTo(esperado.contains(s));
        }
    }

    @Test
    void parcelasFicamReservadasEmTodoStatusExcetoRejeitada() {
        for (StatusOperacao s : StatusOperacao.values()) {
            assertThat(s.reservaParcelas()).as(s.name()).isEqualTo(s != REJEITADA);
        }
    }

    // ---- apresentação: lugar único de statusExibicao, terminal (polling) e acoesDisponiveis (CA-04.2, 05) ----

    static Stream<Arguments> apresentacaoPorStatus() {
        return Stream.of(
                Arguments.of(StatusOperacao.SOLICITADA, StatusExibicao.PENDENTE, false, Set.of()),
                Arguments.of(StatusOperacao.PENDENTE, StatusExibicao.PENDENTE, false, Set.of()),
                Arguments.of(StatusOperacao.CONFIRMADA, StatusExibicao.CONFIRMADA, false, Set.of()),
                Arguments.of(StatusOperacao.CONCLUIDA, StatusExibicao.CONFIRMADA, true, Set.of()),
                Arguments.of(StatusOperacao.REJEITADA, StatusExibicao.REJEITADA, true, Set.of()),
                Arguments.of(StatusOperacao.FALHA_ENVIO, StatusExibicao.FALHA, true, Set.of(AcaoOperacao.REENVIAR)),
                Arguments.of(StatusOperacao.EXPIRADA, StatusExibicao.FALHA, true, Set.of(AcaoOperacao.RECONSULTAR)));
    }

    @ParameterizedTest(name = "{0} → {1}, terminal={2}, ações={3}")
    @MethodSource("apresentacaoPorStatus")
    void deveCalcularExibicaoTerminalEAcoesDeCadaStatus(StatusOperacao status, StatusExibicao exibicao,
                                                         boolean terminal, Set<AcaoOperacao> acoes) {
        assertThat(status.exibicao()).isEqualTo(exibicao);
        assertThat(status.terminalParaPolling()).isEqualTo(terminal);
        assertThat(status.acoesDisponiveis()).isEqualTo(acoes);
    }

    @Test
    void tabelaDeApresentacaoCobreTodosOsStatus() {
        assertThat(apresentacaoPorStatus().map(a -> a.get()[0])).containsExactlyInAnyOrder(StatusOperacao.values());
    }
}
