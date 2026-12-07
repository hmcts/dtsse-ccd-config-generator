package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PrintOptionsValidationTest {

  @Test
  void rejectsNegativeMargin() {
    assertThatThrownBy(() -> PrintOptions.builder().marginMillimetres(-1).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("marginMillimetres must be zero or more");
  }

  @Test
  void rejectsMarginThatLeavesNoPrintableArea() {
    assertThatThrownBy(() -> PrintOptions.builder().marginMillimetres(90).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("90.0mm margin");
  }

  @ParameterizedTest
  @ValueSource(ints = {71, 601})
  void rejectsResolutionOutsideAcceptedRange(int dpi) {
    assertThatThrownBy(() -> PrintOptions.builder().resolutionDpi(dpi).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("resolutionDpi must be between");
  }

  @Test
  void rejectsNegativeMaxOutputBytes() {
    assertThatThrownBy(() -> PrintOptions.builder().maxOutputBytes(-1).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("maxOutputBytes must be zero");
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, -0.1, 1.1})
  void rejectsInvalidGreyscaleAboveFraction(double fraction) {
    assertThatThrownBy(() -> PrintOptions.builder().greyscaleAboveFraction(fraction).build())
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("greyscaleAboveFraction must be above 0 and at most 1");
  }

  @Test
  void greyscaleThresholdBytesFollowsMaxOutputLimit() {
    PrintOptions limited = PrintOptions.builder().maxOutputBytes(100).greyscaleAboveFraction(0.8)
        .build();
    PrintOptions unlimited = PrintOptions.builder().maxOutputBytes(0).greyscaleAboveFraction(0.8)
        .build();

    assertThat(limited.greyscaleThresholdBytes()).isEqualTo(80);
    assertThat(unlimited.greyscaleThresholdBytes()).isZero();
  }
}