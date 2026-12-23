package com.wego;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Which package may depend on which.
 *
 * The order, from what knows nothing to what knows everything:
 * entity, constant, util, exception → repository → domain → dto → events, demo →
 * service.external → service → view → controller. config and security stand beside the
 * services and know nothing of controllers or pages.
 *
 * A rule that fails here names the class and the line. The fix is to move the code to
 * the side that may know both, not to add an exception to the rule.
 */
@DisplayName("Package dependencies")
class ArchitectureTest {

    private static final String ROOT = "com.wego";

    private static JavaClasses production;

    @BeforeAll
    static void importProductionClasses() {
        production = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
        // With no classes every "no class may…" rule passes
        assertThat(production.size()).as("production classes found").isGreaterThan(200);
    }

    @Test
    @DisplayName("entities, constants, utilities and exceptions depend on nothing else in the application")
    void theBottomKnowsNothing() {
        for (String bottom : new String[] {"entity", "constant", "util", "exception"}) {
            check(classes().that().resideInAPackage(in(bottom))
                    .should().onlyDependOnClassesThat()
                    .resideOutsideOfPackages(allBut(bottom))
                    .because(bottom + " is used from everywhere"));
        }
    }

    @Test
    @DisplayName("repositories know entities and nothing above them")
    void repositories() {
        check(noClasses().that().resideInAPackage(in("repository"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("domain"), in("dto"), in("events"), in("demo"), in("service"), in("view"),
                        in("controller"), in("config"), in("security"), in("migration")));
    }

    @Test
    @DisplayName("the domain does not know services, pages or the web")
    void domain() {
        check(noClasses().that().resideInAPackage(in("domain"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("dto"), in("events"), in("demo"), in("service"), in("view"),
                        in("controller"), in("config"), in("security"), in("migration"))
                .because("the rules of a trip (who may do what, who owes whom) are the same whoever asks"));
    }

    @Test
    @DisplayName("requests and responses do not know who fills or reads them")
    void dto() {
        check(noClasses().that().resideInAPackage(in("dto"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("repository"), in("events"), in("demo"), in("service"), in("view"),
                        in("controller"), in("config"), in("security"), in("migration")));
    }

    @Test
    @DisplayName("events and the demo data do not know the services that use them")
    void eventsAndDemo() {
        check(noClasses().that().resideInAnyPackage(in("events"), in("demo"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("service"), in("view"), in("controller"), in("config"), in("security"),
                        in("migration")));
    }

    @Test
    @DisplayName("clients of other companies' APIs do not know the services that call them")
    void externalClients() {
        check(noClasses().that().resideInAPackage(ROOT + ".service.external..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        ROOT + ".service", in("repository"), in("events"), in("demo"), in("view"),
                        in("controller"), in("security"), in("migration")));
    }

    @Test
    @DisplayName("services do not know pages or controllers")
    void services() {
        check(noClasses().that().resideInAPackage(in("service"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("view"), in("controller"), in("migration"))
                .because("a service answers the same whether a page, the API or a test asks"));
    }

    @Test
    @DisplayName("what a page shows is put together from responses, not from services or the database")
    void views() {
        check(noClasses().that().resideInAPackage(in("view"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("service"), in("repository"), in("events"), in("demo"), in("controller"),
                        in("config"), in("security"), in("migration")));
    }

    @Test
    @DisplayName("configuration and security do not know services, pages or controllers")
    void configAndSecurity() {
        check(noClasses().that().resideInAnyPackage(in("config"), in("security"))
                .should().dependOnClassesThat().resideInAnyPackage(
                        in("service"), in("view"), in("controller"), in("events"), in("demo"),
                        in("migration")));
    }

    @Test
    @DisplayName("the pages and the API do not know each other, and neither reads the database itself")
    void controllers() {
        check(noClasses().that().resideInAPackage(ROOT + ".controller.web..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".controller.api.."));
        check(noClasses().that().resideInAPackage(ROOT + ".controller.api..")
                .should().dependOnClassesThat().resideInAPackage(ROOT + ".controller.web.."));
        check(noClasses().that().resideInAnyPackage(ROOT + ".controller.web..", ROOT + ".controller.api..")
                .should().dependOnClassesThat().resideInAPackage(in("repository"))
                .because("what may be read is decided by a service (PermissionChecker)"));
    }

    @Test
    @DisplayName("nothing but a controller knows a controller")
    void nobodyKnowsControllers() {
        check(noClasses().that().resideOutsideOfPackage(in("controller"))
                .should().dependOnClassesThat().resideInAPackage(in("controller")));
    }

    @Test
    @DisplayName("no two packages depend on each other")
    void noCycles() {
        check(slices().matching(ROOT + ".(*)..").should().beFreeOfCycles());
    }

    private static void check(ArchRule rule) {
        rule.check(production);
    }

    private static String in(String topLevelPackage) {
        return ROOT + "." + topLevelPackage + "..";
    }

    /** Every package of the application except this one. */
    private static String[] allBut(String topLevelPackage) {
        return java.util.stream.Stream.of("entity", "constant", "util", "exception", "repository", "domain",
                        "dto", "events", "demo", "service", "view", "controller", "config", "security",
                        "migration")
                .filter(name -> !name.equals(topLevelPackage))
                .map(ArchitectureTest::in)
                .toArray(String[]::new);
    }
}
