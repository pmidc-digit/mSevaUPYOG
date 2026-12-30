import { ALL_OBPS_BUSINESS_SERVICES } from "../../../../constants/constants";

const BUSINESS_SERVICE_LABELS = {
  BPA: "BPA - Building Plan Approval",
  BPA_LOW: "BPA_LOW - Low Risk Building Plan",
  BPA_MC: "BPA_MC - Municipal Corporation Building Plan",
  BPA_OC: "BPA_OC - Occupancy Certificate",
  BPA_NP: "BPA_NP - Nagar Panchayat / Council Building Plan",
  BPA_MC_HIGH: "BPA_MC_HIGH - High Risk Building Plan (MC)",
  BPA_NP_HIGH: "BPA_NP_HIGH - High Risk Building Plan (NP)",
  BPA_MC_OTH: "BPA_MC_OTH - Other Building Plan (MC)",
  BPA_NP_OTH: "BPA_NP_OTH - Other Building Plan (NP)",
  CLU_MC: "CLU_MC - Change of Land Use (MC)",
  CLU_NP: "CLU_NP - Change of Land Use (NP)",
  CLU_MC_HIGH: "CLU_MC_HIGH - CLU High Risk (MC)",
  CLU_NP_HIGH: "CLU_NP_HIGH - CLU High Risk (NP)",
  CLU_MC_OTH: "CLU_MC_OTH - CLU Other (MC)",
  CLU_NP_OTH: "CLU_NP_OTH - CLU Other (NP)",
  NOC_MC: "NOC_MC - No Objection Certificate (MC)",
  NOC_NP: "NOC_NP - No Objection Certificate (NP)",
  Layout_mcl_up: "Layout_mcl_up - Layout (MCL UP)",
  Layout_mcl_abv: "Layout_mcl_abv - Layout (MCL Above)",
  Layout_mco_abv: "Layout_mco_abv - Layout (MCO Above)",
  Layout_mcUp: "Layout_mcUp - Layout (MC UP)",
  Layout_mclup: "Layout_mclup - Layout",
  ARCHITECT: "ARCHITECT - Architect Registration",
  ENGINEER: "ENGINEER - Engineer Registration",
  SUPERVISOR: "SUPERVISOR - Supervisor Registration",
  TOWNPLANNER: "TOWNPLANNER - Town Planner Registration",
  BPAREG_UPGRADE: "BPAREG_UPGRADE - License Upgrade",
};

export const resolveModuleForBusinessService = (code, backendBusiness) => {
  const value = String(code || "");
  if (value.startsWith("BPA")) return "bpa-service";
  if (value.startsWith("CLU")) return "clu-service";
  if (value.startsWith("NOC")) return "noc-service";
  if (value.toLowerCase().startsWith("layout")) return "layout-service";
  return backendBusiness || "BPAREG";
};

export const mapBusinessServiceCodesToOptions = (codes = []) =>
  (codes || []).map((code) => ({
    code,
    name: BUSINESS_SERVICE_LABELS[code] || code,
    module: resolveModuleForBusinessService(code),
  }));

/**
 * OBPAS Business Services derived from shared ALL_OBPS_BUSINESS_SERVICES constant.
 */
export const OBPAS_WORKFLOW_BUSINESS_SERVICES = mapBusinessServiceCodesToOptions(ALL_OBPS_BUSINESS_SERVICES);

/**
 * Resolves Business Service dropdown options from MDMS Workflow.obpasbusinessservices
 * matching the selected ULB's ulbType, with safe fallback to OBPAS_WORKFLOW_BUSINESS_SERVICES.
 */
export const getBusinessServicesForULB = ({ mdmsBusinessServices = [], selectedULB } = {}) => {
  if (!selectedULB) return [];
  if (!Array.isArray(mdmsBusinessServices) || mdmsBusinessServices.length === 0) {
    return OBPAS_WORKFLOW_BUSINESS_SERVICES;
  }

  const targetType = String(
    selectedULB?.city?.ulbType || selectedULB?.ulbType || selectedULB?.city?.ulbGrade || ""
  )
    .trim()
    .toLowerCase();

  if (!targetType) {
    return OBPAS_WORKFLOW_BUSINESS_SERVICES;
  }

  const matchedEntry = mdmsBusinessServices.find(
    (entry) => String(entry?.ulbType || "").trim().toLowerCase() === targetType
  );

  if (Array.isArray(matchedEntry?.businessservice) && matchedEntry.businessservice.length > 0) {
    return mapBusinessServiceCodesToOptions(matchedEntry.businessservice);
  }

  return OBPAS_WORKFLOW_BUSINESS_SERVICES;
};

/**
 * Indexes existing AutoSkipStates entries by `state` code, preferring active
 * records or the most recently modified entry if duplicates exist.
 */
export const buildAutoSkipLookup = (autoSkipStates = []) => {
  const map = new Map();
  if (!Array.isArray(autoSkipStates)) return map;

  autoSkipStates.forEach((record) => {
    const stateKey = record?.state ? String(record.state).trim() : "";
    if (!stateKey) return;

    const existing = map.get(stateKey);
    if (!existing) {
      map.set(stateKey, record);
      return;
    }

    const existingTime = Number(existing?.auditDetails?.lastModifiedTime || 0);
    const nextTime = Number(record?.auditDetails?.lastModifiedTime || 0);
    if ((record?.isActive === true && existing?.isActive !== true) || (record?.isActive === existing?.isActive && nextTime > existingTime)) {
      map.set(stateKey, record);
    }
  });

  return map;
};

/**
 * Combines workflow BusinessService states with saved AutoSkipStates records
 * into deduplicated rows for the Workflow Customization table.
 */
export const mergeWorkflowStatesWithAutoSkip = ({ businessServiceObj, autoSkipStates = [], selectedBusinessService }) => {
  const rawStates = Array.isArray(businessServiceObj?.states) ? businessServiceObj.states : [];
  const resolvedModule = resolveModuleForBusinessService(
    selectedBusinessService?.code || businessServiceObj?.businessService,
    businessServiceObj?.business
  );
  const autoSkipLookup = buildAutoSkipLookup(autoSkipStates);
  const seenStates = new Set();
  const rows = [];

  rawStates.forEach((wfState) => {
    const stateName = wfState?.state ? String(wfState.state).trim() : "";
    // Skip unnamed initial placeholder states (where state is "" or null) and duplicate entries
    if (!stateName || seenStates.has(stateName)) return;
    seenStates.add(stateName);

    const stateUuid = wfState?.uuid ? String(wfState.uuid).trim() : "";
    const autoSkipRecord = (stateUuid && autoSkipLookup.get(stateUuid)) || autoSkipLookup.get(stateName) || null;
    rows.push({
      uuid: stateUuid || stateName,
      state: stateName,
      applicationStatus: wfState.applicationStatus || stateName,
      autoSkipRecord,
      isAutoSkipActive: autoSkipRecord?.isActive === true,
      module: autoSkipRecord?.module || resolvedModule,
    });
  });

  return rows;
};

/**
 * Builds either an `_update` payload (preserving `id` and `auditDetails` when a record
 * already exists) or a `_create` payload for a newly skipped state.
 */
export const buildAutoSkipPayload = ({ tenantId, businessService, businessServiceCode, module, stateRow, nextActive }) => {
  const existingRecord = stateRow?.autoSkipRecord;
  const resolvedBusinessService = businessService || businessServiceCode;
  const resolvedState = stateRow?.uuid || stateRow?.state;
  const commentService = businessServiceCode || resolvedBusinessService;
  const resolvedModule = existingRecord?.module || module || stateRow?.module || "bpa-service";
  const resolvedComment =
    existingRecord?.comment ||
    `Auto skip ${nextActive ? "enabled" : "disabled"} for ${commentService} (${stateRow?.state})`;

  if (existingRecord?.id) {
    return {
      mode: "UPDATE",
      payload: {
        AutoSkipStates: [
          {
            id: existingRecord.id,
            tenantId,
            businessService: resolvedBusinessService,
            module: resolvedModule,
            state: resolvedState,
            isActive: Boolean(nextActive),
            comment: resolvedComment,
            ...(existingRecord.auditDetails ? { auditDetails: existingRecord.auditDetails } : {}),
          },
        ],
      },
    };
  }

  return {
    mode: "CREATE",
    payload: {
      AutoSkipStates: [
        {
          tenantId,
          businessService: resolvedBusinessService,
          module: resolvedModule,
          state: resolvedState,
          isActive: Boolean(nextActive),
          comment: resolvedComment,
        },
      ],
    },
  };
};
