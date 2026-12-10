import { buildMyWorkModel } from '../my-work/model.js';
import {
  DEFAULT_ALL_WORK_HEADING,
  DEFAULT_ALL_WORK_SECTIONS
} from './defaults.js';
import type { AllWorkContext, AllWorkModel } from './types.js';

/**
 * Builds the All work page model for `hmctsUiAllWork`.
 * Reuses My work structure with All work defaults (Tasks / Cases).
 */
export function buildAllWorkModel(context: AllWorkContext = {}): AllWorkModel {
  const next: Parameters<typeof buildMyWorkModel>[0] = {
    heading: context.heading ?? DEFAULT_ALL_WORK_HEADING,
    sections: context.sections ?? DEFAULT_ALL_WORK_SECTIONS,
    workFilter: {
      form: { action: '/work/all-work/tasks', method: 'get' },
      ...context.workFilter
    }
  };

  if (context.showFilterButtonText !== undefined) {
    next.showFilterButtonText = context.showFilterButtonText;
  }

  if (context.showWorkFilter !== undefined) {
    next.showWorkFilter = context.showWorkFilter;
  }

  return buildMyWorkModel(next);
}
