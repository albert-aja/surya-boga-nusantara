export type InputType = "NUMBER" | "INTEGER" | "TEXT" | "BOOLEAN" | "DATETIME" | "GROUP";

/** A rule input field from GET /api/v1/process/rules. `fields` holds a GROUP's row fields. */
export interface InputField {
  key: string;
  type: InputType;
  required: boolean;
  fields: InputField[];
}

/** A profile param field from the rule catalogs. */
export interface ParamField {
  key: string;
  type: "NUMBER" | "LIST" | "PAIR_LIST";
  required: boolean;
  bound: "NONE" | "POSITIVE" | "NON_NEGATIVE";
  max?: number | null;
  wholeNumber: boolean;
}

export interface RuleEntry {
  code: string;
  inputFields: InputField[];
  paramFields: ParamField[];
}

export interface ProfileRuleEntry {
  code: string;
  requiresItem: boolean;
  paramFields: ParamField[];
}
