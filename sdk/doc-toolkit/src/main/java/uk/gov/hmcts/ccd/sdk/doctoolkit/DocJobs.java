package uk.gov.hmcts.ccd.sdk.doctoolkit;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import uk.gov.hmcts.ccd.sdk.doctoolkit.jobs.DocJobRepository;
import uk.gov.hmcts.ccd.sdk.doctoolkit.jobs.DocRequestJson;

/**
 * Renders a case's document in the background and hands each version to the service's
 * {@link DocJobHandler}. Spring Boot services get one when {@code ccd.doc-toolkit.jobs.enabled}
 * is true.
 *
 * <pre>{@code
 * @Component
 * class CaseBundleHook implements CaseEventHook {
 *   public void afterCaseEvent(CaseEventContext event) {
 *     docJobs.submit(event.caseReference(), "case-bundle", bundle.build(event.caseReference()));
 *   }
 * }
 * }</pre>
 */
public final class DocJobs {
  private static final Logger log = LoggerFactory.getLogger(DocJobs.class);

  /**
   * The largest stored request, room for a document the service generates itself. Inline content
   * is stored with the job and hashed on every submit, so documents the case already has belong in
   * CDAM, referred to by id.
   */
  static final int MAX_REQUEST_BYTES = 10 * 1024 * 1024;

  private final DocJobRepository repository;

  /** How soon a job is rendered: background jobs wait until no case event's job is due. */
  public enum Priority {
    /** Work from a case event. */
    NORMAL(0),
    /** Work nobody is waiting for, such as rebuilding every case's document. */
    BACKGROUND(1);

    // The value stored in bundling.doc_job.priority: lower is claimed first.
    private final int stored;

    Priority(int stored) {
      this.stored = stored;
    }
  }

  /** Created by the auto-configuration. */
  public DocJobs(DocJobRepository repository) {
    this.repository = Validate.requireNonNull(repository, "repository");
  }

  /**
   * Renders {@code request} as the case's document {@code key}. A case has one job per key: a
   * newer request replaces one not yet handed over, and a render of a replaced request is handed
   * to nobody. A request the same as the one last handed to the service does nothing, and cancels
   * any newer one still pending, so it is cheap to submit after every case event. One that could
   * not be made is tried again when submitted again. A document
   * made once, such as an order, is submitted under a key of its own, such as
   * {@code "order-" + orderId}.
   *
   * <p>Build and submit the request in a {@code CaseEventHook}, after the event writes the case
   * row. The case lock orders submissions, and the queued job rolls back with the event.
   * The worker passes the event's revision to the handler as {@link DocJob#caseRevision()}.
   *
   * @return whether this queued a render: false when the request is the same as the one last
   *     handed to the service or the one already pending, so the document needs nothing doing
   * @throws IllegalArgumentException if the request holds a local file, which a worker elsewhere
   *     cannot read; use {@link DocSource#bytes} or CDAM
   * @throws IllegalStateException if the request is over 10 MiB; put large content in CDAM
   * @throws org.springframework.dao.DataIntegrityViolationException if the case does not exist
   */
  public boolean submit(long caseReference, String key, PdfRequest request) {
    return submit(caseReference, key, request, Priority.NORMAL);
  }

  /**
   * Submits as {@link #submit(long, String, PdfRequest)} does, at {@code priority}. Use
   * {@link Priority#BACKGROUND} for work outside a case event, such as a job rebuilding every
   * case's document, so it does not hold up documents for cases people are working on. A case event
   * submitting the same document moves its pending background job forward.
   */
  public boolean submit(long caseReference, String key, PdfRequest request, Priority priority) {
    Validate.requireNonNull(priority, "priority");
    Validate.requireNonBlank(key, "key");
    String json = DocRequestJson.write(Validate.requireNonNull(request, "request"));
    int size = json.getBytes(StandardCharsets.UTF_8).length;
    if (size > MAX_REQUEST_BYTES) {
      throw new IllegalStateException("The " + key + " request for case " + caseReference
          + " is " + size + " bytes, over " + MAX_REQUEST_BYTES
          + ": put large content in CDAM rather than inline");
    }
    boolean queued = repository.submit(caseReference, key, json, priority.stored);
    if (queued) {
      log.info("Case {} {} changed; render queued", caseReference, key);
    }
    return queued;
  }
}
