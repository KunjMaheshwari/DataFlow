package com.dayflow.zero;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Enforces modular monolith package boundaries and layered dependency direction
 * defined in ARCHITECTURE.md and docs/backend/BACKEND_ENGINEERING_STANDARDS.md.
 */
@AnalyzeClasses(
        packages = "com.dayflow.zero",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class ModuleBoundaryArchTest {

    @ArchTest
    static final ArchRule modulesMustBeFreeOfCycles = slices()
            .matching("com.dayflow.zero.(*)..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule commonMustNotDependOnFeatureModules = noClasses()
            .that().resideInAPackage("..common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..security..",
                    "..system..",
                    "..profile..",
                    "..inbox..",
                    "..tasks..",
                    "..capture..",
                    "..commitments..",
                    "..calendar..",
                    "..reminders..",
                    "..dashboard..",
                    "..personaladmin..",
                    "..search..",
                    "..knowledge..",
                    "..documents..",
                    "..ai..",
                    "..automation..",
                    "..backup.."
            );

    @ArchTest
    static final ArchRule securityMustOnlyDependOnCommon = noClasses()
            .that().resideInAPackage("..security..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..system..",
                    "..profile..",
                    "..inbox..",
                    "..tasks..",
                    "..capture..",
                    "..commitments..",
                    "..calendar..",
                    "..reminders..",
                    "..dashboard..",
                    "..personaladmin..",
                    "..search..",
                    "..knowledge..",
                    "..documents..",
                    "..ai..",
                    "..automation..",
                    "..backup.."
            );

    @ArchTest
    static final ArchRule apiLayerMustNotDirectlyAccessInfrastructure = noClasses()
            .that().resideInAPackage("..api..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..");

    @ArchTest
    static final ArchRule domainLayerMustRemainPureAndFrameworkIndependent = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..api..",
                    "..application..",
                    "..infrastructure..",
                    "org.springframework.web..",
                    "org.springframework.jdbc.."
            );

    @ArchTest
    static final ArchRule infrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..system..")
            .should().dependOnClassesThat().resideInAPackage("..system.infrastructure..");

    @ArchTest
    static final ArchRule profileInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..profile..")
            .should().dependOnClassesThat().resideInAPackage("..profile.infrastructure..");

    @ArchTest
    static final ArchRule inboxInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..inbox..")
            .should().dependOnClassesThat().resideInAPackage("..inbox.infrastructure..");

    @ArchTest
    static final ArchRule tasksInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..tasks..")
            .should().dependOnClassesThat().resideInAPackage("..tasks.infrastructure..");

    @ArchTest
    static final ArchRule commitmentsInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..commitments..")
            .should().dependOnClassesThat().resideInAPackage("..commitments.infrastructure..");

    @ArchTest
    static final ArchRule calendarInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..calendar..")
            .should().dependOnClassesThat().resideInAPackage("..calendar.infrastructure..");

    @ArchTest
    static final ArchRule remindersInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..reminders..")
            .should().dependOnClassesThat().resideInAPackage("..reminders.infrastructure..");

    @ArchTest
    static final ArchRule personalAdminInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..personaladmin..")
            .should().dependOnClassesThat().resideInAPackage("..personaladmin.infrastructure..");

    @ArchTest
    static final ArchRule documentsInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..documents..")
            .should().dependOnClassesThat().resideInAPackage("..documents.infrastructure..");

    @ArchTest
    static final ArchRule searchInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..search..")
            .should().dependOnClassesThat().resideInAPackage("..search.infrastructure..");

    @ArchTest
    static final ArchRule aiInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..ai..")
            .should().dependOnClassesThat().resideInAPackage("..ai.infrastructure..");

    @ArchTest
    static final ArchRule dashboardInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..dashboard..")
            .should().dependOnClassesThat().resideInAPackage("..dashboard.infrastructure..");

    @ArchTest
    static final ArchRule automationInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..automation..")
            .should().dependOnClassesThat().resideInAPackage("..automation.infrastructure..");

    @ArchTest
    static final ArchRule backupInfrastructureMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..backup..")
            .should().dependOnClassesThat().resideInAPackage("..backup.infrastructure..");
}
