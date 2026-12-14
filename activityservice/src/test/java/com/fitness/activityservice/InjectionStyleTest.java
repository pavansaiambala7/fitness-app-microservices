package com.fitness.activityservice;

import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noConstructors;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

/**
 * Dependency injection style, enforced on main <em>and</em> test code.
 *
 * <p>Every dependency arrives through a constructor and is stored in a {@code final} field:
 * <ul>
 *   <li>an object can never exist half-initialised - Spring cannot construct it without its
 *       dependencies, and neither can a unit test;</li>
 *   <li>{@code final} fields are safely published to every thread after construction (JLS 17.5),
 *       which matters for singletons shared by all request threads;</li>
 *   <li>a constructor with too many parameters is a visible signal that a class does too much.</li>
 * </ul>
 * Configuration values follow the same rule: constructor-bound {@code @ConfigurationProperties}
 * records instead of {@code @Value} fields.
 */
@AnalyzeClasses(packages = "com.fitness.activityservice")
class InjectionStyleTest {

    @ArchTest
    static final ArchRule noAutowiredFields = noFields().should().beAnnotatedWith(Autowired.class)
            .because("dependencies are passed to the constructor");

    @ArchTest
    static final ArchRule noAutowiredConstructors = noConstructors().should().beAnnotatedWith(Autowired.class)
            .because("a single constructor is used for injection without any annotation");

    @ArchTest
    static final ArchRule noAutowiredMethods = noMethods().should().beAnnotatedWith(Autowired.class)
            .because("setter injection allows partially initialised objects");

    @ArchTest
    static final ArchRule noValueFields = noFields().should().beAnnotatedWith(Value.class)
            .because("configuration is bound to @ConfigurationProperties records through their constructor");

    @ArchTest
    static final ArchRule noInjectFields = noFields().should().beAnnotatedWith("jakarta.inject.Inject")
            .because("dependencies are passed to the constructor");

    @ArchTest
    static final ArchRule componentFieldsAreFinal = fields()
            .that().areDeclaredInClassesThat().areMetaAnnotatedWith(Component.class)
            .and().areNotStatic()
            .should().beFinal()
            .allowEmptyShould(true)
            .because("a component's dependencies are set once, in its constructor");
}
