package uk.gov.hmcts.ccd.sdk.tasklist;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.extern.slf4j.Slf4j;

/**
 * One row of a task list. Its pages are added as the event's pages are declared, so the section never holds a page
 * list that can drift from the event definition.
 *
 * @param <T> the case data the section's rules are evaluated against
 */
@Slf4j
public final class TaskListSection<T> {

  private final String id;
  private final String title;
  private final String group;
  private final Function<T, String> entryPage;
  private final Predicate<T> appliesWhen;
  private final Function<T, Set<String>> completedBy;
  private final Set<String> possibleCompletedBy;
  private final Set<String> requiredSectionIds;
  private final List<String> pageIds = new ArrayList<>();

  private TaskListSection(Builder<T> builder) {
    this.id = builder.id;
    this.title = builder.title;
    this.group = builder.group;
    this.entryPage = builder.entryPage;
    this.appliesWhen = builder.appliesWhen;
    this.completedBy = builder.completedBy;
    this.possibleCompletedBy = Set.copyOf(builder.possibleCompletedBy);
    this.requiredSectionIds = Set.copyOf(builder.requiredSectionIds);
  }

  public static <T> Builder<T> builder(String id, String title) {
    return new Builder<>(id, title);
  }

  public String getId() {
    return id;
  }

  public String getTitle() {
    return title;
  }

  /**
   * The heading shared by consecutive sections with the same group, or null for none.
   */
  public String getGroup() {
    return group;
  }

  public Set<String> getRequiredSectionIds() {
    return requiredSectionIds;
  }

  public List<String> getPageIds() {
    return Collections.unmodifiableList(pageIds);
  }

  public boolean containsPage(String pageId) {
    return pageIds.contains(pageId);
  }

  /**
   * Adds a page the SDK generates, ahead of the pages the service declared.
   */
  public void prependPage(String pageId) {
    if (!pageIds.contains(pageId)) {
      pageIds.addFirst(pageId);
    }
  }

  /**
   * Called as the event's pages are declared.
   */
  public void addPage(String pageId) {
    if (!pageIds.contains(pageId)) {
      pageIds.add(pageId);
    }
  }

  public boolean appliesTo(T data) {
    return appliesWhen.test(data);
  }

  /**
   * The pages declared as the section's entry, when it has a rule for them; the first page otherwise.
   */
  public String entryPageFor(T data) {
    return entryPageFor(data, Set.of());
  }

  /**
   * As {@link #entryPageFor(Object)}. A rule whose result is not a shown page of the section, null included, is logged
   * and the section's first page that is not in {@code hiddenPages} is used instead.
   */
  public String entryPageFor(T data, Set<String> hiddenPages) {
    if (pageIds.isEmpty()) {
      throw new IllegalStateException("Task list section '%s' has no pages".formatted(id));
    }
    if (entryPage != null) {
      String page = entryPage.apply(data);
      if (page != null && pageIds.contains(page) && !hiddenPages.contains(page)) {
        return page;
      }
      log.warn("The entry page rule of task list section '{}' returned '{}', which is not one of its pages or is"
          + " hidden", id, page);
    }
    return pageIds.stream().filter(candidate -> !hiddenPages.contains(candidate)).findFirst()
        .orElse(pageIds.getFirst());
  }

  /**
   * The page a user who has begun the section comes back to: the first shown page from its entry page on that
   * {@code unanswered} accepts, so they return where they stopped rather than to its start. The entry page when
   * there is none, as when every page is answered.
   */
  public String resumePageFor(T data, Set<String> hiddenPages, Predicate<String> unanswered) {
    String entry = entryPageFor(data, hiddenPages);
    return pageIds.subList(pageIds.indexOf(entry), pageIds.size()).stream()
        .filter(page -> !hiddenPages.contains(page))
        .filter(unanswered)
        .findFirst().orElse(entry);
  }

  /**
   * The pages that complete the section for the data; the section's last page when none were declared.
   */
  public Set<String> completedByFor(T data) {
    return completedByFor(data, Set.of());
  }

  /**
   * As {@link #completedByFor(Object)}, without the pages in {@code hiddenPages}. The default is the last page not
   * hidden, and so is the fallback when every declared completing page is hidden, so a last
   * page whose show condition is false does not leave the section unable to be completed.
   */
  public Set<String> completedByFor(T data, Set<String> hiddenPages) {
    if (completedBy != null) {
      Set<String> declared = Objects.requireNonNullElse(completedBy.apply(data), Set.of());
      Set<String> inSection = new HashSet<>();
      declared.forEach(page -> {
        if (pageIds.contains(page)) {
          inSection.add(page);
        } else {
          log.warn("The completing pages rule of task list section '{}' returned '{}', which is not one of its"
              + " pages, so it is ignored", id, page);
        }
      });
      Set<String> shown = new HashSet<>(inSection);
      shown.removeAll(hiddenPages);
      if (shown.isEmpty() && !inSection.isEmpty()) {
        return lastShownPage(hiddenPages);
      }
      return shown;
    }
    return lastShownPage(hiddenPages);
  }

  private Set<String> lastShownPage(Set<String> hiddenPages) {
    return pageIds.reversed().stream().filter(page -> !hiddenPages.contains(page)).findFirst()
        .map(Set::of).orElse(Set.of());
  }

  /**
   * Every page that completes the section for some data, together with the ones for {@code data}.
   */
  public Set<String> allCompletedByFor(T data, Set<String> hiddenPages) {
    Set<String> pages = new HashSet<>(possibleCompletedBy);
    pages.addAll(completedByFor(data, hiddenPages));
    if (completedBy == null && !pageIds.isEmpty()) {
      pages.add(pageIds.getLast());
    }
    return pages;
  }

  /**
   * Whether the user has confirmed the section: one of its completing pages for {@code data} is saved.
   */
  public boolean isConfirmed(T data, Set<String> savedPageIds, Set<String> hiddenPages) {
    return completedByFor(data, hiddenPages).stream().anyMatch(savedPageIds::contains);
  }

  /**
   * The pages that can complete the section whatever the data, as declared.
   */
  Set<String> declaredCompletedBy() {
    return possibleCompletedBy;
  }

  /**
   * What a service declares of a section in {@code FieldCollectionBuilder.section}.
   */
  public static final class Builder<T> {

    private final String id;
    private final String title;
    private String group;
    private Function<T, String> entryPage;
    private Predicate<T> appliesWhen = data -> true;
    private Function<T, Set<String>> completedBy;
    private final Set<String> possibleCompletedBy = new HashSet<>();
    private final Set<String> requiredSectionIds = new HashSet<>();

    private Builder(String id, String title) {
      this.id = id;
      this.title = title;
    }

    /**
     * Heading over this section and the sections after it, until another group is named.
     */
    public Builder<T> group(String group) {
      this.group = group;
      return this;
    }

    /**
     * The page the task list sends the user to, which may depend on the data. Defaults to the first page.
     */
    public Builder<T> entryPage(Function<T, String> entryPage) {
      this.entryPage = entryPage;
      return this;
    }

    /**
     * Only applies to a case when the predicate holds. Defaults to always.
     */
    public Builder<T> appliesWhen(Predicate<T> appliesWhen) {
      this.appliesWhen = appliesWhen;
      return this;
    }

    /**
     * The pages that, once saved, confirm the section. Defaults to the section's last page.
     */
    public Builder<T> completedBy(String... pageIds) {
      Set<String> pages = Set.of(pageIds);
      this.completedBy = data -> pages;
      possibleCompletedBy.addAll(pages);
      return this;
    }

    /**
     * The pages that confirm the section, which may depend on the data. Name every page the rule can return in
     * {@link #possibleCompletedBy}, so that a changed answer withdraws the confirmation whichever was saved.
     */
    public Builder<T> completedBy(Function<T, Set<String>> completedBy) {
      this.completedBy = completedBy;
      return this;
    }

    /**
     * Every page a data-dependent {@code completedBy} rule can return.
     */
    public Builder<T> possibleCompletedBy(String... pageIds) {
      possibleCompletedBy.addAll(Set.of(pageIds));
      return this;
    }

    /**
     * Not available until each named section, where it applies, has every question it shows answered, or shows
     * none. The named sections need not be confirmed. Each must be declared earlier in the event.
     */
    public Builder<T> requires(String... sectionIds) {
      requiredSectionIds.addAll(Set.of(sectionIds));
      return this;
    }

    public TaskListSection<T> build() {
      return new TaskListSection<>(this);
    }
  }
}
