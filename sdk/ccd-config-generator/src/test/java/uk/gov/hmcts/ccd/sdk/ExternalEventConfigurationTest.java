package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.common.collect.ImmutableSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventId;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalEventStates;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalStartResponse;
import uk.gov.hmcts.ccd.sdk.api.external.ExternalSubmitResponse;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

/** Configuration mistakes an external event refuses when it is declared, rather than at runtime in CCD. */
public class ExternalEventConfigurationTest {

    private static final ExternalEventId<Void, String> NOTE = ExternalEventId.of("note", String.class);
    private static final ExternalEventId<String, String> WITH_START =
        ExternalEventId.of("withStart", String.class, String.class);

    @Test
    public void anExternalEventNeedsAStateToActOn() {
        assertThatThrownBy(() -> newBuilder().externalEvent(NOTE, submit -> accepted()).forStates())
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("needs at least one state");
    }

    @Test
    public void registersForStateAndAllStatesWithMetadata() {
        var forState = newBuilder().externalEvent(NOTE, submit -> accepted())
            .forState(State.Open)
            .name("Note")
            .description("Adds a note")
            .showCondition("x=\"y\"")
            .grant(Set.of(Permission.C), UserRole.LOCAL_AUTHORITY)
            .nonConcurrent();
        assertThat(forState).isNotNull();

        var forStates = newBuilder().externalEvent(NOTE, submit -> accepted())
            .forStates(State.Open, State.Submitted)
            .description("Multi-state note");
        assertThat(forStates).isNotNull();

        var allStates = newBuilder().externalEvent(NOTE, submit -> accepted()).forAllStates();
        assertThat(allStates).isNotNull();

        ExternalEventStates<CaseData, UserRole, State, Void, String> duplicate =
            newBuilder().externalEvent(NOTE, submit -> accepted());
        duplicate.forState(State.Open);
        assertThatThrownBy(duplicate::forAllStates)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("already has its states");
    }

    @Test
    public void onStartRequiresADeclaredStartType() {
        assertThatThrownBy(() -> newBuilder().externalEvent(NOTE, submit -> accepted())
            .forState(State.Open)
            .onStart(request -> null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("declares no start type");

        var withStart = newBuilder().externalEvent(WITH_START, submit -> accepted())
            .forState(State.Open)
            .onStart(request -> ExternalStartResponse.started("hello"));
        assertThat(withStart).isNotNull();
    }

    private static ExternalSubmitResponse<State> accepted() {
        return ExternalSubmitResponse.accepted("Noted", "Noted");
    }

    private static ConfigBuilderImpl<CaseData, State, UserRole> newBuilder() {
        var config = new ResolvedCCDConfig<>(CaseData.class, State.class, UserRole.class, Map.of(),
            ImmutableSet.copyOf(State.values()));
        var builder = new ConfigBuilderImpl<>(config);
        builder.caseType("TEST_CASE_TYPE", "Test", "Test case type");
        return builder;
    }
}
