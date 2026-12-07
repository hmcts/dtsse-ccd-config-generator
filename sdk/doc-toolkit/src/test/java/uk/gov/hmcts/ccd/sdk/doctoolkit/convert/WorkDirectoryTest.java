package uk.gov.hmcts.ccd.sdk.doctoolkit.convert;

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
    Files.writeString(dir.resolve("a.txt"), "x");
    try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
      files.when(() -> Files.walkFileTree(eq(dir), any(FileVisitor.class)))
          .thenThrow(new IOException("walk failed"));
      assertThatCode(() -> WorkDirectory.deleteRecursively(dir)).doesNotThrowAnyException();
    }
    // Failure was injected before deletion could proceed, so the directory remains.
    assertThat(dir).exists();
    WorkDirectory.deleteRecursively(dir);
  }
}
