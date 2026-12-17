package uk.gov.hmcts.ccd.sdk.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.jackson.TaskListFieldsIgnorer;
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
   */
  @Bean
  public static BeanPostProcessor ccdUnwrappedPrefixObjectMapperPostProcessor() {
    return new MapperPostProcessor();
  }

  /**
   * Once every singleton exists, lets each mapper bean read case data that CCD returns with the fields a task list
   * generates. Nothing is resolved while beans are being created, and reading does no lookups.
   */
  @Bean
  public static SmartInitializingSingleton ccdTaskListFieldsRegistrar(
      ObjectProvider<ResolvedConfigRegistry> registry, ObjectProvider<ObjectMapper> mappers) {
    return () -> registry.ifAvailable(resolved ->
        mappers.stream().forEach(mapper -> TaskListFieldsIgnorer.register(mapper, resolved)));
  }

  private static final class MapperPostProcessor implements BeanPostProcessor {

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
      if (bean instanceof ObjectMapper mapper) {
        mapper.registerModule(new UnwrappedPrefixModule());
      }
      return bean;
    }
  }
}
