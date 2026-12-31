package de.jeffrey_groneberg.kidsgptlive;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * The rules for the inside of the app. A class that breaks one of them breaks the build.
 *
 * <p>The services in the middle know nothing about the web, the database or Azure. They say in {@code service.port} what they need, and
 * {@code client} fulfils it. So a model or a service can be replaced without touching the talk itself.
 */
@AnalyzeClasses(packages = "de.jeffrey_groneberg.kidsgptlive", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule DEPENDENCIES_POINT_INWARD = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("rest").definedBy("..kidsgptlive.rest..")
            .layer("dto").definedBy("..kidsgptlive.dto..")
            .layer("client").definedBy("..kidsgptlive.client..")
            .layer("service").definedBy("..kidsgptlive.service..")
            .layer("dao").definedBy("..kidsgptlive.dao..")
            .layer("telemetry").definedBy("..kidsgptlive.telemetry..")
            .layer("config").definedBy("..kidsgptlive.config..")
            .layer("model").definedBy("..kidsgptlive.model..")
            .whereLayer("rest").mayNotBeAccessedByAnyLayer()
            .whereLayer("client").mayNotBeAccessedByAnyLayer()
            .whereLayer("dto").mayOnlyBeAccessedByLayers("rest")
            .whereLayer("dao").mayOnlyBeAccessedByLayers("service")
            .whereLayer("service").mayOnlyBeAccessedByLayers("rest", "client")
            .whereLayer("telemetry").mayOnlyBeAccessedByLayers("service", "client")
            .whereLayer("config").mayOnlyBeAccessedByLayers("service", "client", "dao")
            .whereLayer("model").mayNotAccessAnyLayer();

    @ArchTest
    static final ArchRule NO_PACKAGE_NEEDS_ITSELF_IN_A_CIRCLE = slices().matching("de.jeffrey_groneberg.kidsgptlive.(**)").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule PORTS_KNOW_NO_TECHNOLOGY = classes().that().resideInAPackage("..service.port..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..kidsgptlive.model..", "..service.port..");

    @ArchTest
    static final ArchRule ONLY_THE_CLIENTS_KNOW_OTHER_COMPUTERS = noClasses().that().resideOutsideOfPackage("..kidsgptlive.client..")
            .should().dependOnClassesThat().resideInAnyPackage("java.net.http..", "com.azure..", "com.microsoft..");

    @ArchTest
    static final ArchRule AZURE_HAS_ONE_PLACE = noClasses().that().resideOutsideOfPackage("..client.azure..")
            .should().dependOnClassesThat().resideInAnyPackage("com.azure..");

    @ArchTest
    static final ArchRule THE_COPILOT_SDK_HAS_ONE_PLACE = noClasses().that().resideOutsideOfPackage("..client.copilot..")
            .should().dependOnClassesThat().resideInAnyPackage("com.microsoft.copilot..");

    @ArchTest
    static final ArchRule ONLY_REST_KNOWS_THE_WEB = noClasses().that().resideOutsideOfPackage("..kidsgptlive.rest..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "org.springframework.http..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule THE_DATABASE_STAYS_BEHIND_THE_SERVICES = noClasses()
            .that().resideOutsideOfPackages("..kidsgptlive.dao..", "..kidsgptlive.model..", "..service.impl..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.data..", "jakarta.persistence..", "java.sql..");

    @ArchTest
    static final ArchRule TRACES_ONLY_THROUGH_TELEMETRY = noClasses()
            .that().resideOutsideOfPackages("..kidsgptlive.telemetry..", "..client.azure..")
            .should().dependOnClassesThat().resideInAnyPackage("io.opentelemetry..")
            .because("the package telemetry makes sure that nothing gets into a trace that somebody has said");

    @ArchTest
    static final ArchRule CONTROLLERS_ARE_HIDDEN = classes().that().resideInAPackage("..kidsgptlive.rest..").should().notBePublic();

    @ArchTest
    static final ArchRule SERVICES_ARE_USED_THROUGH_THEIR_INTERFACE = classes().that().haveSimpleNameEndingWith("ServiceImpl")
            .should().notBePublic().andShould().implement(com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage("..kidsgptlive.service"));

    @ArchTest
    static final ArchRule SETTINGS_COME_FROM_ONE_PLACE = noClasses().that().doNotHaveSimpleName("KidsGptLiveApplication")
            .should().callMethod(System.class, "getenv").orShould().callMethod(System.class, "getenv", String.class);

    @ArchTest
    static final ArchRule NOTHING_IS_INJECTED_INTO_FIELDS = NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

    @ArchTest
    static final ArchRule NOBODY_PRINTS = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule THERE_IS_ONE_LOG = NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;
}
