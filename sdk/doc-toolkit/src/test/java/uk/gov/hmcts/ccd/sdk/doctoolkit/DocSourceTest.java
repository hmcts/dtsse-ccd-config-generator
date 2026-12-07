package uk.gov.hmcts.ccd.sdk.doctoolkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.gov.hmcts.ccd.sdk.type.Document;

class DocSourceTest {

  @TempDir
  Path temp;

  @Test
  void factoriesCoverCdamFileAndBytes() throws Exception {
    UUID id = UUID.randomUUID();
    Document document = Document.builder()
        .url("http://cdam/" + id)
        .filename("a.pdf")
        .build();
    assertThat(DocSource.of(document).name()).isEqualTo("a.pdf");
    assertThat(DocSource.cdam(id).name()).isEqualTo(id.toString());
    assertThat(DocSource.cdam(id, "named.pdf").name()).isEqualTo("named.pdf");

    Path file = temp.resolve("local.pdf");
    Files.write(file, new byte[] {1});
    assertThat(DocSource.file(file).name()).isEqualTo("local.pdf");
    assertThat(DocSource.file(file, "rename.pdf", "application/pdf").name()).isEqualTo("rename.pdf");

    DocSource.Bytes bytes = (DocSource.Bytes) DocSource.bytes(new byte[] {9, 8}, "b.bin");
    assertThat(bytes.content()).containsExactly(9, 8);
    assertThat(bytes.name()).isEqualTo("b.bin");
    assertThat(DocSource.bytes(new byte[] {1}, "c.bin", "application/octet-stream").name())
        .isEqualTo("c.bin");

    assertThatThrownBy(() -> DocSource.of(Document.builder().url("http://cdam/not-a-uuid").build()))
        .isInstanceOf(IllegalArgumentException.class);

    DocSource.Bytes empty = (DocSource.Bytes) DocSource.bytes(new byte[0], "empty.bin");
    assertThat(empty.toString()).contains("0 bytes");
    assertThat(empty).isEqualTo(DocSource.bytes(new byte[0], "empty.bin"));
    assertThat(empty.hashCode()).isEqualTo(DocSource.bytes(new byte[0], "empty.bin").hashCode());
  }
}
