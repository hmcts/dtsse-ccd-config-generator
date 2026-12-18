package uk.gov.hmcts.ccd.sdk.doctoolkit;

import java.util.List;

/**
 * Hands each job to the service's handler whose {@link DocJobHandler#keyPrefix()} its key starts
 * with. Created by the auto-configuration from the service's {@link DocJobHandler} beans.
 */
public final class DocJobHandlers implements DocJobHandler {
  private final List<DocJobHandler> handlers;

  /**
   * Routes between {@code handlers}.
   *
   * @throws IllegalStateException if one handler's prefix starts with another's, as a key could
   *     then be either's
   */
  public DocJobHandlers(List<DocJobHandler> handlers) {
    this.handlers = List.copyOf(handlers);
    for (DocJobHandler one : handlers) {
      for (DocJobHandler other : handlers) {
        if (one != other && other.keyPrefix().startsWith(one.keyPrefix())) {
          throw new IllegalStateException("DocJobHandlers " + one.getClass().getName() + " and "
              + other.getClass().getName() + " would both take keys starting \""
              + other.keyPrefix() + "\": give each a keyPrefix() of its own");
        }
      }
    }
  }

  @Override
  public void completed(DocJob job, UploadedDoc uploaded) throws Exception {
    handlerFor(job).completed(job, uploaded);
  }

  @Override
  public void failed(DocJob job, DocJobFailure failure) throws Exception {
    handlerFor(job).failed(job, failure);
  }

  private DocJobHandler handlerFor(DocJob job) {
    return handlers.stream()
        .filter(handler -> job.key().startsWith(handler.keyPrefix()))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("No DocJobHandler has a keyPrefix() that "
            + job.key() + " starts with"));
  }
}
