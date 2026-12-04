package br.com.portabilidade.arquitetura;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.EvaluationResult;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A-01 — regras de 02-architecture.md §Regras de dependência (RNF-06). Cada regra é função do pacote raiz:
 * roda contra o código de produção (sem violações) e contra fixtures de teste que violam de propósito
 * (cada regra TEM que acusar), provando que a regra pega, por exemplo, anotação JPA no domínio.
 * As fixtures ficam no pacote {@code arquiteturafixture}, fora da raiz da aplicação, para o Spring não escaneá-las.
 */
class ArchitectureTest {

    private static final String RAIZ = "br.com.portabilidade";
    private static final String FIXTURE = "arquiteturafixture";

    static ArchRule dominioSoDependeDeJava(String raiz) {
        return classes().that().resideInAPackage(raiz + ".domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage(raiz + ".domain..", "java..")
                .because("domain é Java puro: sem Spring, JPA ou Jackson (02, CLAUDE.md §7)")
                .allowEmptyShould(true);
    }

    static ArchRule applicationSoDependeDoDominioEDePortsETransacao(String raiz) {
        return classes().that().resideInAPackage(raiz + ".application..")
                .should().onlyDependOnClassesThat().resideInAnyPackage(raiz + ".domain..", raiz + ".application..",
                        "java..", "org.springframework.transaction..", "org.springframework.stereotype..")
                .because("application depende só de domain, dos próprios ports e de @Transactional/@Service (02)")
                .allowEmptyShould(true);
    }

    static ArchRule applicationNaoPublicaEventosSpring(String raiz) {
        return noClasses().that().resideInAPackage(raiz + ".application..")
                .should().dependOnClassesThat().haveFullyQualifiedName(
                        "org.springframework.context.ApplicationEventPublisher")
                .because("o use case chama NotificadorOperacaoPort; quem publica é adapter.out.notificacao (02)")
                .allowEmptyShould(true);
    }

    static ArchRule adaptersNaoDependemEntreSi(String raiz) {
        return slices().matching(raiz + ".adapter.(*).(*)..")
                .should().notDependOnEachOther()
                .because("adapters dependem de application.port e domain, nunca entre si (02)")
                .allowEmptyShould(true);
    }

    /**
     * Única exceção (D42): as falhas tipadas da Central ({@code CentralIntegracaoException} e subclasses), que o
     * GlobalExceptionHandler traduz para ProblemDetail (06 §4). Ports, records e repositórios continuam proibidos.
     */
    static ArchRule controllersNaoAcessamRepositorios(String raiz) {
        DescribedPredicate<JavaClass> portOuAdapterDeSaida = resideInAnyPackage(raiz + ".adapter.out..",
                raiz + ".application.port.out..")
                .and(not(assignableTo(raiz + ".application.port.out.central.CentralIntegracaoException")));
        return noClasses().that().resideInAPackage(raiz + ".adapter.in.web..")
                .should().dependOnClassesThat(portOuAdapterDeSaida.as("residem em adapter.out ou application.port.out "
                        + "(exceto as falhas da Central)"))
                .orShould().dependOnClassesThat().areAssignableTo("org.springframework.data.repository.Repository")
                .because("controllers falam com use cases (port.in), nunca com repositórios (02)")
                .allowEmptyShould(true);
    }

    private static final Map<String, Function<String, ArchRule>> REGRAS = Map.of(
            "dominio", ArchitectureTest::dominioSoDependeDeJava,
            "application", ArchitectureTest::applicationSoDependeDoDominioEDePortsETransacao,
            "publisher", ArchitectureTest::applicationNaoPublicaEventosSpring,
            "adapters", ArchitectureTest::adaptersNaoDependemEntreSi,
            "controllers", ArchitectureTest::controllersNaoAcessamRepositorios);

    private static final JavaClasses PRODUCAO = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(RAIZ);

    private static final JavaClasses FIXTURES = new ClassFileImporter().importPackages(FIXTURE);

    @ParameterizedTest(name = "produção respeita a regra {0}")
    @ValueSource(strings = {"dominio", "application", "publisher", "adapters", "controllers"})
    void codigoDeProducaoRespeitaARegra(String regra) {
        REGRAS.get(regra).apply(RAIZ).check(PRODUCAO);
    }

    @ParameterizedTest(name = "a regra {0} acusa a violação plantada na fixture")
    @ValueSource(strings = {"dominio", "application", "publisher", "adapters", "controllers"})
    void cadaRegraAcusaAViolacaoPlantada(String regra) {
        EvaluationResult resultado = REGRAS.get(regra).apply(FIXTURE).evaluate(FIXTURES);

        assertThat(resultado.hasViolation()).as("a regra %s não pegou a fixture", regra).isTrue();
    }

    @Test
    void regraDoDominioPegaEspecificamenteAAnotacaoJpa() {
        EvaluationResult resultado = dominioSoDependeDeJava(FIXTURE).evaluate(FIXTURES);

        assertThat(resultado.getFailureReport().getDetails())
                .anyMatch(d -> d.contains("EntidadeVazada") && d.contains("jakarta.persistence.Entity"));
    }

    @Test
    void regraDosControllersPegaPortDeSaidaMasAceitaAsFalhasDaCentral() {
        EvaluationResult resultado = controllersNaoAcessamRepositorios(FIXTURE).evaluate(FIXTURES);

        assertThat(resultado.getFailureReport().getDetails())
                .anyMatch(d -> d.contains("ControllerComPortDeSaida") && d.contains("PortDeSaidaFixture"))
                .anyMatch(d -> d.contains("ControllerComRepositorio") && d.contains("RepositorioFixture"))
                .noneMatch(d -> d.contains("HandlerComExcecaoDaCentral"));
    }

    @Test
    void importacaoDeProducaoNaoIncluiAsFixtures() {
        assertThat(PRODUCAO.stream().map(c -> c.getPackageName())).noneMatch(p -> p.startsWith(FIXTURE));
        assertThat(PRODUCAO.containPackage(RAIZ + ".domain.operacao")).isTrue();
    }
}
