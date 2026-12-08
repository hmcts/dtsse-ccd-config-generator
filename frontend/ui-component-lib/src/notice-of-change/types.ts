export type NoticeOfChangeModel = {
  heading: string;
  introText: string;
  form: {
    action: string;
    method: 'get' | 'post';
  };
  caseReferenceInput: {
    id: string;
    name: string;
    label: {
      text: string;
      classes?: string;
    };
    hint?: {
      text: string;
    };
    classes?: string;
    autocomplete?: string;
    inputmode?: string;
    spellcheck?: boolean;
    value?: string;
  };
  continueButton: {
    text: string;
  };
};

export type NoticeOfChangeContext = {
  heading?: string;
  introText?: string;
  formAction?: string;
  formMethod?: 'get' | 'post';
  caseReferenceValue?: string;
  continueButtonText?: string;
};
