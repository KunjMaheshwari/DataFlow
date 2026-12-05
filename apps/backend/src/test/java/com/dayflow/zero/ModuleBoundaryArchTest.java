package com.dayflow.zero;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Enforces modular monolith package boundaries defined in ARCHITECTURE.md.
 */
@AnalyzeClasses(
        packages = "com.dayflow.zero",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class ModuleBoundaryArchTest {

    @ArchTest
    static final ArchRule commonMustNotDependOnFeatureModules = noClasses()
            .that().resideInAPackage("..common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..security..",
                    "..system..",
                    "..capture..",
                    "..commitments..",
                    "..knowledge..",
                    "..documents..",
                    "..ai..",
                    "..backup.."
            );

    @ArchTest
    static final ArchRule securityMustOnlyDependOnCommon = noClasses()
            .that().resideInAPackage("..security..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..system..",
                    "..capture..",
                    "..commitments..",
                    "..knowledge..",
                    "..documents..",
                    "..ai..",
                    "..backup.."
            );

    @ArchTest
    static final ArchRule repositoriesMustNotBeAccessedAcrossModules = noClasses()
            .that().resideOutsideOfPackage("..system..")
            .should().dependOnClassesThat().resideInAPackage("..system.repository..");
}
