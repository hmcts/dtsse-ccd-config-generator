package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.common.collect.ImmutableSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import uk.gov.hmcts.ccd.sdk.api.CCDAccessGroup;
import uk.gov.hmcts.ccd.sdk.api.HasRole;
import uk.gov.hmcts.ccd.sdk.api.Permission;
import uk.gov.hmcts.reform.fpl.enums.State;
import uk.gov.hmcts.reform.fpl.enums.UserRole;
import uk.gov.hmcts.reform.fpl.model.CaseData;

public class ConfigBuilderImplCoverageTest {

  @Test
  public void configuresRemainingBuilderSurface() {
    ConfigBuilderImpl<CaseData, State, UserRole> builder = newBuilder(UserRole.class);

    builder.stateLabel("Open", "Opened");
    builder.hmctsServiceId("ABA3");
    builder.accessType("manual-access")
        .organisationProfileId("PROFILE_A")
        .description("Manual");
    builder.accessTypeRole("manual-access")
        .organisationProfileId("PROFILE_A")
        .organisationalRoleName(UserRole.LOCAL_AUTHORITY.getRole());
    builder.grant(State.Open, Set.of(Permission.R), UserRole.LOCAL_AUTHORITY);

    ResolvedCCDConfig<CaseData, State, UserRole> config = builder.build();

    assertThat(config.labelForState("Open")).contains("Opened");
    assertThat(config.getHmctsServiceId()).isEqualTo("ABA3");
    assertThat(config.getAccessTypes()).isNotEmpty();
    assertThat(config.getAccessTypeRoles()).isNotEmpty();
  }

  @Test
  public void deriveAccessTypesSkipsNullRoleClassConstants() {
    ConfigBuilderImpl<CaseData, State, PlainRole> builder = newBuilder(PlainRole.class);
    ResolvedCCDConfig<CaseData, State, PlainRole> config = builder.build();
    assertThat(config.getAccessTypes()).isEmpty();
    assertThat(config.getAccessTypeRoles()).isEmpty();
  }

  @Test
  public void deriveAccessTypesSkipsNullAccessGroups() {
    ConfigBuilderImpl<CaseData, State, RoleWithNullGroup> builder = newBuilder(RoleWithNullGroup.class);
    builder.accessType("existing").organisationProfileId("PROFILE");

    ResolvedCCDConfig<CaseData, State, RoleWithNullGroup> config = builder.build();

    assertThat(config.getAccessTypes()).hasSize(1);
    assertThat(config.getAccessTypeRoles()).isEmpty();
  }

  private static <R extends HasRole> ConfigBuilderImpl<CaseData, State, R> newBuilder(Class<R> roleClass) {
    ResolvedCCDConfig<CaseData, State, R> config = new ResolvedCCDConfig<>(
        CaseData.class, State.class, roleClass, Map.of(), ImmutableSet.copyOf(State.values()));
    ConfigBuilderImpl<CaseData, State, R> builder = new ConfigBuilderImpl<>(config);
    builder.caseType("TEST", "Test", "Test case type");
    return builder;
  }

  public static final class PlainRole implements HasRole {
    @Override
    public String getRole() {
      return "plain";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }
  }

  public enum RoleWithNullGroup implements HasRole {
    ONLY;

    @Override
    public String getRole() {
      return "null-group-role";
    }

    @Override
    public String getCaseTypePermissions() {
      return "CRU";
    }

    @Override
    public List<CCDAccessGroup> getAccessGroups() {
      return Collections.singletonList(null);
    }
  }
}
