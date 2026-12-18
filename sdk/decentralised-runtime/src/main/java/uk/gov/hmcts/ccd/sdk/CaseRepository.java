package uk.gov.hmcts.ccd.sdk;

import java.util.Optional;

/**
 * Loads a case as the service's own type, as its {@link CaseView} presents it.
 *
 * <p>Inject this, declaring the case's types, rather than querying the {@code ccd} schema, whose tables are internal
 * to the SDK. No bean needs to be declared:
 *
 * <pre>{@code
 * private final CaseRepository<CaseData, State> cases;
 * }</pre>
 *
 * <p>This is a system-level API. A case is returned with no access checks, unlike CCD, so a service that shows it to
 * users is responsible for deciding what each user may see.
 *
 * <p>A lookup costs what the case type's {@link CaseView} costs, since the view runs on every call. No lock is taken.
 * The read joins the caller's transaction if there is one, so within an event or a system event it sees that
 * transaction's writes.
 *
 * <p>Do not call this from a {@link CaseView}: the view would call itself. A view may depend on a bean that holds a
 * repository, as long as the view does not use it while presenting a case.
 *
 * @param <CaseType> the case type's {@link CaseView} case class, or a supertype of it
 * @param <StateType> the case type's state enum
 */
public interface CaseRepository<CaseType, StateType extends Enum<StateType>> {

  /**
   * The case as its {@link CaseView} presents it.
   *
   * @param caseReference the case's 16 digit reference
   * @return the case, or empty if it does not exist
   * @throws IllegalStateException if the case's view does not produce the declared case or state type
   */
  Optional<StoredCase<CaseType, StateType>> find(long caseReference);
}
