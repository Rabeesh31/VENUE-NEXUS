package com.venuenexus.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.venuenexus.session.domain.CustomerSession;
import com.venuenexus.session.repository.CustomerSessionRepository;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.venuenexus", importOptions = ImportOption.DoNotIncludeTests.class)
class Stage1ArchitectureTest {

    @ArchTest
    static final ArchRule sessionApiDoesNotDependOnStandaloneOrFrameworks =
            noClasses().that().resideInAPackage("..session.api..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("..standalone..", "..session.domain..", "..session.repository..", "org.springframework..", "jakarta..");

    @ArchTest
    static final ArchRule portsDoNotDependOnStandalone =
            noClasses().that().resideInAPackage("..port..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..standalone..");

    @ArchTest
    static final ArchRule controllersDoNotAccessRepositories =
            noClasses().that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat()
                    .resideInAPackage("..repository..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule onlySessionServiceUsesCustomerSessionRepository =
            noClasses().that().resideOutsideOfPackages("..session.service..", "..session.repository..")
                    .should().dependOnClassesThat()
                    .areAssignableTo(CustomerSessionRepository.class);

    @ArchTest
    static final ArchRule onlySessionServiceMutatesCustomerSessionState =
            noClasses().that().resideOutsideOfPackages("..session.service..", "..session.domain..")
                    .should().callMethodWhere(
                            com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                                    com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner(
                                            com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo(CustomerSession.class)
                                    )
                            ).and(com.tngtech.archunit.core.domain.JavaCall.Predicates.target(
                                    com.tngtech.archunit.core.domain.properties.HasName.Predicates.name("applyTransition")
                            ))
                    );

    @ArchTest
    static final ArchRule noRazorpaySdkOrPaymentRepositoriesOutsidePaymentModule =
            noClasses().that().resideOutsideOfPackage("..payment..")
                    .should().dependOnClassesThat()
                    .resideInAnyPackage("com.razorpay..", "..payment.repository..")
                    .allowEmptyShould(true);
}
