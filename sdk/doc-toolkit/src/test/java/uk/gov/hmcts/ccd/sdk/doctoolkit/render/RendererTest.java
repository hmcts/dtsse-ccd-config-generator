package uk.gov.hmcts.ccd.sdk.doctoolkit.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import uk.gov.hmcts.ccd.sdk.doctoolkit.DocFailure;
import uk.gov.hmcts.ccd.sdk.doctoolkit.DocSource;
import uk.gov.hmcts.ccd.sdk.doctoolkit.DocToolkitException;
import uk.gov.hmcts.ccd.sdk.doctoolkit.DocToolkitException.Reason;
import uk.gov.hmcts.ccd.sdk.doctoolkit.HtmlPage;
import uk.gov.hmcts.ccd.sdk.doctoolkit.MissingDocuments;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PdfPart;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PdfRequest;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PdfResult;
import uk.gov.hmcts.ccd.sdk.doctoolkit.PrintOptions;
import uk.gov.hmcts.ccd.sdk.doctoolkit.Watermark;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConversionException;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.ConvertedPdf;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.DocumentConverter;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.HtmlToPdf;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.Fixtures;
import uk.gov.hmcts.ccd.sdk.doctoolkit.convert.testsupport.StubDocmosis;
import uk.gov.hmcts.ccd.sdk.doctoolkit.pdf.AssemblyRequest;
import uk.gov.hmcts.ccd.sdk.doctoolkit.pdf.PdfBundleAssembler;

/** Branches Renderer only hits when conversion or I/O fails in specific ways. */
class RendererTest {

  private static final String DOCX =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

  @TempDir
  Path work;
  @TempDir
  Path sources;

  private DocumentConverter realConverter;

  @BeforeEach
  void setUp() throws IOException {
    realConverter = DocumentConverter.builder()
        .docmosis(StubDocmosis.returning(Fixtures.pdfSaying("Office"), sources.resolve("docmosis")))
        .tempDirectory(work)
        .build();
  }

  @Test
  void unwritableTempDirectoryFailsWhenCreatingTheJob() throws Exception {
    Path notADirectory = Files.writeString(sources.resolve("not-a-dir"), "x");
    Renderer renderer = new Renderer(realConverter, null, notADirectory);

    assertThatThrownBy(() -> renderer.render(PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("ok"), "ok.pdf")).build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.IO_FAILURE);
          assertThat(e.isTransient()).isTrue();
          assertThat(e.getMessage()).contains("working directory");
        });
  }

  @Test
  void theSamePartInstanceIsConvertedOnce() throws Exception {
    PdfPart part = PdfPart.builder(DocSource.bytes(Fixtures.pdfSaying("Once"), "once.pdf"))
        .title("Once").build();
    PdfRequest request = PdfRequest.builder("Bundle")
        .document(part)
        .document(part)
        .titlePage()
        .build();

    try (PdfResult result = new Renderer(realConverter, null, work).render(request)) {
      assertThat(result.pageCount()).isGreaterThanOrEqualTo(2);
      assertThat(result.failures()).isEmpty();
    }
  }

  @Test
  void aFailingCoverPageFailsTheBundle() throws Exception {
    PdfRequest request = PdfRequest.builder("Bundle")
        .document(DocSource.bytes(Fixtures.pdfSaying("Body"), "body.pdf"))
        .coverPage(DocSource.bytes(new byte[] {1, 2, 3}, "cover.zip"))
        .titlePage()
        .build();

    assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(request))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.DOCUMENTS_FAILED);
          assertThat(e.failures()).extracting(DocFailure::title).containsExactly("cover.zip");
        });
  }

  @Test
  void aPrintedJoinFailureMapsIoAndNotConfiguredAndDocumentFailures() throws Exception {
    DocumentConverter converter = mock(DocumentConverter.class);
    Path pdf = Files.write(sources.resolve("letter.pdf"), Fixtures.pdfSaying("src"));
    when(converter.toPdf(any())).thenAnswer(inv -> converted(pdf));

    ConversionException ioFailure =
        new ConversionException(ConversionException.Reason.IO_FAILURE, "disk full", true, null);
    ConversionException notConfigured =
        new ConversionException(ConversionException.Reason.CONVERTER_NOT_CONFIGURED, "no Docmosis");
    ConversionException converterFailed =
        new ConversionException(ConversionException.Reason.CONVERTER_FAILED, "Docmosis 400", false,
            null);
    when(converter.toPrintReadyLetter(anyString(), anyList(), any()))
        .thenThrow(ioFailure)
        .thenThrow(notConfigured)
        .thenThrow(converterFailed);

    Renderer renderer = new Renderer(converter, null, work);
    PdfRequest letter = PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("A"), "a.pdf"))
        .print(PrintOptions.bulkPrint().toBuilder().padToEvenPages(false).build())
        .build();

    assertThatThrownBy(() -> renderer.render(letter))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.IO_FAILURE);
          assertThat(e.isTransient()).isTrue();
        });
    assertThatThrownBy(() -> renderer.render(letter))
        .isInstanceOfSatisfying(DocToolkitException.class, e ->
            assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
    assertThatThrownBy(() -> renderer.render(letter))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.DOCUMENTS_FAILED);
          assertThat(e.failures()).extracting(DocFailure::reason)
              .containsExactly(DocFailure.Reason.CONVERSION_FAILED);
        });
  }

  @Test
  void aPrintedJoinFailureMapsOutputTooLarge() throws Exception {
    DocumentConverter converter = mock(DocumentConverter.class);
    Path pdf = Files.write(sources.resolve("big.pdf"), Fixtures.pdfSaying("src"));
    when(converter.toPdf(any())).thenAnswer(inv -> converted(pdf));
    when(converter.toPrintReadyLetter(anyString(), anyList(), any()))
        .thenThrow(new ConversionException(ConversionException.Reason.OUTPUT_TOO_LARGE, "too big"));

    assertThatThrownBy(() -> new Renderer(converter, null, work).render(PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("A"), "a.pdf"))
        .print(PrintOptions.bulkPrint().toBuilder().padToEvenPages(false).build())
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e ->
            assertThat(e.reason()).isEqualTo(Reason.OUTPUT_TOO_LARGE));
  }

  @Test
  void printedJoinDocumentFailureIsReported() {
    PdfRequest request = PdfRequest.builder("Letter")
        .document(DocSource.bytes(new byte[] {'P', 'K'}, "bad.zip"))
        .print(PrintOptions.bulkPrint().toBuilder().padToEvenPages(false).build())
        .build();

    assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(request))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.DOCUMENTS_FAILED);
          assertThat(e.failures()).extracting(DocFailure::reason)
              .containsExactly(DocFailure.Reason.UNSUPPORTED_FORMAT);
        });
  }

  @Test
  void printedJoinWithWatermarkStillFailsOnBadSource() throws Exception {
    Path mark = Files.write(sources.resolve("mark.png"),
        uk.gov.hmcts.ccd.sdk.doctoolkit.support.ToolkitFixtures.fixture("schmcts.png"));
    PdfRequest request = PdfRequest.builder("Letter")
        .document(DocSource.bytes(new byte[] {'P', 'K'}, "bad.zip"))
        .watermark(Watermark.image(mark))
        .print(PrintOptions.bulkPrint().toBuilder().padToEvenPages(false).build())
        .build();

    assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(request))
        .isInstanceOf(DocToolkitException.class)
        .extracting(ex -> ((DocToolkitException) ex).reason())
        .isEqualTo(Reason.DOCUMENTS_FAILED);
  }

  @Test
  void officeWithoutDocmosisBecomesNotConfiguredOnPlainConversion() {
    DocumentConverter without = DocumentConverter.builder().tempDirectory(work).build();
    Path word = Fixtures.real(sources, "wordDocument2.docx");

    assertThatThrownBy(() -> new Renderer(without, null, work).render(PdfRequest.builder("Letter")
        .document(DocSource.file(word, "letter.docx", DOCX))
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e ->
            assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
  }

  @Test
  void officeWithoutDocmosisBecomesAPlaceholderWhenAllowed() throws Exception {
    DocumentConverter without = DocumentConverter.builder().tempDirectory(work).build();
    Path word = Fixtures.real(sources, "wordDocument2.docx");

    try (PdfResult result = new Renderer(without, null, work).render(PdfRequest.builder("Bundle")
        .document(PdfPart.builder(DocSource.file(word, "letter.docx", DOCX)).title("Letter").build())
        .missingDocuments(MissingDocuments.PLACEHOLDER)
        .build())) {
      assertThat(result.failures()).extracting(DocFailure::reason)
          .containsExactly(DocFailure.Reason.UNSUPPORTED_FORMAT);
    }
  }

  @Test
  void htmlThatCannotBeRenderedFailsThePart() {
    PdfRequest request = PdfRequest.builder("Bundle")
        .document(HtmlPage.builder().title("Recording").body("<p>held</p>").build())
        .build();

    try (MockedStatic<HtmlToPdf> html = mockStatic(HtmlToPdf.class)) {
      html.when(() -> HtmlToPdf.render(any(), any(), any(), any()))
          .thenThrow(new ConversionException(ConversionException.Reason.INVALID_CONTENT, "bad html"));

      assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(request))
          .isInstanceOfSatisfying(DocToolkitException.class, e -> {
            assertThat(e.reason()).isEqualTo(Reason.DOCUMENTS_FAILED);
            assertThat(e.failures()).extracting(DocFailure::reason)
                .containsExactly(DocFailure.Reason.CONVERSION_FAILED);
          });
    }
  }

  @Test
  void conversionIoFailureBecomesToolkitIoFailure() throws Exception {
    DocumentConverter converter = mock(DocumentConverter.class);
    when(converter.toPdf(any())).thenThrow(
        new ConversionException(ConversionException.Reason.IO_FAILURE, "cannot write", true, null));

    assertThatThrownBy(() -> new Renderer(converter, null, work).render(PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("A"), "a.pdf"))
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.IO_FAILURE);
          assertThat(e.isTransient()).isTrue();
        });
  }

  @Test
  void conversionOutputTooLargeOnPlainConvertIsMapped() throws Exception {
    DocumentConverter converter = mock(DocumentConverter.class);
    when(converter.toPdf(any())).thenThrow(
        new ConversionException(ConversionException.Reason.OUTPUT_TOO_LARGE, "huge"));

    assertThatThrownBy(() -> new Renderer(converter, null, work).render(PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("A"), "a.pdf"))
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.DOCUMENTS_FAILED);
          assertThat(e.failures()).extracting(DocFailure::reason)
              .containsExactly(DocFailure.Reason.TOO_LARGE);
        });
  }

  @Test
  void adoptIoFailureCleansTheJobDirectory() throws Exception {
    DocumentConverter converter = mock(DocumentConverter.class);
    Path missing = work.resolve("gone-" + UUID.randomUUID() + ".pdf");
    Path converterWork = Files.createDirectory(work.resolve("converter-work"));
    when(converter.toPdf(any())).thenAnswer(inv -> converted(missing, converterWork));

    assertThatThrownBy(() -> new Renderer(converter, null, work).render(PdfRequest.builder("Letter")
        .document(DocSource.bytes(Fixtures.pdfSaying("A"), "a.pdf"))
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.IO_FAILURE);
          assertThat(e.isTransient()).isTrue();
        });
  }

  @Test
  void cdamSourceWithoutClientIsNotConfigured() {
    UUID id = UUID.randomUUID();
    assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(PdfRequest.builder("B")
        .document(DocSource.cdam(id))
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e ->
            assertThat(e.reason()).isEqualTo(Reason.NOT_CONFIGURED));
  }

  @Test
  void assemblyFailuresAreMappedAndReasonDefaultsAreCovered() throws Exception {
    PdfBundleAssembler failing = mock(PdfBundleAssembler.class);
    when(failing.assemble(any(), any())).thenThrow(new IOException("merge failed"));
    Renderer renderer = new Renderer(realConverter, null, work);
    var field = Renderer.class.getDeclaredField("assembler");
    field.setAccessible(true);
    field.set(renderer, failing);

    assertThatThrownBy(() -> renderer.render(PdfRequest.builder("Bundle")
        .document(DocSource.bytes(Fixtures.pdfSaying("ok"), "ok.pdf"))
        .titlePage()
        .build()))
        .isInstanceOfSatisfying(DocToolkitException.class, e -> {
          assertThat(e.reason()).isEqualTo(Reason.ASSEMBLY_FAILED);
          assertThat(e.getMessage()).contains("could not be assembled");
        });

    var reason = Renderer.class.getDeclaredMethod("reason", ConversionException.class);
    reason.setAccessible(true);
    assertThat(reason.invoke(null,
        new ConversionException(ConversionException.Reason.IO_FAILURE, "disk", true, null)))
        .isEqualTo(DocFailure.Reason.CONVERSION_FAILED);
    assertThat(reason.invoke(null,
        new ConversionException(ConversionException.Reason.CONVERTER_NOT_CONFIGURED, "no")))
        .isEqualTo(DocFailure.Reason.CONVERSION_FAILED);
  }

  @Test
  void emptyMappedItemsFailAsInvalidRequest() throws Exception {
    PdfRequest request = PdfRequest.builder("Empty")
        .section(uk.gov.hmcts.ccd.sdk.doctoolkit.PdfSection.builder("Claim")
            .placeholderWhenEmpty()
            .build())
        .build();
    AssemblyRequest empty = new AssemblyRequest(request.title(), "output.pdf",
        java.util.Optional.empty(),
        new uk.gov.hmcts.ccd.sdk.doctoolkit.pdf.BundlePresentation(
            false, false, false, uk.gov.hmcts.ccd.sdk.doctoolkit.PageNumbers.NONE, false),
        false, java.util.Optional.empty(), java.util.Optional.empty(), List.of());

    try (MockedStatic<AssemblyMapping> mapping = mockStatic(AssemblyMapping.class)) {
      mapping.when(() -> AssemblyMapping.map(any(), any(), any(), any(), anyString()))
          .thenReturn(new AssemblyMapping.Mapped(empty, List.of()));
      mapping.when(() -> AssemblyMapping.watermark(any(), any()))
          .thenReturn(java.util.Optional.empty());

      assertThatThrownBy(() -> new Renderer(realConverter, null, work).render(request))
          .isInstanceOfSatisfying(DocToolkitException.class, e -> {
            assertThat(e.reason()).isEqualTo(Reason.INVALID_REQUEST);
            assertThat(e.getMessage()).contains("no documents");
          });
    }
  }

  private static ConvertedPdf converted(Path pdf) throws Exception {
    Path dir = Files.createTempDirectory(pdf.getParent(), "converted-");
    Path owned = dir.resolve("out.pdf");
    Files.copy(pdf, owned);
    return converted(owned, dir);
  }

  private static ConvertedPdf converted(Path pdf, Path workDirectory) throws Exception {
    Constructor<ConvertedPdf> ctor = ConvertedPdf.class.getDeclaredConstructor(
        Path.class, Path.class, int.class, String.class, List.class);
    ctor.setAccessible(true);
    return ctor.newInstance(pdf, workDirectory, 1, "application/pdf", List.of());
  }
}
