import {
  ControlOutcome,
  ControlStatus,
  type ControlDetailResponse,
  type ControlListResponse,
  type ControlFormInput,
  type ControlCreateRequest,
  type ControlFormValues,
  type ControlUpdateRequest,
} from "../schemas";

/** Weight a new control starts with; the admin sets the real one in the dialog. */
export const CONTROL_DEFAULT_WEIGHT = 10;

/**
 * The status an outcome implies, as the server derives it: not performed is
 * not started, not applicable stays not applicable, any result is done. The
 * control dialog prefills the status with it when the outcome changes; the
 * user can still pick another one, which the server then keeps.
 */
export function deriveControlStatus(outcome: ControlOutcome): ControlStatus {
  switch (outcome) {
    case ControlOutcome.TODO:
      return ControlStatus.NOT_STARTED;
    case ControlOutcome.NOT_APPLICABLE:
      return ControlStatus.NOT_APPLICABLE;
    case ControlOutcome.PASS:
    case ControlOutcome.PARTIAL:
    case ControlOutcome.FAIL:
    case ControlOutcome.NO_LICENSE:
      return ControlStatus.DONE;
  }
}

/** Form values of the create dialog, or of the edit dialog for `control`. */
export function controlFormDefaults(control?: ControlListResponse): ControlFormInput {
  if (!control) {
    return {
      name: "",
      description: "",
      expected: "",
      weight: CONTROL_DEFAULT_WEIGHT,
      category: null,
      outcome: ControlOutcome.TODO,
      status: deriveControlStatus(ControlOutcome.TODO),
    };
  }
  return {
    name: control.name,
    description: control.description ?? "",
    expected: control.expected,
    weight: control.weight,
    category: control.category,
    outcome: control.outcome,
    status: control.status,
  };
}

/**
 * The request body of validated form values. An empty description is sent
 * as null, which clears it; outcome and status are always sent, so the
 * server stores what the dialog shows.
 */
export function controlFormToRequest(values: ControlFormValues): ControlCreateRequest {
  return {
    name: values.name,
    description: values.description === "" ? null : values.description,
    expected: values.expected,
    weight: values.weight,
    category: values.category,
    outcome: values.outcome,
    status: values.status,
  };
}

/**
 * The edit request of validated form values and the control detail the form
 * was filled from. The detail's version makes the server refuse the save
 * when someone changed the control since. Its requirement and asset links go
 * back unchanged, because the server replaces the control's links with
 * exactly the sets it receives and the form does not edit them.
 */
export function controlFormToUpdateRequest(
  values: ControlFormValues,
  base: Pick<ControlDetailResponse, "version" | "requirementIds" | "assetIds">
): ControlUpdateRequest {
  return {
    ...controlFormToRequest(values),
    requirementIds: [...base.requirementIds],
    assetIds: [...base.assetIds],
    version: base.version,
  };
}
