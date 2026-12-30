import {
  buildAutoSkipPayload,
  mergeWorkflowStatesWithAutoSkip,
  resolveModuleForBusinessService,
} from "../utils/workflowCustomizationUtils";

/**
 * Extracts readable error text from DIGIT/UPYOG HTTP responses.
 */
const extractApiError = (err, fallbackMessage) =>
  err?.response?.data?.Errors?.[0]?.message ||
  err?.response?.data?.Errors?.[0]?.code ||
  err?.message ||
  fallbackMessage;

/**
 * Service layer for Transfer & Appointment -> Workflow Customization.
 */
export const WorkflowCustomizationService = {
  /**
   * Fetches workflow BusinessService states alongside saved AutoSkipStates entries
   * for the chosen ULB and Business Service.
   */
  async fetchWorkflowStatesAndAutoSkip({ tenantId, businessServiceOption }) {
    if (!tenantId || !businessServiceOption?.code) {
      return {
        rows: [],
        resolvedModule: businessServiceOption?.module || "bpa-service",
        businessServiceUuid: businessServiceOption?.code || "",
      };
    }

    try {
      const wfResponse = await Digit.WorkflowService.init(tenantId, businessServiceOption.code);
      const businessServiceObj = wfResponse?.BusinessServices?.[0] || null;
      const businessServiceUuid = businessServiceObj?.uuid || businessServiceOption.code;
      const resolvedModule = resolveModuleForBusinessService(
        businessServiceOption.code,
        businessServiceObj?.business
      );

      const autoSkipResponse = await Digit.WorkflowService.autoSkipStateSearch({
        tenantId,
        businessServices: businessServiceUuid,
      });

      const autoSkipStates = autoSkipResponse?.AutoSkipStates || [];
      const rows = mergeWorkflowStatesWithAutoSkip({
        businessServiceObj,
        autoSkipStates,
        selectedBusinessService: businessServiceOption,
      });

      return { rows, resolvedModule, businessServiceUuid };
    } catch (err) {
      throw new Error(extractApiError(err, "Failed to load workflow states for selected ULB and service."));
    }
  },

  /**
   * Creates or updates an AutoSkipStates entry when the user toggles a state's checkbox.
   */
  async toggleAutoSkipState({ tenantId, businessService, businessServiceCode, module, stateRow, nextActive }) {
    const { mode, payload } = buildAutoSkipPayload({
      tenantId,
      businessService,
      businessServiceCode,
      module,
      stateRow,
      nextActive,
    });

    try {
      const response =
        mode === "UPDATE"
          ? await Digit.WorkflowService.autoSkipStateUpdate(payload)
          : await Digit.WorkflowService.autoSkipStateCreate(payload);

      const savedRecord = response?.AutoSkipStates?.[0] || payload.AutoSkipStates[0];
      return { savedRecord, mode };
    } catch (err) {
      throw new Error(
        extractApiError(
          err,
          `Failed to ${nextActive ? "enable" : "disable"} auto-skip for ${stateRow?.state}.`
        )
      );
    }
  },
};
