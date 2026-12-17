package uk.gov.hmcts.ccd.sdk.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.jackson.TaskListFieldsHandler;
import uk.gov.hmcts.ccd.sdk.jackson.UnwrappedPrefixModule;

/**
 * Auto-configured so every service using the SDK gets the Jackson fixes without having to
 * component-scan {@code uk.gov.hmcts.ccd.sdk}.
 */
@AutoConfiguration
public class CcdJacksonConfiguration {

  /**
   * Registers {@link UnwrappedPrefixModule} on every Jackson 2 mapper bean, including mappers a
   * service builds itself, so case data behind a prefixed {@code @JsonUnwrapped} is read intact.
   * Also lets each mapper read case data that CCD returns with the fields a task list generates.
   */
  @Bean
  public static BeanPostProcessor ccdUnwrappedPrefixObjectMapperPostProcessor() {
    return new MapperPostProcessor();
  }

  private static final class MapperPostProcessor implements BeanPostProcessor, BeanFactoryAware {

    private BeanFactory beanFactory;

    @Override
    public void setBeanFactory(BeanFactory beanFactory) {
      this.beanFactory = beanFactory;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
      if (bean instanceof ObjectMapper mapper) {
        mapper.registerModule(new UnwrappedPrefixModule());
        mapper.addHandler(new TaskListFieldsHandler(
            () -> beanFactory.getBeanProvider(ResolvedConfigRegistry.class).getIfAvailable()));
      }
      return bean;
    }
  }
}
