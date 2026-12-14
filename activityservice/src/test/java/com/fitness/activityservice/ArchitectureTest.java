package com.fitness.activityservice;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Layering and style rules, enforced on every build. */
@AnalyzeClasses(packages = "com.fitness.activityservice", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..repository..")
            .because("controllers delegate to services, which own transactions");

    @ArchTest
    static final ArchRule controllersDoNotUseEntities = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..model..")
            .because("entities never leave a transaction; the API speaks DTOs");

    @ArchTest
    static final ArchRule repositoriesDoNotDependOnServices = noClasses()
            .that().resideInAPackage("..repository..")
            .should().dependOnClassesThat().resideInAnyPackage("..service..", "..web..");

    @ArchTest
    static final ArchRule noLombok = noClasses()
            .should().dependOnClassesThat().resideInAPackage("lombok..");
}
