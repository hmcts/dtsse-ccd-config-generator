package uk.gov.hmcts.ccd.sdk.diff;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.nio.charset.StandardCharsets;
import org.apache.commons.io.FileUtils;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.skyscreamer.jsonassert.JSONCompareMode;

public class CcdConfigComparatorTest {

  @Rule
  public TemporaryFolder tmp = new TemporaryFolder();

  @Test
  public void reportsADifferingNullValuedRowInsteadOfThrowingNpe() throws Exception {
    File expected = tmp.newFile("expected.json");
    File actual = tmp.newFile("actual.json");
    FileUtils.writeStringToFile(expected,
        "[{\"CaseFieldID\":\"r\",\"CaseTypeID\":\"X\",\"ResultsOrdering\":null}]",
        StandardCharsets.UTF_8);
    FileUtils.writeStringToFile(actual,
        "[{\"CaseFieldID\":\"r\",\"CaseTypeID\":\"X\",\"ResultsOrdering\":\"1:ASC\"}]",
        StandardCharsets.UTF_8);

    assertThatThrownBy(() -> CcdConfigComparator.assertEquals(expected, actual, JSONCompareMode.NON_EXTENSIBLE))
        .isInstanceOf(RuntimeException.class)
        .isNotInstanceOf(NullPointerException.class)
        .hasMessageContaining("Compare failed for");
  }

  // The golden-file tests and the CI semantic diff both decide pass or fail through compareDirectories,
  // so each way two definitions can differ must fail it.

  private static final String ROW = "[{\"CaseFieldID\":\"a\",\"CaseTypeID\":\"X\",\"Label\":\"A\"}]";

  @Test
  public void passesIdenticalDirectories() throws Exception {
    File expected = dir("expected", "CaseField.json", ROW);
    File actual = dir("actual", "CaseField.json", ROW);

    assertThatCode(() -> CcdConfigComparator.compareDirectories(expected, actual)).doesNotThrowAnyException();
  }

  @Test
  public void failsWhenAFileIsMissing() throws Exception {
    File expected = dir("expected", "CaseField.json", ROW);
    write(expected, "State.json", "[]");
    File actual = dir("actual", "CaseField.json", ROW);

    assertThatThrownBy(() -> CcdConfigComparator.compareDirectories(expected, actual))
        .hasMessageContaining("Comparison failed");
  }

  @Test
  public void failsWhenAnUnexpectedFileIsGenerated() throws Exception {
    File expected = dir("expected", "CaseField.json", ROW);
    File actual = dir("actual", "CaseField.json", ROW);
    write(actual, "State.json", "[]");

    assertThatThrownBy(() -> CcdConfigComparator.compareDirectories(expected, actual))
        .hasMessageContaining("Comparison failed");
  }

  @Test
  public void failsWhenAValueDiffers() throws Exception {
    File expected = dir("expected", "CaseField.json", ROW);
    File actual = dir("actual", "CaseField.json", ROW.replace("\"A\"", "\"B\""));

    assertThatThrownBy(() -> CcdConfigComparator.compareDirectories(expected, actual))
        .hasMessageContaining("Compare failed for");
  }

  @Test
  public void failsWhenARowIsAdded() throws Exception {
    File expected = dir("expected", "CaseField.json", ROW);
    File actual = dir("actual", "CaseField.json",
        ROW.replace("]", ",{\"CaseFieldID\":\"b\",\"CaseTypeID\":\"X\",\"Label\":\"B\"}]"));

    assertThatThrownBy(() -> CcdConfigComparator.compareDirectories(expected, actual))
        .hasMessageContaining("Compare failed for");
  }

  private File dir(String name, String file, String json) throws Exception {
    File dir = tmp.newFolder(name);
    write(dir, file, json);
    return dir;
  }

  private static void write(File dir, String file, String json) throws Exception {
    FileUtils.writeStringToFile(new File(dir, file), json, StandardCharsets.UTF_8);
  }
}
