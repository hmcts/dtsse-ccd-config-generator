package uk.gov.hmcts.ccd.sdk.doctoolkit.render;

import java.io.IOException;
import java.nio.file.Path;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.WorkDirectory;

/**
 * A render job's temporary directory: a {@link WorkDirectory} under the configured base, or the
 * JVM's temporary directory when none is configured.
 */
final class JobDirectory {

  private JobDirectory() {
  }

  static Path create(Path base) throws IOException {
    return WorkDirectory.create(base != null ? base : Path.of(System.getProperty("java.io.tmpdir")));
  }

  static Path createFile(Path directory, String suffix) throws IOException {
    return WorkDirectory.createFile(directory, "doc-", suffix);
  }

  static void deleteRecursively(Path directory) {
    WorkDirectory.deleteRecursively(directory);
  }
}
