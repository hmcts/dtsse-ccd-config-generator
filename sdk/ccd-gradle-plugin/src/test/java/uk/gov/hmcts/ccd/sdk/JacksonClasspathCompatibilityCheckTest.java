package uk.gov.hmcts.ccd.sdk;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_SUPER;
import static org.objectweb.asm.Opcodes.V11;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public class JacksonClasspathCompatibilityCheckTest {

  @Rule
  public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  private Project project;
  private File reportFile;
  private JacksonClasspathCompatibilityCheck task;

  @Before
  public void setUp() throws IOException {
    File projectDir = temporaryFolder.getRoot();
    project = ProjectBuilder.builder().withProjectDir(projectDir).build();
    reportFile = temporaryFolder.newFile("classpath-report.txt");
    task = project.getTasks().create("jackson2ClasspathGuardUnit", JacksonClasspathCompatibilityCheck.class);
    task.getReportFile().set(reportFile);
    task.getProjectComponent().set("test-project");
    task.getJavaVersion().set(21);
    task.getFirstPartyGroups().set(List.of("uk.gov.hmcts"));
    task.getAllowedClasses().set(List.of());
    task.getAllowedComponents().set(List.of());
    task.getArtifactMetadata().set(List.of());
  }

  @Test
  public void scannerVersionIsStable() {
    assertTrue(task.getScannerVersion().matches("\\d+"));
  }

  @Test
  public void passesForCleanProjectClasses() throws IOException {
    File classesDir = temporaryFolder.newFolder("classes");
    Files.write(classesDir.toPath().resolve("Clean.class"), classWithField("sample/Clean", "Ljava/lang/String;"));
    task.getProjectClasses().from(classesDir);
    task.getDependencyArtifacts().setFrom();

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("Enforced Jackson 3 findings: 0"));
    assertTrue(report.contains("Project classes scanned: 1"));
  }

  @Test
  public void failsWhenProjectBytecodeReferencesJacksonThree() throws IOException {
    File classesDir = temporaryFolder.newFolder("project-out");
    Files.write(
        classesDir.toPath().resolve("JacksonThreeUser.class"),
        classWithField("sample/JacksonThreeUser", "Ltools/jackson/databind/JsonNode;")
    );
    task.getProjectClasses().from(classesDir);
    task.getDependencyArtifacts().setFrom();

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("Jackson 2 classpath guard failed"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ERROR [PROJECT_OUTPUT]"));
    assertTrue(report.contains("tools.jackson.databind.JsonNode")
        || report.contains("tools/jackson/databind/JsonNode")
        || report.contains("JACKSON3_API_REFERENCE"));
  }

  @Test
  public void allowsConfiguredClasses() throws IOException {
    File classesDir = temporaryFolder.newFolder("allowed-out");
    Files.write(
        classesDir.toPath().resolve("Allowed.class"),
        classWithField("sample/Allowed", "Ltools/jackson/databind/JsonNode;")
    );
    task.getProjectClasses().from(classesDir);
    task.getDependencyArtifacts().setFrom();
    task.getAllowedClasses().set(List.of("test-project|sample.Allowed"));

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("ALLOWED"));
    assertTrue(report.contains("Enforced Jackson 3 findings: 0"));
  }

  @Test
  public void flagsToolsJacksonDependencyArtifacts() throws IOException {
    File jar = temporaryFolder.newFile("jackson-databind-3.jar");
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0");
    try (JarOutputStream output = new JarOutputStream(new FileOutputStream(jar), manifest)) {
      putClass(output, "tools/jackson/core/Marker.class",
          classWithField("tools/jackson/core/Marker", "Ljava/lang/String;"));
    }
    String absolute = jar.getAbsoluteFile().toPath().normalize().toString();
    task.getProjectClasses().setFrom();
    task.getDependencyArtifacts().from(jar);
    task.getArtifactMetadataByPath().set(Map.of(
        absolute, "EXTERNAL\ttools.jackson.core:jackson-databind:3.0.0\ttools.jackson.core\t"
    ));
    task.getArtifactMetadata().set(List.of("EXTERNAL\ttools.jackson.core:jackson-databind:3.0.0"));

    // tools.jackson artifacts are third-party informational findings, not enforced errors.
    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("JACKSON3_ARTIFACT") || report.contains("dependency artifact"));
    assertTrue(report.contains("Informational Jackson 3 findings: 1")
        || report.contains("INFO [THIRD_PARTY_DEPENDENCY]"));
  }

  @Test
  public void scansFirstPartyDependencyDirectoryAsInformationalOrEnforced() throws IOException {
    File dependencyClasses = temporaryFolder.newFolder("first-party");
    Files.write(
        dependencyClasses.toPath().resolve("Lib.class"),
        classWithField("lib/Lib", "Ltools/jackson/core/JsonFactory;")
    );
    String absolute = dependencyClasses.getAbsoluteFile().toPath().normalize().toString();
    task.getProjectClasses().setFrom();
    task.getDependencyArtifacts().from(dependencyClasses);
    task.getArtifactMetadataByPath().set(Map.of(
        absolute, "PROJECT\tuk.gov.hmcts:example:1.0.0\tuk.gov.hmcts\t"
    ));

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("FIRST_PARTY_DEPENDENCY") || report.contains("ERROR"));
  }

  @Test
  public void scansJarEntriesIncludingMultiReleaseSelection() throws IOException {
    File jar = temporaryFolder.newFile("lib.jar");
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0");
    manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MULTI_RELEASE, "true");
    try (JarOutputStream output = new JarOutputStream(new FileOutputStream(jar), manifest)) {
      putClass(output, "com/example/Base.class", classWithField("com/example/Base", "Ljava/lang/String;"));
      putClass(output, "META-INF/versions/17/com/example/Base.class",
          classWithField("com/example/Base", "Ltools/jackson/databind/ObjectMapper;"));
      putClass(output, "META-INF/versions/99/com/example/Base.class",
          classWithField("com/example/Base", "Ltools/jackson/databind/JsonNode;"));
    }

    String absolute = jar.getAbsoluteFile().toPath().normalize().toString();
    task.getProjectClasses().setFrom();
    task.getDependencyArtifacts().from(jar);
    task.getFirstPartyGroups().set(List.of("com.example"));
    task.getArtifactMetadataByPath().set(Map.of(
        absolute, "EXTERNAL\tcom.example:lib:1.0.0\tcom.example\t"
    ));

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    // Java 21 selects META-INF/versions/17 (ObjectMapper) over base and rejects versions/99 (JsonNode).
    assertTrue("expected one first-party class:\n" + report,
        report.contains("First-party dependency classes scanned: 1"));
    assertTrue("expected ObjectMapper from the Java 17 multi-release entry:\n" + report,
        report.contains("ObjectMapper"));
    assertTrue("Java 99 JsonNode entry must not be selected:\n" + report,
        !report.contains("JsonNode"));
  }

  @Test
  public void writesFailureReportWhenMetadataIsMissing() throws IOException {
    File jar = temporaryFolder.newFile("orphan.jar");
    try (JarOutputStream output = new JarOutputStream(new FileOutputStream(jar), new Manifest())) {
      output.putNextEntry(new JarEntry("Empty.class"));
      output.write(classWithField("Empty", "Ljava/lang/Object;"));
      output.closeEntry();
    }
    task.getProjectClasses().setFrom();
    task.getDependencyArtifacts().from(jar);
    task.getArtifactMetadataByPath().set(Map.of());

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("Missing component metadata")
          || exception.getMessage().contains("could not scan"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("SCAN FAILURE") || report.contains("Missing component metadata"));
  }

  @Test
  public void acceptsLooseClassFileInProjectClasses() throws IOException {
    File classFile = temporaryFolder.newFile("Loose.class");
    Files.write(classFile.toPath(), classWithField("Loose", "Ljava/lang/String;"));
    task.getProjectClasses().from(classFile);
    task.getDependencyArtifacts().setFrom();

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("Project classes scanned: 1"));
  }

  @Test
  public void scansMethodsAnnotationsAndBytecodeJacksonReferences() throws IOException {
    File classesDir = temporaryFolder.newFolder("rich-out");
    Files.write(classesDir.toPath().resolve("Rich.class"), classWithRichJacksonThreeUsage("sample/Rich"));
    task.getProjectClasses().from(classesDir);
    task.getDependencyArtifacts().setFrom();

    try {
      task.verify();
      fail("expected GradleException");
    } catch (GradleException exception) {
      assertTrue(exception.getMessage().contains("findings"));
    }

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue("missing databind annotation findings:\n" + report,
        report.contains("JACKSON3_DATABIND_ANNOTATION"));
    assertTrue("missing api reference findings:\n" + report,
        report.contains("JACKSON3_API_REFERENCE"));
    assertTrue("missing class annotation context:\n" + report,
        report.contains("runtime-visible class annotation"));
    assertTrue("missing field annotation context:\n" + report,
        report.contains("runtime-invisible field annotation")
            || report.contains("runtime-visible field annotation"));
    assertTrue("missing record component context:\n" + report,
        report.contains("record component"));
    assertTrue("missing bytecode type context:\n" + report, report.contains("bytecode type"));
    assertTrue("missing invokedynamic/bootstrap context:\n" + report,
        report.contains("invokedynamic descriptor") || report.contains("bootstrap method"));
    assertTrue("missing catch type context:\n" + report, report.contains("catch type"));
    assertTrue("missing method annotation context:\n" + report,
        report.contains("runtime-visible method annotation")
            || report.contains("runtime-visible parameter annotation"));
  }

  @Test
  public void skipsDuplicateDependencyArtifacts() throws IOException {
    File jar = temporaryFolder.newFile("dup.jar");
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0");
    try (JarOutputStream output = new JarOutputStream(new FileOutputStream(jar), manifest)) {
      putClass(output, "com/example/Dup.class", classWithField("com/example/Dup", "Ljava/lang/String;"));
    }
    String absolute = jar.getAbsoluteFile().toPath().normalize().toString();
    task.getProjectClasses().setFrom();
    task.getDependencyArtifacts().from(jar, jar);
    task.getArtifactMetadataByPath().set(Map.of(
        absolute, "EXTERNAL\tcom.example:dup:1.0.0\tcom.example\t"
    ));

    task.verify();

    String report = Files.readString(reportFile.toPath(), StandardCharsets.UTF_8);
    assertTrue(report.contains("Dependency artifacts scanned: 1"));
  }

  private static void putClass(JarOutputStream output, String name, byte[] bytecode) throws IOException {
    output.putNextEntry(new JarEntry(name));
    output.write(bytecode);
    output.closeEntry();
  }

  private static byte[] classWithField(String internalName, String fieldDescriptor) {
    ClassWriter writer = new ClassWriter(0);
    writer.visit(V11, ACC_PUBLIC | ACC_SUPER, internalName, null, "java/lang/Object", null);
    writer.visitField(ACC_PUBLIC, "value", fieldDescriptor, null, null).visitEnd();
    MethodVisitor constructor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
    constructor.visitCode();
    constructor.visitVarInsn(Opcodes.ALOAD, 0);
    constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
    constructor.visitInsn(Opcodes.RETURN);
    constructor.visitMaxs(1, 1);
    constructor.visitEnd();
    writer.visitEnd();
    return writer.toByteArray();
  }

  private static byte[] classWithRichJacksonThreeUsage(String internalName) {
    ClassWriter writer = new ClassWriter(0);
    writer.visit(
        V11,
        ACC_PUBLIC | ACC_SUPER,
        internalName,
        "Ljava/lang/Object;Ltools/jackson/core/Versioned;",
        "java/lang/Object",
        new String[] {"tools/jackson/core/Versioned"}
    );
    writer.visitOuterClass(internalName + "$Outer", "factory",
        "()Ltools/jackson/databind/ObjectMapper;");
    writer.visitNestHost(internalName + "$Host");
    writer.visitNestMember(internalName + "$Member");
    writer.visitPermittedSubclass(internalName + "$Permitted");
    org.objectweb.asm.AnnotationVisitor classAnnotation =
        writer.visitAnnotation("Ltools/jackson/databind/annotation/JsonSerialize;", true);
    classAnnotation.visit("as", org.objectweb.asm.Type.getObjectType("tools/jackson/databind/JsonNode"));
    classAnnotation.visitEnum("include", "Ltools/jackson/annotation/JsonInclude$Include;", "NON_NULL");
    org.objectweb.asm.AnnotationVisitor nested =
        classAnnotation.visitAnnotation("using", "Ltools/jackson/databind/annotation/JsonDeserialize;");
    nested.visitEnd();
    org.objectweb.asm.AnnotationVisitor array = classAnnotation.visitArray("contentAs");
    array.visit(null, org.objectweb.asm.Type.getObjectType("tools/jackson/core/JsonParser"));
    array.visitEnd();
    classAnnotation.visitEnd();
    writer.visitTypeAnnotation(
        org.objectweb.asm.TypeReference.newSuperTypeReference(-1).getValue(),
        null,
        "Ltools/jackson/databind/annotation/JsonSerialize;",
        false
    ).visitEnd();

    org.objectweb.asm.FieldVisitor field = writer.visitField(
        ACC_PUBLIC,
        "mapper",
        "Ltools/jackson/databind/ObjectMapper;",
        "Ltools/jackson/databind/ObjectMapper;",
        null
    );
    field.visitAnnotation("Ltools/jackson/databind/annotation/JsonSerialize;", false).visitEnd();
    field.visitTypeAnnotation(
        org.objectweb.asm.TypeReference.newTypeReference(
            org.objectweb.asm.TypeReference.FIELD).getValue(),
        null,
        "Ltools/jackson/databind/annotation/JsonDeserialize;",
        true
    ).visitEnd();
    field.visitEnd();

    org.objectweb.asm.RecordComponentVisitor record =
        writer.visitRecordComponent("node", "Ltools/jackson/databind/JsonNode;",
            "Ltools/jackson/databind/JsonNode;");
    record.visitAnnotation("Ltools/jackson/databind/annotation/JsonSerialize;", true).visitEnd();
    record.visitTypeAnnotation(
        org.objectweb.asm.TypeReference.newTypeReference(
            org.objectweb.asm.TypeReference.FIELD).getValue(),
        null,
        "Ltools/jackson/databind/annotation/JsonDeserialize;",
        false
    ).visitEnd();
    record.visitEnd();

    MethodVisitor constructor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
    constructor.visitCode();
    constructor.visitVarInsn(Opcodes.ALOAD, 0);
    constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
    constructor.visitInsn(Opcodes.RETURN);
    constructor.visitMaxs(1, 1);
    constructor.visitEnd();

    MethodVisitor method = writer.visitMethod(
        ACC_PUBLIC,
        "run",
        "(Ljava/lang/String;)Ltools/jackson/databind/JsonNode;",
        "(Ljava/lang/String;)Ltools/jackson/databind/JsonNode;",
        new String[] {"tools/jackson/core/JacksonException"}
    );
    method.visitAnnotation("Ltools/jackson/databind/annotation/JsonDeserialize;", true).visitEnd();
    method.visitTypeAnnotation(
        org.objectweb.asm.TypeReference.newTypeReference(
            org.objectweb.asm.TypeReference.METHOD_RETURN).getValue(),
        null,
        "Ltools/jackson/databind/annotation/JsonSerialize;",
        true
    ).visitEnd();
    method.visitParameterAnnotation(0, "Ltools/jackson/databind/annotation/JsonNaming;", true).visitEnd();
    method.visitCode();
    org.objectweb.asm.Label start = new org.objectweb.asm.Label();
    org.objectweb.asm.Label end = new org.objectweb.asm.Label();
    org.objectweb.asm.Label handler = new org.objectweb.asm.Label();
    org.objectweb.asm.Label done = new org.objectweb.asm.Label();
    method.visitTryCatchBlock(start, end, handler, "tools/jackson/core/JacksonException");
    method.visitTryCatchAnnotation(
        org.objectweb.asm.TypeReference.newTypeReference(
            org.objectweb.asm.TypeReference.EXCEPTION_PARAMETER).getValue(),
        null,
        "Ltools/jackson/databind/annotation/JsonSerialize;",
        true
    ).visitEnd();
    method.visitLabel(start);
    method.visitTypeInsn(Opcodes.NEW, "tools/jackson/databind/ObjectMapper");
    method.visitInsn(Opcodes.DUP);
    method.visitMethodInsn(Opcodes.INVOKESPECIAL, "tools/jackson/databind/ObjectMapper", "<init>", "()V", false);
    method.visitVarInsn(Opcodes.ASTORE, 2);
    method.visitVarInsn(Opcodes.ALOAD, 0);
    method.visitFieldInsn(Opcodes.GETFIELD, internalName, "mapper", "Ltools/jackson/databind/ObjectMapper;");
    method.visitInsn(Opcodes.POP);
    method.visitLdcInsn(org.objectweb.asm.Type.getObjectType("tools/jackson/databind/JsonNode"));
    method.visitInsn(Opcodes.POP);
    method.visitLdcInsn(new org.objectweb.asm.ConstantDynamic(
        "const",
        "Ltools/jackson/databind/JsonNode;",
        new org.objectweb.asm.Handle(
            Opcodes.H_INVOKESTATIC,
            "tools/jackson/databind/ObjectMapper",
            "constBootstrap",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;)"
                + "Ltools/jackson/databind/JsonNode;",
            false
        ),
        org.objectweb.asm.Type.getObjectType("tools/jackson/databind/JsonNode")
    ));
    method.visitInsn(Opcodes.POP);
    method.visitLdcInsn(new org.objectweb.asm.Handle(
        Opcodes.H_INVOKESTATIC,
        "tools/jackson/databind/ObjectMapper",
        "provider",
        "()Ltools/jackson/databind/ObjectMapper;",
        false
    ));
    method.visitInsn(Opcodes.POP);
    method.visitInvokeDynamicInsn(
        "get",
        "()Ltools/jackson/databind/JsonNode;",
        new org.objectweb.asm.Handle(
            Opcodes.H_INVOKESTATIC,
            "tools/jackson/databind/ObjectMapper",
            "bootstrap",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;)"
                + "Ljava/lang/invoke/CallSite;",
            false
        ),
        org.objectweb.asm.Type.getObjectType("tools/jackson/databind/JsonNode")
    );
    method.visitInsn(Opcodes.POP);
    method.visitMultiANewArrayInsn("[Ltools/jackson/databind/JsonNode;", 1);
    method.visitInsn(Opcodes.POP);
    method.visitInsn(Opcodes.ACONST_NULL);
    method.visitLabel(end);
    method.visitJumpInsn(Opcodes.GOTO, done);
    method.visitLabel(handler);
    method.visitInsn(Opcodes.POP);
    method.visitInsn(Opcodes.ACONST_NULL);
    method.visitLabel(done);
    method.visitInsn(Opcodes.ARETURN);
    method.visitLocalVariable(
        "mapper",
        "Ltools/jackson/databind/ObjectMapper;",
        "Ltools/jackson/databind/ObjectMapper;",
        start,
        done,
        2
    );
    method.visitLocalVariableAnnotation(
        org.objectweb.asm.TypeReference.newTypeReference(
            org.objectweb.asm.TypeReference.LOCAL_VARIABLE).getValue(),
        null,
        new org.objectweb.asm.Label[] {start},
        new org.objectweb.asm.Label[] {done},
        new int[] {2},
        "Ltools/jackson/databind/annotation/JsonDeserialize;",
        true
    ).visitEnd();
    method.visitMaxs(3, 3);
    method.visitEnd();

    writer.visitEnd();
    return writer.toByteArray();
  }
}
