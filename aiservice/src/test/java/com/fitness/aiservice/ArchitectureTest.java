package com.fitness.aiservice;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** Layering rules, enforced on every build. */
@AnalyzeClasses(packages = "com.fitness.aiservice", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotUseRepositoriesOrEntities = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAnyPackage("..recommendation.model..")
            .orShould().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
            .because("controllers delegate to services and speak DTOs");

    @ArchTest
    static final ArchRule ragDoesNotKnowAboutRecommendations = noClasses()
            .that().resideInAPackage("..rag..")
            .should().dependOnClassesThat().resideInAnyPackage("..recommendation..", "..web..", "..messaging..")
            .because("retrieval is a lower layer that generation builds on, not the other way round");

    @ArchTest
    static final ArchRule geminiIsIsolated = noClasses()
            .that().resideInAPackage("..gemini..")
            .should().dependOnClassesThat().resideInAnyPackage("..recommendation..", "..rag..", "..web..");

    @ArchTest
    static final ArchRule noLombok = noClasses().should().dependOnClassesThat().resideInAPackage("lombok..");
}
