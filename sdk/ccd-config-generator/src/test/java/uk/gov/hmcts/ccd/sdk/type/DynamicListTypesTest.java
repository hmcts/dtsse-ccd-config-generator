package uk.gov.hmcts.ccd.sdk.type;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.Test;

public class DynamicListTypesTest {

  @Test
  public void buildsDynamicListFromIndicatorsAndExposesSelectedValue() {
    UUID selectedCode = UUID.randomUUID();
    DynamicListElement selected = new DynamicListElement(selectedCode, "Selected");
    DynamicList list = DynamicList.toDynamicList(
        List.of(() -> new DynamicListElement(UUID.randomUUID(), "Other"), () -> selected),
        selected
    );

    assertThat(list.getListItems()).hasSize(2);
    assertThat(list.getValue()).isEqualTo(selected);
    assertThat(list.getValueLabel()).isEqualTo("Selected");
    assertThat(list.getValueCode()).isEqualTo(selectedCode);

    DynamicList empty = new DynamicList(null, List.of());
    assertThat(empty.getValueLabel()).isNull();
    assertThat(empty.getValueCode()).isNull();
  }

  @Test
  public void buildsDynamicMultiSelectListAndReadsElementHelpers() {
    DynamicListElement one = new DynamicListElement(UUID.randomUUID(), "One");
    DynamicListElement two = new DynamicListElement(UUID.randomUUID(), "Two");
    DynamicMultiSelectList list = DynamicMultiSelectList.toDynamicMultiSelectList(
        List.of(() -> one, () -> two),
        List.of(one)
    );

    assertThat(list.getListItems()).containsExactly(one, two);
    assertThat(list.getValue()).containsExactly(one);
    assertThat(list.getValueLabel(two)).isEqualTo("Two");
    assertThat(list.getValueCode(two)).isEqualTo(two.getCode());
    assertThat(list.getValueLabel(null)).isNull();
    assertThat(list.getValueCode(null)).isNull();
  }

  @Test
  public void yesOrNoConvertsFromAndToBoolean() {
    assertThat(YesOrNo.from(true)).isEqualTo(YesOrNo.YES);
    assertThat(YesOrNo.from(false)).isEqualTo(YesOrNo.NO);
    assertThat(YesOrNo.YES.toBoolean()).isTrue();
    assertThat(YesOrNo.NO.toBoolean()).isFalse();
    assertThat(YesOrNo.YES.getValue()).isEqualTo("Yes");
  }
}
