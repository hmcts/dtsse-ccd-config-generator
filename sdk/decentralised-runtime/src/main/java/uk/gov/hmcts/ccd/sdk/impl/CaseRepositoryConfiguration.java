package uk.gov.hmcts.ccd.sdk.impl;

import org.springframework.beans.factory.InjectionPoint;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.core.ResolvableType;
import uk.gov.hmcts.ccd.sdk.CaseRepository;

/**
 * Provides a {@link CaseRepository} for whichever case and state types it is injected as, so a service declares no
 * bean of its own. Each injection point gets its own repository, which knows the types it was declared with.
 */
@Configuration(proxyBeanMethods = false)
class CaseRepositoryConfiguration {

  static final String CCD_SDK_CASE_REPOSITORY = "ccdSdkCaseRepository";

  /**
   * Named so that it does not clash with a service's own bean called {@code caseRepository}.
   *
   * <p>The projection service is looked up on first use, not when the repository is created: it holds every
   * {@link uk.gov.hmcts.ccd.sdk.CaseView}, and a view may depend on a bean that holds a repository.
   */
  @Bean(CCD_SDK_CASE_REPOSITORY)
  @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
  @SuppressWarnings({"rawtypes", "unchecked"})
  CaseRepository ccdSdkCaseRepository(InjectionPoint injectionPoint,
                                     ObjectProvider<CaseProjectionService> projectionService) {
    ResolvableType declared = declaredType(injectionPoint).as(CaseRepository.class);
    Class caseType = declared.getGeneric(0).resolve(Object.class);
    Class stateType = declared.getGeneric(1).resolve(Enum.class);
    return caseReference -> projectionService.getObject().find(caseReference, caseType, stateType);
  }

  private static ResolvableType declaredType(InjectionPoint injectionPoint) {
    if (injectionPoint instanceof DependencyDescriptor descriptor) {
      // Accounts for nesting, as in ObjectProvider<CaseRepository<CaseData, State>>.
      return descriptor.getResolvableType();
    }
    return injectionPoint.getField() != null
        ? ResolvableType.forField(injectionPoint.getField())
        : ResolvableType.forMethodParameter(injectionPoint.getMethodParameter());
  }
}
