package com.venuenexus.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.venuenexus.common.repository.TenantScopedRepository;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.venuenexus", importOptions = ImportOption.DoNotIncludeTests.class)
public class ArchitectureBoundaryTest {

    @ArchTest
    static final ArchRule controllers_must_not_access_repositories_directly =
            noClasses().that().areAnnotatedWith(RestController.class)
                    .or().areAnnotatedWith(Controller.class)
                    .should().dependOnClassesThat().areAnnotatedWith(Repository.class)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule common_must_not_depend_on_feature_modules =
            noClasses().that().resideInAPackage("com.venuenexus.common..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.venuenexus.venue..",
                            "com.venuenexus.identity..",
                            "com.venuenexus.resource..",
                            "com.venuenexus.platform..",
                            "com.venuenexus.otp..",
                            "com.venuenexus.session..",
                            "com.venuenexus.catalogue..",
                            "com.venuenexus.cart..",
                            "com.venuenexus.order.."
                    );

    @ArchTest
    static final ArchRule no_cyclic_dependencies_between_modules =
            slices().matching("com.venuenexus.(*)..")
                    .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule sprint2_tenant_repositories_must_extend_tenant_scoped_repository =
            classes().that().resideInAnyPackage(
                            "com.venuenexus.otp.repository..",
                            "com.venuenexus.session.repository..",
                            "com.venuenexus.catalogue.repository..",
                            "com.venuenexus.cart.repository..",
                            "com.venuenexus.order.repository.."
                    )
                    .and().areInterfaces()
                    .should().beAssignableTo(TenantScopedRepository.class);
}
