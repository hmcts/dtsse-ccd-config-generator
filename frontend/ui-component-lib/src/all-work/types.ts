import type { MyWorkContext, MyWorkModel, MyWorkTab } from '../my-work/types.js';

/** All work reuses the My work model shape (tabs + MoJ sortable tables). */
export type AllWorkModel = MyWorkModel;
export type AllWorkTab = MyWorkTab;

export type AllWorkContext = MyWorkContext;
