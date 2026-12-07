package uk.gov.hmcts.ccd.sdk;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.Test;

public class MainCoverageTest {

  @Test
  public void findApplicationClassRejectsPackagesWithoutASingleSpringBootConfiguration() throws Exception {
    Method find = Main.class.getDeclaredMethod("findApplicationClass", String.class);
    find.setAccessible(true);

    assertThatThrownBy(() -> invoke(find, "uk.gov.hmcts.ccd.sdk.does.not.exist"))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Expected a single @SpringBootConfiguration")
        .hasMessageContaining("found 0");
  }

  @Test
  public void findApplicationClassRejectsPackagesWithSeveralSpringBootConfigurations() throws Exception {
    Method find = Main.class.getDeclaredMethod("findApplicationClass", String.class);
    find.setAccessible(true);

    assertThatThrownBy(() -> invoke(find, "coverage.scan.duplicate"))
        .isInstanceOf(RuntimeException.class)
        .hasMessageContaining("Expected a single @SpringBootConfiguration")
        .hasMessageContaining("found 2");
  }

  private static void invoke(Method find, String basePackage) throws Throwable {
    try {
      find.invoke(null, basePackage);
    } catch (InvocationTargetException ex) {
      throw ex.getCause();
    }
  }
}
