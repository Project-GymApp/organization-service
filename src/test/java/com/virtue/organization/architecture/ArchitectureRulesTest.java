package com.virtue.organization.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Structural rules the build enforces, so the boundaries this service promised
 * cannot erode quietly.
 *
 * <p>These are not style preferences. Each one guards a property the service
 * promises, and the build fails rather than warns.
 */
class ArchitectureRulesTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.virtue.organization");
        // An ArchUnit that cannot read this Java version imports nothing, and every rule
        // below would then pass over an empty set.
        assertThat(classes).as("classes imported for the rules").isNotEmpty();
    }

    /**
     * Business rules live in the service that owns the entity
     * they constrain, not in the transport layer around it.
     */
    @Test
    void domainDoesNotDependOnTheApiLayer() {
        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("..api..")
                .because("business rules must not depend on how they are exposed")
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
     * A published contract is deliberately narrower than the internal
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
     * Nothing may reach the database except through the tenant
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

    /** Nothing may delete business data. */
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

    /**
     * A transaction must not hold its connection and locks while another
     * service answers: under load one slow peer exhausts the pool.
     */
    @Test
    void transactionsMakeNoCallsToOtherServices() {
        methods().that()
                .areAnnotatedWith(org.springframework.transaction.annotation.Transactional.class)
                .or().areDeclaredInClassesThat()
                .areAnnotatedWith(org.springframework.transaction.annotation.Transactional.class)
                .should(notCallAnotherService())
                .because("peers are asked before the write, never during it")
                .allowEmptyShould(true)
                .check(classes);
    }

    /** Tenant-facing endpoints a staff session reaches without any permission, each on purpose. */
    private static final java.util.Set<String> PERMISSION_FREE = java.util.Set.of(
            // The gym's name, currency and timezone every screen needs (012 R-808).
            "com.virtue.organization.api.tenant.TenantController.context()");

    /**
     * A tenant-facing endpoint without a permission check is open to every staff
     * session of the gym, so that must be a decision written down, not an omission.
     */
    @Test
    void tenantFacingEndpointsRequireAPermission() {
        methods().that().areDeclaredInClassesThat().resideInAPackage("..api..")
                .and().areDeclaredInClassesThat().resideOutsideOfPackages("..api.internal..", "..api.operator..")
                .and().areAnnotatedWith(com.tngtech.archunit.base.DescribedPredicate.describe(
                        "a request mapping", annotation -> annotation.getRawType().getPackageName()
                                .equals("org.springframework.web.bind.annotation")
                                && annotation.getRawType().getSimpleName().endsWith("Mapping")))
                .should(requireAPermissionUnlessListed())
                .because("only the endpoints in PERMISSION_FREE are open to any session")
                .check(classes);
        assertThat(PERMISSION_FREE).allMatch(name -> classes.stream()
                .flatMap(c -> c.getMethods().stream())
                .anyMatch(m -> m.getFullName().equals(name)), "every PERMISSION_FREE entry names an endpoint");
    }

    private static ArchCondition<JavaMethod> requireAPermissionUnlessListed() {
        return new ArchCondition<>("carry @PreAuthorize unless listed as permission-free") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean guarded = method.isAnnotatedWith(
                        org.springframework.security.access.prepost.PreAuthorize.class);
                if (!guarded && !PERMISSION_FREE.contains(method.getFullName())) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " has no @PreAuthorize"));
                }
            }
        };
    }

    // Reports each call as a violation, so it is used with methods(), not noMethods():
    // under noMethods() ArchUnit inverts the events and the rule could never fail.
    private static ArchCondition<JavaMethod> notCallAnotherService() {
        return new ArchCondition<>("not call another service") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                method.getCallsFromSelf().stream()
                        .filter(call -> call.getTargetOwner().getPackageName()
                                .startsWith("com.virtue.organization.client"))
                        .forEach(call -> events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " calls " + call.getTarget().getFullName()
                                        + " inside a transaction")));
            }
        };
    }
}
