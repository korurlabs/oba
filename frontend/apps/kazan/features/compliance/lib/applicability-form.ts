import type {
  ApplicabilityFormValues,
  ApplicabilityUpdateRequest,
  RequirementListResponse,
} from "../schemas";

/** The form's starting values for a requirement. */
export function applicabilityFormDefaults(
  requirement: RequirementListResponse | undefined
): ApplicabilityFormValues {
  return {
    applicable: requirement?.applicable === false ? "no" : "yes",
    justification: requirement?.justification ?? "",
  };
}

/** The request body of the form; a blank justification is sent as null. */
export function applicabilityFormToRequest(
  values: ApplicabilityFormValues
): ApplicabilityUpdateRequest {
  const justification = values.justification.trim();
  return {
    applicable: values.applicable === "yes",
    justification: justification === "" ? null : justification,
  };
}
