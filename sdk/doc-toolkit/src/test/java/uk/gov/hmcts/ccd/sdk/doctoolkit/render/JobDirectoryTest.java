package uk.gov.hmcts.ccd.sdk.doctoolkit.render;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JobDirectoryTest {

  @TempDir
  Path temp;

  @Test
  void createFileAndDeleteRecursively() throws Exception {
    Path dir = JobDirectory.create(temp);
    assertThat(dir).exists();
    Path file = JobDirectory.createFile(dir, ".bin");
    Files.writeString(file, "x");
    assertThat(file).exists();

    JobDirectory.deleteRecursively(null);
    JobDirectory.deleteRecursively(dir);
    assertThat(dir).doesNotExist();

    Path missingChild = temp.resolve("gone");
    Files.createDirectories(missingChild);
    Path nested = Files.createFile(missingChild.resolve("a.txt"));
    Files.delete(nested);
    JobDirectory.deleteRecursively(missingChild);
  }

  @Test
  void createFallsBackToTempDirWhenBaseNull() throws Exception {
    Path dir = JobDirectory.create(null);
    assertThat(dir).exists();
    JobDirectory.deleteRecursively(dir);
  }

  @Test
  void deleteRecursivelySwallowsIoFailures() throws Exception {
    Path dir = JobDirectory.create(temp);
    Path nested = Files.createDirectory(dir.resolve("nested"));
    Files.writeString(nested.resolve("a.txt"), "x");
    assertThat(nested.toFile().setReadable(false)).isTrue();
    try {
      JobDirectory.deleteRecursively(dir);
    } finally {
      nested.toFile().setReadable(true);
      dir.toFile().setWritable(true);
      nested.toFile().setWritable(true);
      JobDirectory.deleteRecursively(dir);
    }
  }
}
