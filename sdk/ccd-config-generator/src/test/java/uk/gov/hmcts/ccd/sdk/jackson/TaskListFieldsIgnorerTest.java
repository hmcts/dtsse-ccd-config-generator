package uk.gov.hmcts.ccd.sdk.jackson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.junit.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import uk.gov.hmcts.ccd.sdk.ConfigBuilderImpl;
import uk.gov.hmcts.ccd.sdk.ResolvedCCDConfig;
import uk.gov.hmcts.ccd.sdk.ResolvedConfigRegistry;
import uk.gov.hmcts.ccd.sdk.api.CCD;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.TypedPropertyGetter;
import uk.gov.hmcts.ccd.sdk.api.callback.SubmitResponse;
import uk.gov.hmcts.ccd.sdk.config.CcdJacksonConfiguration;
import uk.gov.hmcts.ccd.sdk.tasklist.TaskListCase;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;

public class TaskListFieldsIgnorerTest {

  private static final String GENERATED = """
      {"aboutYouStatus":"DONE","aboutYouEntryPage":"aboutPage","makeClaimTaskListShown":"Yes"}""";

  @Value
  @Builder
  @Jacksonized
  public static class BuiltCase {
    @CCD(label = "Name")
    String name;
  }

  private static <T> ResolvedCCDConfig<T, State, UserRole> config(Class<T> type, String caseType,
                                                                  TypedPropertyGetter<T, ?> answer) {
    var config = new ResolvedCCDConfig<>(type, State.class, UserRole.class, Map.of(),
        ImmutableSet.copyOf(State.values()));
    var builder = new ConfigBuilderImpl<>(config);
    builder.caseType(caseType, "Task list", "Task list case type");
    builder.jurisdiction("TLJ", "Task list jurisdiction", "Jurisdiction");
    builder.decentralisedEvent("makeClaim", event -> SubmitResponse.<State>defaultResponse(),
            event -> event.caseData())
        .forStates(State.Open).name("Make a claim").grant(Permission.CRU, UserRole.LOCAL_AUTHORITY)
        .taskList(t -> t.tab("nextSteps")).fields()
        .section("aboutYou", "About you", s -> { }).page("aboutPage").mandatory(answer);
    return builder.build();
  }

  private static ResolvedConfigRegistry registry() {
    return new ResolvedConfigRegistry(List.of(
        config(TaskListCase.class, "TL_PLAIN", TaskListCase::getCountry),
        config(BuiltCase.class, "TL_BUILT", BuiltCase::getName)));
  }

  @Test
  public void aStrictMapperReadsGeneratedFieldsIntoAPlainCaseClassAndABuilderCaseClass() throws Exception {
    var mapper = new ObjectMapper();
    TaskListFieldsIgnorer.register(mapper, registry());

    var plain = mapper.readValue(GENERATED.replace("}", ",\"country\":\"Wales\"}"), TaskListCase.class);
    var built = mapper.readValue(GENERATED.replace("}", ",\"name\":\"Ada\"}"), BuiltCase.class);

    assertThat(plain.getCountry()).isEqualTo("Wales");
    assertThat(built.getName()).isEqualTo("Ada");
  }

  @Test
  public void ignoralsAlreadyConfiguredForTheCaseClassAreKept() throws Exception {
    var mapper = new ObjectMapper();
    mapper.configOverride(TaskListCase.class).setIgnorals(JsonIgnoreProperties.Value.forIgnoredProperties("legacy"));
    TaskListFieldsIgnorer.register(mapper, registry());

    var read = mapper.readValue(GENERATED.replace("}", ",\"legacy\":\"x\",\"country\":\"Wales\"}"),
        TaskListCase.class);

    assertThat(read.getCountry()).isEqualTo("Wales");
  }

  @Test
  public void aStrictMapperStillRejectsAnUnknownProperty() {
    var mapper = new ObjectMapper();
    TaskListFieldsIgnorer.register(mapper, registry());

    org.assertj.core.api.Assertions.assertThatThrownBy(
        () -> mapper.readValue("{\"surprise\":\"x\"}", BuiltCase.class)).isInstanceOf(Exception.class);
  }

  @Test
  public void nothingIsResolvedWhileTheMappersAreCreatedAndEveryMapperIsRegisteredAfterwards() {
    var resolved = new AtomicInteger();
    var resolvedWhenMapperWasCreated = new AtomicInteger(-1);
    new ApplicationContextRunner()
        .withUserConfiguration(CcdJacksonConfiguration.class)
        .withBean(ObjectMapper.class, ObjectMapper::new)
        .withBean(ResolvedConfigRegistry.class, () -> new ResolvedConfigRegistry(new CountingProvider(resolved)))
        .withBean("probe", BeanPostProcessor.class, () -> new BeanPostProcessor() {
          @Override
          public Object postProcessAfterInitialization(Object bean, String beanName) {
            if (bean instanceof ObjectMapper) {
              resolvedWhenMapperWasCreated.set(resolved.get());
            }
            return bean;
          }
        })
        .run(context -> {
          assertThat(resolvedWhenMapperWasCreated.get()).isZero();
          var mapper = context.getBean(ObjectMapper.class);
          assertThat(mapper.readValue(GENERATED.replace("}", ",\"name\":\"Ada\"}"), BuiltCase.class).getName())
              .isEqualTo("Ada");
          assertThat(mapper.readValue(GENERATED, TaskListCase.class)).isNotNull();
        });
  }

  private static final class CountingProvider implements ObjectProvider<List<ResolvedCCDConfig<?, ?, ?>>> {
    private final AtomicInteger resolved;

    private CountingProvider(AtomicInteger resolved) {
      this.resolved = resolved;
    }

    @Override
    public List<ResolvedCCDConfig<?, ?, ?>> getObject() {
      resolved.incrementAndGet();
      return List.copyOf(registry().getAll());
    }

    @Override
    public List<ResolvedCCDConfig<?, ?, ?>> getObject(Object... args) {
      return getObject();
    }

    @Override
    public List<ResolvedCCDConfig<?, ?, ?>> getIfAvailable() {
      return getObject();
    }

    @Override
    public List<ResolvedCCDConfig<?, ?, ?>> getIfUnique() {
      return getObject();
    }
  }
}
