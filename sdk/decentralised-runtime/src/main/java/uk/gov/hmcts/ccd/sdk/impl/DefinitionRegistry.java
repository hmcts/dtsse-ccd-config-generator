package uk.gov.hmcts.ccd.sdk.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternUtils;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.domain.model.definition.CaseTypeDefinition;

/**
 * The service's case type definitions, one snapshot file per case type. They are read from the Spring resource
 * location {@code ccd.definition-snapshots.location}, such as {@code classpath:definition-snapshots/}, and by default
 * from {@code build/cftlib/definition-snapshots}, where cftlib's dumpCCDDefinitions task writes them.
 */
@Component
@Slf4j
class DefinitionRegistry {

  static final String DEFAULT_LOCATION = "file:build/cftlib/definition-snapshots/";

  private final ObjectMapper mapper;
  private final String location;
  private final ResourcePatternResolver resolver;
  private Map<String, CaseTypeDefinition> definitions;

  @Autowired
  DefinitionRegistry(@Qualifier("ccd_mapper") ObjectMapper definitionMapper,
                     @Value("${ccd.definition-snapshots.location:" + DEFAULT_LOCATION + "}") String location,
                     ResourceLoader resourceLoader) {
    this.mapper = definitionMapper;
    this.location = location.endsWith("/") ? location : location + "/";
    this.resolver = ResourcePatternUtils.getResourcePatternResolver(resourceLoader);
  }

  DefinitionRegistry(ObjectMapper definitionMapper, File snapshotDirectory) {
    this(definitionMapper, snapshotDirectory.toURI().toString(), new DefaultResourceLoader());
  }

  Optional<CaseTypeDefinition> find(String caseTypeId) {
    return Optional.ofNullable(loadDefinitions().get(caseTypeId));
  }

  void requireDefinitions() {
    if (loadDefinitions().isEmpty()) {
      throw new IllegalStateException(
          "CCD messaging is enabled but no definition snapshots were found in "
              + location
              + ". Set ccd.definition-snapshots.location to where they are,"
              + " or ccd.messaging.enabled=false if this service does not publish CCD messages."
      );
    }
  }

  /**
   * Lazily loads the case type definitions from the snapshot location, once. A service that ships no snapshots gets
   * an empty registry, which is not rescanned on every lookup.
   */
  @SneakyThrows
  synchronized Map<String, CaseTypeDefinition> loadDefinitions() {
    if (this.definitions != null) {
      return this.definitions;
    }
    var loaded = new HashMap<String, CaseTypeDefinition>();
    for (Resource snapshot : snapshots()) {
      String fileName = snapshot.getFilename();
      try (InputStream json = snapshot.getInputStream()) {
        loaded.put(fileName.substring(0, fileName.lastIndexOf('.')), mapper.readValue(json, CaseTypeDefinition.class));
      }
    }

    this.definitions = Map.copyOf(loaded);
    if (this.definitions.isEmpty()) {
      log.info("DefinitionRegistry: no definition snapshots found in {}", location);
    } else {
      log.info("DefinitionRegistry loaded {} case type definitions from {}", this.definitions.size(), location);
    }
    return this.definitions;
  }

  private Resource[] snapshots() throws IOException {
    try {
      return resolver.getResources(location + "*.json");
    } catch (FileNotFoundException missing) {
      // A classpath: location that does not exist. A file: location that does not exist gives no resources.
      return new Resource[0];
    }
  }
}
