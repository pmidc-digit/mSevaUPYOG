import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { Dropdown, RemoveableTag, SearchIcon } from "@mseva/digit-ui-react-components";
import { InboxWrapper } from "../../../../templates/Inbox/components";
import { Link } from "react-router-dom";

const getRoleDisplayName = (role, t) => {
  if (!role) return "N/A";
  if (role.labelKey) {
    const translated = t(role.labelKey);
    if (translated !== role.labelKey) return translated;
  }
  if (role.code) {
    const normalizedCode = role.code.replace(/\s+/g, "_").toUpperCase();
    const translationKey = `ACCESSCONTROL_ROLES_ROLES_${normalizedCode}`;
    const translated = t(translationKey);
    if (translated !== translationKey) return translated;
  }
  return role.name || role.code || "N/A";
};

const DesktopInbox = ({ tableConfig, filterComponent, ...props }) => {
  const { t } = useTranslation();
  const storedTenantIds = useMemo(() => Digit.SessionStorage.get("HRMS_TENANTS"), []);
  const { data: tenantsData } = Digit.Hooks.useTenants();
  const currentUlB = Digit.ULBService.getCurrentTenantId();
  const isStateLevelTenant = currentUlB === "pb.punjab";
  const cityChange = Digit.SessionStorage.get("Employee.tenantId");

  const statusOptions = useMemo(
    () => [
      { code: true, name: t("HR_ACTIVATE_HEAD") || "Active" },
      { code: false, name: t("HR_DEACTIVATE_HEAD") || "Inactive" },
    ],
    [t]
  );

  const mappedTenantOptions = useMemo(() => {
    const list = tenantsData && tenantsData.length > 0 ? tenantsData : storedTenantIds || [];
    return [...list]
      .sort((x, y) => x?.name?.localeCompare(y?.name))
      .map((city) => ({
        ...city,
        i18text: Digit.Utils.locale.getCityLocale(city.code) || city.name || city.code,
      }));
  }, [tenantsData, storedTenantIds]);

  const [selectedTenant, setSelectedTenant] = useState(() => {
    const initialCode = props?.searchParams?.tenantId || currentUlB;
    return { code: initialCode, i18text: Digit.Utils.locale.getCityLocale(initialCode) || initialCode };
  });

  const prevSearchTenantRef = useRef(props?.searchParams?.tenantId);

  useEffect(() => {
    if (!mappedTenantOptions.length) return;
    const searchTenantChanged = props?.searchParams?.tenantId !== prevSearchTenantRef.current;
    prevSearchTenantRef.current = props?.searchParams?.tenantId;

    if (selectedTenant?.i18text && !searchTenantChanged) return;

    const targetCode = props?.searchParams?.tenantId || cityChange || currentUlB;
    const matching = mappedTenantOptions.find((ele) => ele.code === targetCode);
    if (matching && (!selectedTenant?.i18text || matching.code !== selectedTenant?.code)) {
      setSelectedTenant(matching);
    }
  }, [mappedTenantOptions, cityChange, currentUlB, props?.searchParams?.tenantId, selectedTenant?.i18text, selectedTenant?.code]);

  const activeTenantCode = selectedTenant?.code || props?.searchParams?.tenantId || currentUlB;
  const { data: mdmsData } = Digit.Hooks.hrms.useHrmsMDMS(activeTenantCode, "egov-hrms", "HRMSRolesandDesignation");

  // Unified filter + search states
  const [department, setDepartment] = useState(null);
  const [selectedRolesList, setSelectedRolesList] = useState([]);
  const [employeeStatus, setEmployeeStatus] = useState(() => {
    if (props?.searchParams?.isActive === true) return statusOptions[0];
    if (props?.searchParams?.isActive === false) return statusOptions[1];
    return null;
  });
  const [nameInput, setNameInput] = useState(props?.searchParams?.names || "");
  const [phoneInput, setPhoneInput] = useState(props?.searchParams?.phone || "");
  const [codeInput, setCodeInput] = useState(props?.searchParams?.codes || "");
  const [designation, setDesignation] = useState(null);
  const [searchText, setSearchText] = useState("");
  const [quickSearchCache, setQuickSearchCache] = useState({ key: null, employees: null });
  const [isQuickSearchLoading, setIsQuickSearchLoading] = useState(false);

  const isQuickSearchActive = Boolean(searchText.trim());
  const quickSearchFilterKey = useMemo(
    () => JSON.stringify({ tenant: activeTenantCode, params: props.searchParams || {} }),
    [activeTenantCode, props.searchParams]
  );

  // Fetch all matching employees in batches so server-side max limit caps (e.g. 100/200) don't truncate results.
  const fetchAllMatchingEmployees = useCallback(
    async (isCancelled = () => false) => {
      const BATCH_LIMIT = 500;
      const MAX_RECORDS = 5000;
      const knownTotal = Number(props.totalRecords) > 0 ? Number(props.totalRecords) : null;
      const all = [];
      let offset = 0;
      let serverCap = null;

      while (!isCancelled() && all.length < MAX_RECORDS) {
        const response = await Digit.HRMSService.search(
          activeTenantCode,
          { limit: BATCH_LIMIT, offset },
          props.searchParams || {}
        );
        const batch = response?.Employees || [];
        if (batch.length === 0) break;

        all.push(...batch);
        offset += batch.length;

        if (knownTotal !== null && all.length >= knownTotal) break;
        if (serverCap === null && batch.length < BATCH_LIMIT && knownTotal === null) {
          // If backend returned fewer than BATCH_LIMIT without a known total, probe once more only if batch looks like a round server cap (e.g. 50, 100, 200, 250)
          if (batch.length % 50 === 0 && batch.length >= 50) {
            serverCap = batch.length;
            continue;
          }
          break;
        }
        if (serverCap !== null && batch.length < serverCap) break;
        if (knownTotal === null && serverCap === null && batch.length < BATCH_LIMIT) break;
      }

      return all;
    },
    [activeTenantCode, props.searchParams, props.totalRecords]
  );

  useEffect(() => {
    if (!isQuickSearchActive || quickSearchCache.key === quickSearchFilterKey) return;
    let cancelled = false;
    setIsQuickSearchLoading(true);
    fetchAllMatchingEmployees(() => cancelled)
      .then((allEmployees) => {
        if (!cancelled) {
          setQuickSearchCache({ key: quickSearchFilterKey, employees: allEmployees });
          setIsQuickSearchLoading(false);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setIsQuickSearchLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [isQuickSearchActive, quickSearchCache.key, quickSearchFilterKey, fetchAllMatchingEmployees]);

  const departmentOptions = useMemo(
    () => Digit.Utils.locale.convertToLocaleData(mdmsData?.MdmsRes?.["common-masters"]?.Department, "COMMON_MASTERS_DEPARTMENT") || [],
    [mdmsData]
  );

  const roleOptions = useMemo(
    () =>
      (mdmsData?.MdmsRes?.["ACCESSCONTROL-ROLES"]?.roles || []).map((role) => ({
        ...role,
        i18text: getRoleDisplayName(role, t),
        code: role.code,
      })),
    [mdmsData, t]
  );

  const designationOptions = useMemo(() => {
    const list = mdmsData?.MdmsRes?.["common-masters"]?.Designation;
    if (!list) return [];
    return list
      .filter((desig) => desig.active)
      .map((desig) => {
        const key = `COMMON_MASTERS_DESIGNATION_${desig.code}`;
        const translated = t(key);
        return {
          code: desig.code,
          name: desig.name,
          i18text: translated !== key ? translated : desig.name,
        };
      })
      .sort((a, b) => a.i18text.localeCompare(b.i18text));
  }, [mdmsData, t]);

  // Hydrate MDMS-backed dropdown selections (Department, Role, Designation) when returning to Inbox with saved searchParams.
  const hydratedMdmsRef = useRef({ dept: false, roles: false, desig: false });
  useEffect(() => {
    if (!hydratedMdmsRef.current.dept && props?.searchParams?.departments && departmentOptions.length > 0) {
      const match = departmentOptions.find((d) => d.code === props.searchParams.departments);
      if (match) setDepartment(match);
      hydratedMdmsRef.current.dept = true;
    }
    if (!hydratedMdmsRef.current.roles && props?.searchParams?.roles && roleOptions.length > 0) {
      const codes = String(props.searchParams.roles).split(",").filter(Boolean);
      const matches = roleOptions.filter((r) => codes.includes(r.code));
      if (matches.length > 0) setSelectedRolesList(matches);
      hydratedMdmsRef.current.roles = true;
    }
    if (!hydratedMdmsRef.current.desig && props?.searchParams?.designations && designationOptions.length > 0) {
      const match = designationOptions.find((d) => d.code === props.searchParams.designations);
      if (match) setDesignation(match);
      hydratedMdmsRef.current.desig = true;
    }
  }, [departmentOptions, roleOptions, designationOptions, props?.searchParams?.departments, props?.searchParams?.roles, props?.searchParams?.designations]);

  const roleDropdownSelected = useMemo(() => {
    if (selectedRolesList.length > 1) return { i18text: `${selectedRolesList.length} selected` };
    return selectedRolesList[0] || { i18text: " ", code: "" };
  }, [selectedRolesList]);

  const handleSelectTenant = (val) => {
    if (!isStateLevelTenant || !val) return;
    setSelectedTenant(val);
  };

  const handleSelectRole = (val) => {
    if (!val?.code) return;
    setSelectedRolesList((prev) => (prev.some((r) => r.code === val.code) ? prev : [...prev, val]));
  };

  const handleRemoveRole = (index) => {
    setSelectedRolesList((prev) => prev.filter((_, i) => i !== index));
  };

  const handleSearchSubmit = (e) => {
    if (e) e.preventDefault();
    const deleteKeys = [];
    const nextParams = {};

    if (!props.isSearch) {
      if (selectedTenant?.code) nextParams.tenantId = selectedTenant.code;
      else deleteKeys.push("tenantId");

      if (department?.code) nextParams.departments = department.code;
      else deleteKeys.push("departments");

      if (selectedRolesList.length > 0) nextParams.roles = selectedRolesList.map((r) => r.code).join(",");
      else deleteKeys.push("roles");

      if (employeeStatus !== null && employeeStatus !== undefined) nextParams.isActive = employeeStatus.code;
      else deleteKeys.push("isActive");
    }

    const trimmedName = String(nameInput || "").trim();
    const trimmedPhone = String(phoneInput || "").replace(/\D/g, "");
    const trimmedCode = String(codeInput || "").trim();

    if (trimmedName) nextParams.names = trimmedName;
    else deleteKeys.push("names");

    if (trimmedPhone) nextParams.phone = trimmedPhone;
    else deleteKeys.push("phone");

    if (trimmedCode) nextParams.codes = trimmedCode;
    else deleteKeys.push("codes");

    if (designation?.code) nextParams.designations = designation.code;
    else deleteKeys.push("designations");

    props.onSearch({ ...nextParams, delete: deleteKeys });
  };

  const handleClearAll = () => {
    setDepartment(null);
    setSelectedRolesList([]);
    setEmployeeStatus(null);
    setNameInput("");
    setPhoneInput("");
    setCodeInput("");
    setDesignation(null);
    setSearchText("");

    const resetCode = currentUlB;
    const resetTenant = mappedTenantOptions.find((ele) => ele.code === resetCode) || {
      code: resetCode,
      i18text: Digit.Utils.locale.getCityLocale(resetCode) || resetCode,
    };
    setSelectedTenant(resetTenant);

    const keysToDelete = Object.keys(props?.searchParams || {});
    props.onSearch({ delete: keysToDelete });
  };

  const employees = props?.data?.Employees;
  const sourceEmployees =
    isQuickSearchActive && quickSearchCache.key === quickSearchFilterKey && Array.isArray(quickSearchCache.employees)
      ? quickSearchCache.employees
      : employees;
  const getLatestAssignment = (emp) => [...(emp?.assignments || [])].sort((a, b) => new Date(a.fromDate) - new Date(b.fromDate))[0];
  // Match EmployeeDetails / EditForm: count only roles belonging to the employee's active jurisdictions.
  const getJurisdictionRoles = (emp) => {
    const roles = emp?.user?.roles;
    if (!Array.isArray(roles)) return null;
    const boundaries = new Set((emp?.jurisdictions || []).map((j) => j?.boundary).filter(Boolean));
    return boundaries.size > 0 ? roles.filter((role) => boundaries.has(role?.tenantId)) : roles;
  };

  const data = useMemo(() => {
    const query = searchText.trim().toLowerCase();
    if (!query || !sourceEmployees) return employees;

    const scored = [];
    for (const emp of sourceEmployees) {
      const assignment = getLatestAssignment(emp);
      const codeStr = String(emp?.code || "").toLowerCase();
      const nameStr = String(emp?.user?.name || "").toLowerCase();
      const phoneStr = String(emp?.user?.mobileNumber || "").toLowerCase();
      const desgStr = String(assignment?.designation ? t("COMMON_MASTERS_DESIGNATION_" + assignment.designation) : "").toLowerCase();
      const deptStr = String(assignment?.department ? t("COMMON_MASTERS_DEPARTMENT_" + assignment.department) : "").toLowerCase();
      const statusStr = String(t(emp?.isActive ? "ACTIVE" : "INACTIVE")).toLowerCase();
      const roleMatch = (getJurisdictionRoles(emp) || []).some((role) =>
        String(t(`ACCESSCONTROL_ROLES_ROLES_${role.code}`)).toLowerCase().includes(query)
      );

      let priority = -1;
      if (codeStr.includes(query) || nameStr.includes(query)) {
        priority = codeStr === query || nameStr === query ? 0 : 1;
      } else if (phoneStr.includes(query) || desgStr.includes(query) || deptStr.includes(query)) {
        priority = 2;
      } else if (statusStr.includes(query) || roleMatch) {
        priority = 3;
      }

      if (priority !== -1) {
        scored.push({ emp, priority });
      }
    }

    scored.sort((a, b) => a.priority - b.priority);
    return scored.map((item) => item.emp);
  }, [employees, sourceEmployees, searchText, t]);

  const GetCell = (value) => (
    <span className="cell-text">{value !== undefined && value !== null && String(value).trim() !== "" ? t(value) : "N/A"}</span>
  );
  const GetSlaCell = (value) =>
    value == "INACTIVE" ? <span className="sla-cell-error">{t(value) || ""}</span> : <span className="sla-cell-success">{t(value) || ""}</span>;

  const columns = useMemo(
    () => [
      {
        Header: t("HR_EMP_ID_LABEL"),
        disableSortBy: true,
        exportValue: (row) => row?.code || "N/A",
        Cell: ({ row }) =>
          row.original?.code ? (
            <span className="link">
              <Link to={`/digit-ui/employee/hrms/details/${row.original.tenantId}/${row.original.code}`}>{row.original.code}</Link>
            </span>
          ) : (
            GetCell(null)
          ),
      },
      {
        Header: t("HR_EMP_NAME_LABEL"),
        disableSortBy: true,
        exportValue: (row) => row?.user?.name || "N/A",
        Cell: ({ row }) => GetCell(row.original?.user?.name),
      },
      {
        Header: t("HR_ROLE_NO_LABEL"),
        disableSortBy: true,
        exportValue: (row) => {
          const roles = getJurisdictionRoles(row);
          return Array.isArray(roles) ? String(roles.length) : "N/A";
        },
        Cell: ({ row }) => {
          const roles = getJurisdictionRoles(row.original);
          if (!Array.isArray(roles)) return GetCell(null);
          return (
            <div className="tooltip">
              {" "}
              {GetCell(String(roles.length))}
              {roles.length > 0 && (
                <span className="tooltiptext whitespace-nowrap">
                  {roles.map((ele, index) => (
                    <span key={index}>
                      {`${index + 1}. ` + t(`ACCESSCONTROL_ROLES_ROLES_${ele.code}`)} <br />{" "}
                    </span>
                  ))}
                </span>
              )}
            </div>
          );
        },
      },
      {
        Header: t("HR_DESG_LABEL"),
        disableSortBy: true,
        exportValue: (row) => {
          const desig = [...(row?.assignments || [])].sort((a, b) => new Date(a.fromDate) - new Date(b.fromDate))[0]?.designation;
          return desig ? t(`COMMON_MASTERS_DESIGNATION_${desig}`) : "N/A";
        },
        Cell: ({ row }) => {
          const desig = [...(row.original?.assignments || [])].sort((a, b) => new Date(a.fromDate) - new Date(b.fromDate))[0]?.designation;
          return GetCell(desig ? `COMMON_MASTERS_DESIGNATION_${desig}` : null);
        },
      },
      {
        Header: t("HR_DEPT_LABEL"),
        disableSortBy: true,
        exportValue: (row) => {
          const dept = [...(row?.assignments || [])].sort((a, b) => new Date(a.fromDate) - new Date(b.fromDate))[0]?.department;
          return dept ? t(`COMMON_MASTERS_DEPARTMENT_${dept}`) : "N/A";
        },
        Cell: ({ row }) => {
          const dept = [...(row.original?.assignments || [])].sort((a, b) => new Date(a.fromDate) - new Date(b.fromDate))[0]?.department;
          return GetCell(dept ? `COMMON_MASTERS_DEPARTMENT_${dept}` : null);
        },
      },
      {
        Header: t("HR_STATUS_LABEL"),
        disableSortBy: true,
        exportValue: (row) => (row?.isActive === undefined || row?.isActive === null ? "N/A" : t(row.isActive ? "ACTIVE" : "INACTIVE")),
        Cell: ({ row }) =>
          row.original?.isActive === undefined || row.original?.isActive === null
            ? GetCell(null)
            : GetSlaCell(row.original.isActive ? "ACTIVE" : "INACTIVE"),
      },
    ],
    [t]
  );

  const fetchAllEmployeesForExport = useCallback(async () => {
    if (quickSearchCache.key === quickSearchFilterKey && Array.isArray(quickSearchCache.employees)) {
      return quickSearchCache.employees;
    }
    try {
      return await fetchAllMatchingEmployees();
    } catch (e) {
      return data || [];
    }
  }, [fetchAllMatchingEmployees, quickSearchCache, quickSearchFilterKey, data]);

  const tableData = data || [];

  const translateOrFallback = (key, fallback) => {
    const val = t(key);
    return val && val !== key ? val : fallback;
  };

  const tableProps = {
    key: isQuickSearchActive ? `quick-search-${props.pageSizeLimit}` : props.pageSizeLimit,
    data: tableData,
    columns,
    getCellProps: (cellInfo) => ({
      className: `p-5 text-base min-w-[150px] ${cellInfo.column.Header == t("HR_EMP_ID_LABEL") ? "max-w-[150px]" : ""}`,
    }),
    isPaginationRequired: true,
    manualPagination: !isQuickSearchActive,
    onPageSizeChange: props.onPageSizeChange,
    currentPage: isQuickSearchActive ? 0 : props.currentPage,
    onNextPage: props.onNextPage,
    onPrevPage: props.onPrevPage,
    pageSizeLimit: props.pageSizeLimit,
    onSort: props.onSort,
    disableSort: props.disableSort,
    sortParams: props.sortParams,
    totalRecords: isQuickSearchActive ? tableData.length : props.totalRecords,
    customTableWrapperClassName: "hrms-new-inbox-table-wrapper",
  };

  const topBar = (
    <form className="new-inbox-topbar pt-new-inbox-search digit-inbox-unified-card" onSubmit={handleSearchSubmit}>
      {!props.isSearch && (
        <div className="digit-inbox-unified-row digit-inbox-unified-row--filters">
          <div className="digit-inbox-unified-field">
            <label className="digit-inbox-unified-label">{t("HR_CITY_LABEL") || t("HR_ULB_LABEL")}</label>
            <Dropdown
              option={mappedTenantOptions}
              selected={selectedTenant}
              select={handleSelectTenant}
              optionKey="i18text"
              t={t}
              disable={!isStateLevelTenant}
            />
          </div>
          <div className="digit-inbox-unified-field">
            <label className="digit-inbox-unified-label">{t("HR_COMMON_TABLE_COL_DEPT")}</label>
            <Dropdown
              option={departmentOptions}
              selected={department}
              select={setDepartment}
              optionKey="i18text"
              t={t}
              placeholder={t("Select")}
            />
          </div>
          <div className="digit-inbox-unified-field">
            <label className="digit-inbox-unified-label">{t("HR_COMMON_TABLE_COL_ROLE")}</label>
            <Dropdown
              option={roleOptions}
              selected={roleDropdownSelected}
              select={handleSelectRole}
              optionKey="i18text"
              t={t}
              placeholder={t("Select")}
            />
          </div>
          <div className="digit-inbox-unified-field">
            <label className="digit-inbox-unified-label">{t("HR_EMP_STATUS_LABEL")}</label>
            <Dropdown
              option={statusOptions}
              selected={employeeStatus}
              select={setEmployeeStatus}
              optionKey="name"
              t={t}
              placeholder={t("Select")}
            />
          </div>
        </div>
      )}

      {!props.isSearch && selectedRolesList.length > 0 && (
        <div className="tag-container digit-inbox-tags-strip">
          {selectedRolesList.map((role, index) => (
            <RemoveableTag
              key={role.code || index}
              text={`${String(role.i18text || "").slice(0, 22)}${String(role.i18text || "").length > 22 ? " ..." : ""}`}
              onClick={() => handleRemoveRole(index)}
            />
          ))}
        </div>
      )}

      <div className="digit-inbox-unified-row digit-inbox-unified-row--search">
        <div className="digit-inbox-unified-field">
          <label className="digit-inbox-unified-label">{t("HR_NAME_LABEL")}</label>
          <input
            type="text"
            className="digit-inbox-unified-input"
            value={nameInput}
            onChange={(e) => setNameInput(e.target.value)}
            placeholder={translateOrFallback("HR_NAME_PLACEHOLDER", "Enter Employee Name")}
          />
        </div>
        <div className="digit-inbox-unified-field">
          <label className="digit-inbox-unified-label">{t("HR_MOB_NO_LABEL")}</label>
          <div className="digit-inbox-phone-wrap">
            <span className="digit-inbox-phone-prefix">+91</span>
            <input
              type="tel"
              inputMode="numeric"
              maxLength={10}
              className="digit-inbox-unified-input digit-inbox-phone-input"
              value={phoneInput}
              onChange={(e) => setPhoneInput(e.target.value.replace(/\D/g, ""))}
              placeholder={translateOrFallback("HR_PHONE_PLACEHOLDER", "Enter Mobile Number")}
            />
          </div>
        </div>
        <div className="digit-inbox-unified-field">
          <label className="digit-inbox-unified-label">{t("HR_EMPLOYEE_ID_LABEL")}</label>
          <input
            type="text"
            className="digit-inbox-unified-input"
            value={codeInput}
            onChange={(e) => setCodeInput(e.target.value)}
            placeholder={translateOrFallback("HR_EMPLOYEE_ID_PLACEHOLDER", "Enter Employee ID")}
          />
        </div>
        <div className="digit-inbox-unified-field">
          <label className="digit-inbox-unified-label">{t("HR_EMPLOYEE_DESG_LABEL")}</label>
          <Dropdown
            option={designationOptions}
            selected={designation}
            select={setDesignation}
            optionKey="i18text"
            t={t}
            placeholder={translateOrFallback("HR_SELECT_DESIGNATION", "Select Designation")}
          />
        </div>
        <div className="digit-inbox-unified-actions">
          <button type="submit" className="pt-new-inbox-search-button">
            {t("ES_COMMON_SEARCH")}
          </button>
          <button type="button" className="pt-new-inbox-clear-button" onClick={handleClearAll}>
            {t("HR_COMMON_CLEAR_SEARCH")}
          </button>
        </div>
      </div>
    </form>
  );

  const addEmployeeAction = (
    <Link to="/digit-ui/employee/hrms/create" className="digit-inbox-primary-action-btn">
      <svg width="15" height="15" viewBox="0 0 24 24" fill="none" aria-hidden="true">
        <path d="M12 5V19M5 12H19" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" />
      </svg>
      <span>{translateOrFallback("HR_ADD_EMPLOYEE", "Add Employee")}</span>
    </Link>
  );

  const tableSearchInput =
    employees?.length > 0 ? (
      <div className="new-inbox-search digit-inbox-quick-search">
        <SearchIcon />
        <input
          type="text"
          className="new-inbox-search-input"
          value={searchText}
          onChange={(e) => setSearchText(e.target.value)}
          placeholder={t("HR_SEARCH_TABLE_PLACEHOLDER") !== "HR_SEARCH_TABLE_PLACEHOLDER" ? t("HR_SEARCH_TABLE_PLACEHOLDER") : "Search employees..."}
        />
        {searchText && (
          <button
            type="button"
            onClick={() => setSearchText("")}
            aria-label="Clear search"
            style={{ border: "none", background: "transparent", cursor: "pointer", color: "#64748b", fontSize: "15px", lineHeight: 1 }}
          >
            &times;
          </button>
        )}
      </div>
    ) : null;

  return (
    <React.Fragment>
      <InboxWrapper
        title={!props.isSearch ? t("HR_HOME_SEARCH_RESULTS_HEADING") : t("ES_COMMON_SEARCH")}
        totalCount={searchText.trim() ? tableData.length : props.badgeCount ?? props.totalRecords ?? tableData.length ?? 0}
        headerAction={addEmployeeAction}
        isLoading={props.isLoading || (isQuickSearchActive && isQuickSearchLoading)}
        tableData={tableData}
        tableProps={tableProps}
        tableHeader="HR_HOME_SEARCH_RESULTS_HEADING"
        emptyMessage={t("COMMON_TABLE_NO_RECORD_FOUND").replace(/\\n/g, " ")}
        topBar={topBar}
        tableHeaderAction={tableSearchInput}
        fetchAllData={fetchAllEmployeesForExport}
        showExport={true}
        showTableOnEmpty={true}
        showSkeletonOnLoad={true}
        skeletonRows={Math.min(props.pageSizeLimit || 8, 10)}
      />
    </React.Fragment>
  );
};

export default DesktopInbox;
