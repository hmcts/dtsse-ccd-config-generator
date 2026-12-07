package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkDirectoryTest {

  @TempDir
  Path temp;

  @Test
  void createFileAndDeleteRecursively() throws Exception {
    Path dir = WorkDirectory.create(temp);
    assertThat(dir).exists();
    Path file = WorkDirectory.createFile(dir, ".dat");
    Files.writeString(file, "payload");
    assertThat(file).exists();

    WorkDirectory.deleteRecursively(null);
    WorkDirectory.deleteRecursively(temp.resolve("missing"));
    WorkDirectory.deleteRecursively(dir);
    assertThat(dir).doesNotExist();
  }

  @Test
  void deleteRecursivelySwallowsIoFailures() throws Exception {
    Path dir = WorkDirectory.create(temp);
    Path nested = Files.createDirectory(dir.resolve("nested"));
    Files.writeString(nested.resolve("a.txt"), "x");
    // Make the nested directory unreadable so walkFileTree fails mid-visit; the helper must not
    // throw.
    assertThat(nested.toFile().setReadable(false)).isTrue();
    try {
      WorkDirectory.deleteRecursively(dir);
    } finally {
      nested.toFile().setReadable(true);
      dir.toFile().setWritable(true);
      nested.toFile().setWritable(true);
      WorkDirectory.deleteRecursively(dir);
    }
  }
}
