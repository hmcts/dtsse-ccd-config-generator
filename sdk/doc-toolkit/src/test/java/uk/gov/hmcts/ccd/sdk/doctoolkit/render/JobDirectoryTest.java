package uk.gov.hmcts.ccd.sdk.doctoolkit.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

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
    Files.writeString(dir.resolve("a.txt"), "x");
    try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
      files.when(() -> Files.walkFileTree(eq(dir), any(FileVisitor.class)))
          .thenThrow(new IOException("walk failed"));
      assertThatCode(() -> JobDirectory.deleteRecursively(dir)).doesNotThrowAnyException();
    }
    assertThat(dir).exists();
    JobDirectory.deleteRecursively(dir);
  }
}
