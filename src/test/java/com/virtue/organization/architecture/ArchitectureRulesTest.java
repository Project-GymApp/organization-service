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

class ArchitectureRulesTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.virtue.organization");
        assertThat(classes).as("classes imported for the rules").isNotEmpty();
    }

    @Test
    void domainDoesNotDependOnTheApiLayer() {
        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("..api..")
                .because("business rules must not depend on how they are exposed")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void controllersDoNotUseRepositoriesDirectly() {
        noClasses().that().resideInAPackage("..api..")
                .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
                .because("a controller that queries storage directly is a business rule in the wrong place")
                .allowEmptyShould(true)
                .check(classes);
    }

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

    @Test
    void noRepositoryExposesDelete() {
        noMethods().that().areDeclaredInClassesThat().haveSimpleNameEndingWith("Repository")
                .and().areDeclaredInClassesThat().resideOutsideOfPackage("..events..")
                .should().haveNameStartingWith("delete")
                .because("business records are archived or deactivated, never deleted")
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void layersArePackagedByBusinessModule() {
        classes().that().resideInAPackage("..domain..")
                .should().resideInAnyPackage("..domain.tenant..", "..domain.branch..",
                        "..domain.configuration..", "..domain.page..", "..domain")
                .because("the domain is organised by business module, not by file type")
                .allowEmptyShould(true)
                .check(classes);
    }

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

    private static final java.util.Set<String> PERMISSION_FREE = java.util.Set.of(
            "com.virtue.organization.api.tenant.TenantController.context()",
            "com.virtue.organization.api.page.PageGymController.get()");

    @Test
    void tenantFacingEndpointsRequireAPermission() {
        methods().that().areDeclaredInClassesThat().resideInAPackage("..api..")
                .and().areDeclaredInClassesThat().resideOutsideOfPackages("..api.internal..", "..api.operator..",
                        "..api.publicpage..")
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
