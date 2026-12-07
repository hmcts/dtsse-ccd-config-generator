package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ConfigResolverCoverageTest {

  @Test
  public void rejectsEmptyConfigList() {
    assertThatThrownBy(() -> new ConfigResolver<>(List.of()).resolveCCDConfig())
        .isInstanceOf(RuntimeException.class)
        .hasMessage("Expected at least one CCDConfig implementation but none found.");
  }

  @Test
  public void resolveFiltersTypesOutsideHmctsPackages() {
    Map<Class, Integer> types = ConfigResolver.resolve(OuterCase.class, "uk.gov.hmcts");
    assertThat(types).containsOnlyKeys(uk.gov.hmcts.ccd.sdk.ConfigResolverCoverageTest.NestedHmcts.class);
  }

  @Test
  public void resolveIgnoresJsonUnwrappedTypes() {
    Map<Class, Integer> types = ConfigResolver.resolve(UnwrappedCase.class, "uk.gov.hmcts");
    assertThat(types).doesNotContainKey(UnwrappedBody.class);
    assertThat(types).containsKey(NestedHmcts.class);
  }

  @Test
  public void getComplexTypeWalksNestedCollectionGenerics() throws Exception {
    Field field = NestedCollections.class.getDeclaredField("groups");
    assertThat(ConfigResolver.getComplexType(NestedCollections.class, field))
        .isEqualTo(InnerRow.class);
  }

  @Test
  public void getComplexTypeFailsWhenElementTypeCannotBeResolved() throws Exception {
    Field field = UnresolvedGenericHolder.class.getDeclaredField("items");
    assertThatThrownBy(() -> ConfigResolver.getComplexType(UnresolvedGenericHolder.class, field))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unable to resolve collection element type");
  }

  static class NestedHmcts {
    String value;
  }

  static class OuterCase {
    NestedHmcts nested;
    java.util.List<com.example.Foreign> foreign;
  }

  static class UnwrappedBody {
    String line;
  }

  static class UnwrappedCase {
    @JsonUnwrapped
    UnwrappedBody body;
    NestedHmcts nested;
  }

  static class InnerRow {
    String id;
  }

  static class NestedCollections {
    List<List<InnerRow>> groups;
  }

  static class UnresolvedGenericHolder<T> {
    List<T> items;
  }

}