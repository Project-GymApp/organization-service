package com.virtue.organization.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Structural rules the build enforces, so the boundaries this service promised
 * cannot erode quietly.
 *
 * <p>These are not style preferences. Each one guards a property the constitution
 * or the specification requires, and the build fails rather than warns.
 */
class ArchitectureRulesTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.virtue.organization");
    }

    /**
     * Constitution VI: business rules live in the service that owns the entity
     * they constrain, not in the transport layer around it.
     */
    @Test
    void domainDoesNotDependOnTheApiLayer() {
        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("..api..")
                .because("business rules must not depend on how they are exposed")
                // Empty until Phase 4 adds domain classes; the rule is live from then on.
                .allowEmptyShould(true)
                .check(classes);
    }

    /** Controllers coordinate; they do not reach past the domain into storage. */
    @Test
    void controllersDoNotUseRepositoriesDirectly() {
        noClasses().that().resideInAPackage("..api..")
                .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
                .because("a controller that queries storage directly is a business rule in the wrong place")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * 001 FR-254: a published contract is deliberately narrower than the internal
     * model, so entities are never serialised onto the wire.
     */
    @Test
    void controllersDoNotReturnEntities() {
        noMethods().that().areDeclaredInClassesThat().resideInAPackage("..api..")
                .should().haveRawReturnType(
                        com.tngtech.archunit.base.DescribedPredicate.describe(
                                "an @Entity type",
                                javaClass -> javaClass.isAnnotatedWith(jakarta.persistence.Entity.class)))
                .because("entities must not leak into published contracts")
                .allowEmptyShould(true)
                .check(classes);
    }

    /**
     * Constitution II: nothing may reach the database except through the tenant
     * scoped datasource, which is what makes row-level security unbypassable.
     */
    @Test
    void nothingObtainsConnectionsOutsideThePersistenceLayer() {
        noClasses().that().resideOutsideOfPackage("..persistence..")
                .should().callMethodWhere(
                        com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                                com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner(
                                        com.tngtech.archunit.base.DescribedPredicate.describe(
                                                "javax.sql.DataSource",
                                                javaClass -> javaClass.isAssignableTo(javax.sql.DataSource.class)))))
                .because("every connection must come from the tenant-scoped datasource")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** Nothing may delete business data (Constitution VII). */
    @Test
    void noRepositoryExposesDelete() {
        noMethods().that().areDeclaredInClassesThat().haveSimpleNameEndingWith("Repository")
                .and().areDeclaredInClassesThat().resideOutsideOfPackage("..events..")
                .should().haveNameStartingWith("delete")
                .because("business records are archived or deactivated, never deleted")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** Every package states its responsibility, so the boundary is written down. */
    @Test
    void layersArePackagedByBusinessModule() {
        classes().that().resideInAPackage("..domain..")
                .should().resideInAnyPackage("..domain.tenant..", "..domain.branch..",
                        "..domain.configuration..", "..domain")
                .because("the domain is organised by business module, not by file type")
                .allowEmptyShould(true)
                .check(classes);
    }
}
