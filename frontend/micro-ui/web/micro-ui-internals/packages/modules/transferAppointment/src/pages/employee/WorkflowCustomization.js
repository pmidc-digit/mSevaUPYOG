import React, { useState, useEffect, useMemo, useCallback, useRef } from "react";
import { useTranslation } from "react-i18next";
import {
  Header,
  Card,
  CardLabel,
  Dropdown,
  SubmitBar,
  ToggleSwitch,
  Toast,
} from "@mseva/digit-ui-react-components";
import JurisdictionTable from "../../components/JurisdictionTable";
import { isStateLevelUser } from "../../utils/jurisdictionUtils";
import { getBusinessServicesForULB } from "../../utils/workflowCustomizationUtils";
import { WorkflowCustomizationService } from "../../services/workflowCustomizationService";

/**
 * Workflow Customization Page (Transfer & Appointment Module)
 * Allows ULB / state admins to search OBPAS workflow states for a selected ULB and
 * business service and toggle automatic state skipping via egov-workflow-v2.
 */
const WorkflowCustomization = () => {
  const { t } = useTranslation();
  const stateCode = Digit.ULBService.getStateId();
  const currentUserTenantId = Digit.ULBService.getCurrentTenantId();
  const isStateUser = isStateLevelUser(currentUserTenantId);
  const { data: rawTenants = [], isLoading: tenantsLoading } = Digit.Hooks.useTenants();
  const { data: workflowMdmsData = {}, isLoading: mdmsLoading } = Digit.Hooks.useCustomMDMS(
    stateCode,
    "Workflow",
    [{ name: "obpasbusinessservices" }]
  );

  const ulbOptions = useMemo(() => {
    return [...(rawTenants || [])].sort((a, b) =>
      String(a?.name || a?.code || "").localeCompare(String(b?.name || b?.code || ""))
    );
  }, [rawTenants]);

  const [selectedULB, setSelectedULB] = useState(null);
  const [selectedBusinessService, setSelectedBusinessService] = useState(null);

  const businessServiceOptions = useMemo(
    () =>
      getBusinessServicesForULB({
        mdmsBusinessServices: workflowMdmsData?.Workflow?.obpasbusinessservices,
        selectedULB,
      }),
    [workflowMdmsData, selectedULB]
  );

  const handleUlbSelect = useCallback(
    (nextUlb) => {
      setSelectedULB(nextUlb);
      if (nextUlb?.code !== selectedULB?.code) {
        setSelectedBusinessService(null);
      }
    },
    [selectedULB]
  );
  const [searchedContext, setSearchedContext] = useState(null);
  const [hasSearched, setHasSearched] = useState(false);
  const [stateRows, setStateRows] = useState([]);
  const [isLoadingStates, setIsLoadingStates] = useState(false);
  const [savingStates, setSavingStates] = useState({});
  const [toast, setToast] = useState(null);

  const fetchRequestIdRef = useRef(0);
  const savingStatesRef = useRef({});
  savingStatesRef.current = savingStates;

  // Auto-dismiss Toast after 5 seconds
  useEffect(() => {
    if (!toast) return undefined;
    const timer = setTimeout(() => setToast(null), 5000);
    return () => clearTimeout(timer);
  }, [toast]);

  // Pre-fill own ULB for ULB-level users (locked), or initialize if matched in tenant list
  useEffect(() => {
    if (selectedULB || !currentUserTenantId || ulbOptions.length === 0) return;
    const ownUlb = ulbOptions.find(
      (u) => String(u?.code || "").toLowerCase() === String(currentUserTenantId).toLowerCase()
    );
    if (ownUlb) {
      setSelectedULB(ownUlb);
    }
  }, [ulbOptions, currentUserTenantId, selectedULB]);

  const handleSearch = useCallback(
    async (e) => {
      if (e) e.preventDefault();
      if (!selectedULB?.code || !selectedBusinessService?.code) {
        setToast({
          error: true,
          label: "Please select both ULB and Business Service before searching.",
        });
        return;
      }

      const reqId = ++fetchRequestIdRef.current;
      setIsLoadingStates(true);
      setHasSearched(true);

      try {
        const { rows, resolvedModule, businessServiceUuid } =
          await WorkflowCustomizationService.fetchWorkflowStatesAndAutoSkip({
            tenantId: selectedULB.code,
            businessServiceOption: selectedBusinessService,
          });

        if (fetchRequestIdRef.current !== reqId) return;
        setStateRows(rows);
        setSearchedContext({
          tenantId: selectedULB.code,
          businessService: businessServiceUuid || selectedBusinessService.code,
          businessServiceCode: selectedBusinessService.code,
          module: resolvedModule,
        });
      } catch (err) {
        if (fetchRequestIdRef.current !== reqId) return;
        setStateRows([]);
        setSearchedContext(null);
        setToast({
          error: true,
          label: err?.message || "Failed to fetch workflow states.",
        });
      } finally {
        if (fetchRequestIdRef.current === reqId) {
          setIsLoadingStates(false);
        }
      }
    },
    [selectedULB, selectedBusinessService]
  );

  const handleToggleAutoSkip = useCallback(
    async (row) => {
      if (!searchedContext?.tenantId || !searchedContext?.businessService || !row?.state) return;
      if (savingStatesRef.current[row.state]) return;

      const nextActive = !row.isAutoSkipActive;
      setSavingStates((prev) => ({ ...prev, [row.state]: true }));

      try {
        const { savedRecord } = await WorkflowCustomizationService.toggleAutoSkipState({
          tenantId: searchedContext.tenantId,
          businessService: searchedContext.businessService,
          businessServiceCode: searchedContext.businessServiceCode,
          module: searchedContext.module,
          stateRow: row,
          nextActive,
        });

        setStateRows((prevRows) =>
          prevRows.map((item) =>
            item.state === row.state
              ? {
                  ...item,
                  autoSkipRecord: savedRecord,
                  isAutoSkipActive: savedRecord?.isActive === true,
                  module: savedRecord?.module || item.module,
                }
              : item
          )
        );

        setToast({
          error: false,
          label: `Auto-skip ${nextActive ? "enabled" : "disabled"} for ${row.state}.`,
        });
      } catch (err) {
        setToast({
          error: true,
          label: err?.message || `Failed to update auto-skip for ${row.state}.`,
        });
      } finally {
        setSavingStates((prev) => {
          const next = { ...prev };
          delete next[row.state];
          return next;
        });
      }
    },
    [searchedContext]
  );

  // Keep a stable ref so `columns` never recreates mid-toggle and never remounts ToggleSwitch
  const handleToggleRef = useRef(handleToggleAutoSkip);
  handleToggleRef.current = handleToggleAutoSkip;

  const handleClear = useCallback(() => {
    fetchRequestIdRef.current += 1;
    if (isStateUser) {
      setSelectedULB(null);
    }
    setSelectedBusinessService(null);
    setSearchedContext(null);
    setHasSearched(false);
    setStateRows([]);
    setIsLoadingStates(false);
  }, [isStateUser]);

  const filterWorkflowRow = useCallback((row, q) => {
    return (
      String(row.state || "").toLowerCase().includes(q) ||
      String(row.wfAppStatus || row.applicationStatus || "").toLowerCase().includes(q)
    );
  }, []);

  const tableRows = useMemo(
    () =>
      stateRows.map(({ applicationStatus, ...rest }) => ({
        ...rest,
        // Avoid exposing `applicationStatus` on row.original so shared Table.js does not tint whole <tr> rows.
        wfAppStatus: applicationStatus,
        isSaving: Boolean(savingStates[rest.state]),
      })),
    [stateRows, savingStates]
  );

  const columns = useMemo(
    () => [
      {
        Header: t("WF_CUSTOMIZATION_STATE") !== "WF_CUSTOMIZATION_STATE" ? t("WF_CUSTOMIZATION_STATE") : "State",
        accessor: "state",
        disableSortBy: true,
        Cell: ({ value }) => <span style={{ fontWeight: 600, color: "#0b0c0c" }}>{value}</span>,
      },
      {
        Header: (
          <span>
            {t("WF_CUSTOMIZATION_APPLICATION_STATUS") !== "WF_CUSTOMIZATION_APPLICATION_STATUS"
              ? t("WF_CUSTOMIZATION_APPLICATION_STATUS")
              : "Application Status"}
          </span>
        ),
        accessor: "wfAppStatus",
        id: "wfAppState",
        disableSortBy: true,
      },
      {
        Header: (
          <span>
            {t("WF_CUSTOMIZATION_AUTO_SKIP_STATUS") !== "WF_CUSTOMIZATION_AUTO_SKIP_STATUS"
              ? t("WF_CUSTOMIZATION_AUTO_SKIP_STATUS")
              : "Status"}
          </span>
        ),
        accessor: "isAutoSkipActive",
        id: "wfSkipFlag",
        disableSortBy: true,
        Cell: ({ value }) => (
          <span
            style={{
              display: "inline-block",
              padding: "3px 10px",
              borderRadius: "12px",
              backgroundColor: value ? "#e8f5e9" : "#f1f5f9",
              color: value ? "#2e7d32" : "#475569",
              fontWeight: 700,
              fontSize: "0.85rem",
            }}
          >
            {value ? "Auto-Skip Enabled" : "Normal"}
          </span>
        ),
      },
      {
        Header:
          t("WF_CUSTOMIZATION_AUTO_SKIP_ACTION") !== "WF_CUSTOMIZATION_AUTO_SKIP_ACTION"
            ? t("WF_CUSTOMIZATION_AUTO_SKIP_ACTION")
            : "Auto-Skip",
        accessor: "uuid",
        id: "autoSkipToggle",
        disableSortBy: true,
        Cell: ({ row }) => {
          const item = row.original;
          return (
            <div className={`wf-toggle-wrap${item.isSaving ? " wf-toggle-wrap--saving" : ""}`}>
              <ToggleSwitch
                name={`auto-skip-toggle-${item.state}`}
                value={Boolean(item.isAutoSkipActive)}
                onChange={() => {
                  if (!item.isSaving) handleToggleRef.current(item);
                }}
              />
            </div>
          );
        },
      },
    ],
    [t]
  );

  const isSelectionComplete = Boolean(selectedULB?.code && selectedBusinessService?.code);

  return (
    <div
      className="ground-container"
      style={{
        padding: "1rem 1.5rem",
        maxWidth: "100%",
        boxSizing: "border-box",
        overflowX: "hidden",
      }}
    >
      <style>{`
        .ground-container .employeeCard,
        .ground-container .card,
        .employeeCard-override {
          margin-left: 0 !important;
          margin-right: 0 !important;
          width: 100% !important;
          max-width: 100% !important;
          box-sizing: border-box !important;
        }
        .wf-filter-bar .employee-select-wrap {
          margin-bottom: 0 !important;
        }
        .wf-toggle-wrap {
          position: relative;
          display: inline-flex;
          align-items: center;
          width: 44px;
          height: 24px;
          vertical-align: middle;
        }
        .wf-toggle-wrap--saving {
          opacity: 0.55;
          pointer-events: none;
          cursor: wait;
        }
        .wf-toggle-wrap .react-switch-checkbox {
          position: absolute;
          opacity: 0;
          width: 0;
          height: 0;
          margin: 0;
        }
        .wf-toggle-wrap .react-switch-label {
          box-sizing: border-box !important;
          margin: 0;
          width: 44px !important;
          height: 24px !important;
          border-radius: 999px;
          border: 1px solid #cbd5e1 !important;
          background: #cbd5e1 !important;
          transition: background-color 0.2s ease, border-color 0.2s ease;
        }
        .wf-toggle-wrap .react-switch-checkbox:checked + .react-switch-label {
          background: #2e7d32 !important;
          border-color: #2e7d32 !important;
        }
        .wf-toggle-wrap .react-switch-label .react-switch-button {
          width: 18px !important;
          height: 18px !important;
          top: 2px !important;
          left: 2px !important;
          transform: translateX(0);
          background: #ffffff !important;
          box-shadow: 0 1px 3px rgba(0, 0, 0, 0.25);
          transition: transform 0.2s ease !important;
        }
        .wf-toggle-wrap .react-switch-checkbox:checked + .react-switch-label .react-switch-button {
          left: 2px !important;
          transform: translateX(20px) !important;
          background: #ffffff !important;
        }
      `}</style>

      <Header>
        {t("TA_WORKFLOW_CUSTOMIZATION") !== "TA_WORKFLOW_CUSTOMIZATION"
          ? t("TA_WORKFLOW_CUSTOMIZATION")
          : "Workflow Customization"}
      </Header>

      {/* Filter Card matching JurisdictionFilter */}
      <Card
        className="jurisdiction-filter-card employeeCard-override"
        style={{
          marginBottom: "1.5rem",
          marginLeft: 0,
          marginRight: 0,
          width: "100%",
          maxWidth: "100%",
          boxSizing: "border-box",
        }}
      >
        <form onSubmit={handleSearch}>
          <div
            className="wf-filter-bar"
            style={{
              display: "flex",
              alignItems: "flex-end",
              flexWrap: "wrap",
              gap: "1rem",
            }}
          >
            <div style={{ flex: "1 1 240px", minWidth: "220px", maxWidth: "340px" }}>
              <CardLabel>
                {t("HR_ULB_LABEL") !== "HR_ULB_LABEL" ? t("HR_ULB_LABEL") : "ULB"}{" "}
                <span style={{ color: "red" }}>*</span>
              </CardLabel>
              <Dropdown
                t={t}
                option={ulbOptions}
                selected={selectedULB}
                select={handleUlbSelect}
                optionKey="name"
                disable={!isStateUser || tenantsLoading}
                placeholder={
                  tenantsLoading
                    ? "Loading ULBs..."
                    : t("ES_SELECT_ULB") !== "ES_SELECT_ULB"
                    ? t("ES_SELECT_ULB")
                    : "Select ULB"
                }
              />
            </div>

            <div style={{ flex: "1 1 240px", minWidth: "220px", maxWidth: "340px" }}>
              <CardLabel>
                {t("WF_CUSTOMIZATION_BUSINESS_SERVICE") !== "WF_CUSTOMIZATION_BUSINESS_SERVICE"
                  ? t("WF_CUSTOMIZATION_BUSINESS_SERVICE")
                  : "Business Service"}{" "}
                <span style={{ color: "red" }}>*</span>
              </CardLabel>
              <Dropdown
                t={t}
                option={businessServiceOptions}
                selected={selectedBusinessService}
                select={setSelectedBusinessService}
                optionKey="name"
                disable={!selectedULB || mdmsLoading}
                placeholder={
                  !selectedULB
                    ? "Select ULB first"
                    : mdmsLoading
                    ? "Loading Business Services..."
                    : t("WF_CUSTOMIZATION_SELECT_SERVICE") !== "WF_CUSTOMIZATION_SELECT_SERVICE"
                    ? t("WF_CUSTOMIZATION_SELECT_SERVICE")
                    : "Select Business Service"
                }
              />
            </div>

            <div
              style={{
                marginLeft: "auto",
                display: "flex",
                justifyContent: "flex-end",
                alignItems: "center",
                flexWrap: "wrap",
                gap: "1rem",
                flexShrink: 0,
              }}
            >
              <button
                type="button"
                className="secondary-action"
                style={{
                  padding: "8px 24px",
                  cursor: "pointer",
                  borderRadius: "4px",
                  border: "1px solid #c84c0e",
                  background: "#fff",
                  color: "#c84c0e",
                  fontWeight: 600,
                }}
                onClick={handleClear}
              >
                {t("ES_COMMON_CLEAR") !== "ES_COMMON_CLEAR" ? t("ES_COMMON_CLEAR") : "Clear"}
              </button>
              <SubmitBar
                label={
                  isLoadingStates
                    ? t("ES_SEARCHING") !== "ES_SEARCHING"
                      ? t("ES_SEARCHING")
                      : "Searching..."
                    : t("ES_COMMON_SEARCH") !== "ES_COMMON_SEARCH"
                    ? t("ES_COMMON_SEARCH")
                    : "Search"
                }
                disabled={isLoadingStates || !isSelectionComplete}
                submit={true}
              />
            </div>
          </div>
        </form>
      </Card>

      {/* Reusing JurisdictionTable from Transfer & Appointment (renders TableSkeleton when isLoading) */}
      <JurisdictionTable
        customRows={tableRows}
        customColumns={columns}
        hasSearched={hasSearched}
        isLoading={isLoadingStates}
        searchPlaceholder="Search by State or Application Status..."
        noSearchMessage="Select a ULB and Business Service and click Search to view workflow states."
        emptyMessage="No workflow states found for the selected ULB and Business Service."
        filterRow={filterWorkflowRow}
      />

      {toast && (
        <Toast
          error={toast.error}
          label={toast.label}
          isDleteBtn={true}
          onClose={() => setToast(null)}
        />
      )}
    </div>
  );
};

export default WorkflowCustomization;
