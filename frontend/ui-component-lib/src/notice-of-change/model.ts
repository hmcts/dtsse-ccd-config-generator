import {
  DEFAULT_NOC_CASE_REFERENCE,
  DEFAULT_NOC_CONTINUE_TEXT,
  DEFAULT_NOC_FORM_ACTION,
  DEFAULT_NOC_HEADING,
  DEFAULT_NOC_INTRO
} from './defaults.js';
import type { NoticeOfChangeContext, NoticeOfChangeModel } from './types.js';

/**
 * Builds a shallow Notice of change start page for `hmctsUiNoticeOfChange`.
 * Full NoC journeys stay host-owned; this is an ExUI-shaped SSR stub.
 */
export function buildNoticeOfChangeModel(
  context: NoticeOfChangeContext = {}
): NoticeOfChangeModel {
  return {
    heading: context.heading ?? DEFAULT_NOC_HEADING,
    introText: context.introText ?? DEFAULT_NOC_INTRO,
    form: {
      action: context.formAction ?? DEFAULT_NOC_FORM_ACTION,
      method: context.formMethod ?? 'post'
    },
    caseReferenceInput: {
      id: DEFAULT_NOC_CASE_REFERENCE.id,
      name: DEFAULT_NOC_CASE_REFERENCE.name,
      label: {
        text: DEFAULT_NOC_CASE_REFERENCE.label.text,
        classes: DEFAULT_NOC_CASE_REFERENCE.label.classes
      },
      hint: {
        text: DEFAULT_NOC_CASE_REFERENCE.hint.text
      },
      classes: DEFAULT_NOC_CASE_REFERENCE.classes,
      autocomplete: DEFAULT_NOC_CASE_REFERENCE.autocomplete,
      inputmode: DEFAULT_NOC_CASE_REFERENCE.inputmode,
      spellcheck: DEFAULT_NOC_CASE_REFERENCE.spellcheck,
      ...(context.caseReferenceValue
        ? { value: context.caseReferenceValue }
        : {})
    },
    continueButton: {
      text: context.continueButtonText ?? DEFAULT_NOC_CONTINUE_TEXT
    }
  };
}
