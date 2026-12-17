type ChoiceItem = { value: string; text: string };
type ChoiceKey = 'selected' | 'checked';

function markChosen(
  items: ReadonlyArray<ChoiceItem & Partial<Record<ChoiceKey, boolean>>>,
  value: string | undefined,
  key: ChoiceKey
): Array<ChoiceItem & Partial<Record<ChoiceKey, true>>> {
  return items.map((item) => {
    const chosen = value === undefined
      ? Boolean(item[key])
      : item.value === value;
    const copy = { value: item.value, text: item.text };

    if (!chosen) {
      return copy;
    }
    return key === 'selected' ? { ...copy, selected: true } : { ...copy, checked: true };
  });
}

/**
 * Copies `govukSelect` items, keeping only `value` and `text`, and marks one as selected:
 * the item matching `value`, or, when no value is given, any item already marked selected.
 */
export function withSelectedItem(
  items: ReadonlyArray<ChoiceItem & { selected?: boolean }>,
  value: string | undefined
): Array<ChoiceItem & { selected?: true }> {
  return markChosen(items, value, 'selected');
}

/** The same as {@link withSelectedItem} for `govukRadios` items, which use `checked`. */
export function withCheckedItem(
  items: ReadonlyArray<ChoiceItem & { checked?: boolean }>,
  value: string | undefined
): Array<ChoiceItem & { checked?: true }> {
  return markChosen(items, value, 'checked');
}
