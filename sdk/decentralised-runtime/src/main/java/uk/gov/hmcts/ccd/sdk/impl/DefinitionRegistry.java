package uk.gov.hmcts.ccd.sdk.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.domain.model.definition.CaseTypeDefinition;

@Component
@Slf4j
class DefinitionRegistry {

  private final ObjectMapper mapper;
  private final File snapshotDirectory;
  private Map<String, CaseTypeDefinition> definitions;

  @Autowired
  DefinitionRegistry(@Qualifier("ccd_mapper") ObjectMapper definitionMapper) {
    this(definitionMapper, new File("build/cftlib/definition-snapshots"));
  }

  DefinitionRegistry(ObjectMapper definitionMapper, File snapshotDirectory) {
    this.mapper = definitionMapper;
    this.snapshotDirectory = snapshotDirectory;
  }

  Optional<CaseTypeDefinition> find(String caseTypeId) {
    return Optional.ofNullable(loadDefinitions().get(caseTypeId));
  }

  void requireDefinitions() {
    if (loadDefinitions().isEmpty()) {
      throw new IllegalStateException(
          "CCD messaging is enabled but no definition snapshots were found in "
              + snapshotDirectory.getAbsolutePath()
              + ". Set ccd.messaging.enabled=false if this service does not publish CCD messages."
      );
    }
  }

  /**
   * Lazily loads case type definitions from the generated snapshot directory, once. A service that ships no
   * snapshots gets an empty registry, which is not rescanned on every lookup.
   */
  @SneakyThrows
  synchronized Map<String, CaseTypeDefinition> loadDefinitions() {
    if (this.definitions != null) {
      return this.definitions;
    }
    var loaded = new HashMap<String, CaseTypeDefinition>();
    File[] jsonFiles = snapshotDirectory.listFiles((dir, name) -> name.endsWith(".json"));

    if (jsonFiles != null) {
      for (File file : jsonFiles) {
        String fileNameWithoutExtension = file.getName().substring(0, file.getName().lastIndexOf("."));
        CaseTypeDefinition definition = mapper.readValue(file, CaseTypeDefinition.class);
        loaded.put(fileNameWithoutExtension, definition);
      }
    }

    this.definitions = Map.copyOf(loaded);
    if (this.definitions.isEmpty()) {
      log.info("DefinitionRegistry: no definition snapshots found in {}", snapshotDirectory.getAbsolutePath());
    } else {
      log.info("DefinitionRegistry loaded {} case type definitions", this.definitions.size());
    }
    return this.definitions;
  }
}
