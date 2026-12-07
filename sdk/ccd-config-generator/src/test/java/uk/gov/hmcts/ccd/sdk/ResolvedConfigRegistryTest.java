package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.Event;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class ResolvedConfigRegistryTest {

  @Test
  public void cataloguesConfigsAndAppliesPreEventHooks() {
    ResolvedCCDConfig<CaseData, State, UserRole> config = baseConfig("TEST");
    config.preEventHooks.add(data -> {
      data.put("touched", true);
      return data;
    });
    config.events = ImmutableMap.of();

    ResolvedConfigRegistry registry = new ResolvedConfigRegistry(List.of(config));

    assertThat(registry.getAll()).containsExactly(config);
    assertThat(registry.find("TEST")).contains(config);
    assertThat(registry.getRequired("TEST")).isSameAs(config);
    assertThat(registry.asMap()).containsKey("TEST");
    assertThat(registry.applyPreEventHooks("TEST", new java.util.HashMap<>()))
        .containsEntry("touched", true);
    assertThatThrownBy(() -> registry.getRequired("missing"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("No config for case type");
  }

  @Test
  public void synthesisesDocumentUpdatedEventAndRejectsUnknownEvents() {
    ResolvedCCDConfig<CaseData, State, UserRole> config = baseConfig("TEST");
    Event.EventBuilder<CaseData, UserRole, State> eventBuilder = Event.EventBuilder.builder(
        "existing", CaseData.class, new PropertyUtils(), Set.of(State.Open), Set.of(State.Open)
    );
    Event<CaseData, UserRole, State> existing = eventBuilder.name("Existing").doBuild();
    config.events = ImmutableMap.of("existing", existing);

    ResolvedConfigRegistry registry = new ResolvedConfigRegistry(List.of(config));

    Event<?, ?, ?> synthesised = registry.getRequiredEvent("TEST", "DocumentUpdated");
    assertThat(synthesised.getId()).isEqualTo("DocumentUpdated");
    assertThat(synthesised.getName()).isEqualTo("Document updated");
    assertThat(synthesised.getDescription())
        .contains("Synthetic system event");

    assertThat(registry.getRequiredEvent("TEST", "existing")).isSameAs(existing);
    assertThatThrownBy(() -> registry.getRequiredEvent("TEST", "missing-event"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("No event missing-event");
  }

  @Test
  public void labelForStateHandlesMissingConfigAndNullState() {
    ResolvedCCDConfig<CaseData, State, UserRole> config = baseConfig("TEST");
    config.stateLabel("Open", "Opened");
    config.events = ImmutableMap.of();

    ResolvedConfigRegistry registry = new ResolvedConfigRegistry(List.of(config));

    assertThat(registry.labelForState("TEST", "Open")).contains("Opened");
    assertThat(registry.labelForState("TEST", null)).isEmpty();
    assertThat(registry.labelForState("missing", "Open")).isEmpty();
  }

  private static ResolvedCCDConfig<CaseData, State, UserRole> baseConfig(String caseType) {
    ResolvedCCDConfig<CaseData, State, UserRole> config = new ResolvedCCDConfig<>(
        CaseData.class, State.class, UserRole.class, Map.of(), ImmutableSet.copyOf(State.values()));
    config.caseType = caseType;
    return config;
  }
}
