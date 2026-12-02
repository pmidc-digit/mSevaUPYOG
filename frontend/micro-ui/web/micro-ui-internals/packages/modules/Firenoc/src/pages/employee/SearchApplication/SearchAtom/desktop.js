import React, { useCallback, useMemo, useState } from "react";
import { SearchIcon } from "@mseva/digit-ui-react-components";
import { Link } from "react-router-dom";
import { useFormContext } from "react-hook-form";
import { useTranslation } from "react-i18next";
import { InboxWrapper } from "../../../../../../templates/Inbox/components";

const DEFAULT_VISIBLE_COLUMNS = ["applicationNo", "fireNOCNumber", "fireNOCType", "applicantName", "date", "applicationStatus"];

const searchPageStyles = `
  /* ---------- Header "New Application" button ---------- */
  .fnoc-new-app-btn {
    gap: 6px;
    height: 40px !important;
    min-height: 40px !important;
    padding: 0 16px !important;
    white-space: nowrap;
  }
  .fnoc-new-app-btn svg { flex-shrink: 0; }

  /* ---------- Results table header actions ---------- */
  .fnoc-table-actions { display: flex; align-items: center; gap: 10px; }
  .fnoc-table-actions .new-inbox-search {
    display: flex !important;
    align-items: center !important;
    gap: 8px !important;
    box-sizing: border-box !important;
    min-width: 260px !important;
    height: 36px !important;
    padding: 0 12px !important;
    border: 1px solid #c6d4e5 !important;
    border-radius: 8px !important;
    background: #ffffff !important;
  }
  .fnoc-table-actions .new-inbox-search svg { flex-shrink: 0; position: static !important; margin: 0 !important; }
  .fnoc-table-actions .new-inbox-search-input {
    flex: 1 1 auto;
    min-width: 0;
    height: 32px;
    padding: 0 4px;
    margin: 0;
    border: none;
    outline: none;
    background: transparent;
    font-size: 0.85rem;
    color: #0b0c0c;
  }
  .fnoc-search-clear-x {
    border: none;
    background: transparent;
    cursor: pointer;
    color: #64748b;
    font-size: 16px;
    line-height: 1;
    padding: 0 2px;
  }
  .fnoc-icon-btn {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    height: 36px;
    padding: 0 12px;
    border: 1px solid #c6d4e5;
    border-radius: 8px;
    background: #fff;
    color: #334155;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    transition: all 0.15s ease;
  }
  .fnoc-icon-btn:hover,
  .fnoc-icon-btn.is-active { border-color: #2563eb; color: #2563eb; background: rgba(37, 99, 235, 0.06); }
  .fnoc-icon-btn:focus-visible { outline: 2px solid #2563eb; outline-offset: 2px; }

  .fnoc-columns { position: relative; }
  .fnoc-columns__backdrop { position: fixed; inset: 0; z-index: 999; }
  .fnoc-columns__menu {
    position: absolute;
    top: calc(100% + 6px);
    right: 0;
    z-index: 1000;
    min-width: 230px;
    padding: 10px;
    background: #fff;
    border: 1px solid #e2e8f0;
    border-radius: 12px;
    box-shadow: 0 12px 28px rgba(15, 23, 42, 0.12);
  }
  .fnoc-columns__title {
    padding: 2px 6px 8px;
    margin-bottom: 4px;
    border-bottom: 1px solid #eef2f7;
    font-size: 12px;
    font-weight: 700;
    color: #64748b;
    text-transform: uppercase;
    letter-spacing: 0.04em;
  }
  .fnoc-columns__item {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 7px 6px;
    border-radius: 6px;
    font-size: 14px;
    color: #1e293b;
    cursor: pointer;
    user-select: none;
  }
  .fnoc-columns__item:hover { background: #f8fafc; }
  .fnoc-columns__item.is-locked { color: #94a3b8; cursor: not-allowed; }
  .fnoc-columns__item input { accent-color: #2563eb; cursor: inherit; }

  /* ---------- Empty state ---------- */
  .fnoc-search-empty { padding: 28px 16px; text-align: center; }
  .fnoc-search-empty__icon {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 56px;
    height: 56px;
    margin-bottom: 12px;
    border-radius: 50%;
    background: rgba(37, 99, 235, 0.08);
    color: #2563eb;
  }
  .fnoc-search-empty__title { margin: 0; font-size: 16px; font-weight: 700; color: #0f172a; }
  .fnoc-search-empty__hint { margin: 6px 0 0; font-size: 14px; color: #64748b; }

  @media (max-width: 767px) {
    .fnoc-table-actions { width: 100%; flex-wrap: wrap; }
    .fnoc-table-actions .new-inbox-search { flex: 1; min-width: 0; }
  }
`;

const SearchApplicationDesktopView = ({ columns, SearchFormFieldsComponent, onSubmit, data, isLoading, Count }) => {
  const { handleSubmit, setValue, getValues } = useFormContext();
  if (getValues("offset") == undefined) setValue("offset", 0);
  if (getValues("limit") == undefined) setValue("limit", 10);

  const { t } = useTranslation();
  const tr = (key, fallback) => {
    const value = t(key);
    return value && value !== key ? value : fallback;
  };

  const [visibleColumnIds, setVisibleColumnIds] = useState(DEFAULT_VISIBLE_COLUMNS);
  const [isColumnMenuOpen, setIsColumnMenuOpen] = useState(false);
  const [localSearchTerm, setLocalSearchTerm] = useState("");

  const onSort = useCallback((args) => {
    if (args.length === 0) return;
    setValue("sortBy", args.id);
    setValue("sortOrder", args.desc ? "DESC" : "ASC");
  }, []);

  const allColumnsList = useMemo(
    () => [
      { id: "applicationNo", label: t("NOC_APPLICATION_NUMBER") },
      { id: "fireNOCNumber", label: tr("NOC_FIRENOC_NUMBER", "NOC No") },
      { id: "fireNOCType", label: tr("NOC_TYPE", "NOC Type") },
      { id: "applicantName", label: tr("NOC_APPLICANT_NAME", "Applicant Name") },
      { id: "date", label: t("TL_COMMON_TABLE_COL_APP_DATE") },
      { id: "applicationStatus", label: t("PT_COMMON_TABLE_COL_STATUS_LABEL") },
      { id: "tenantId", label: tr("NOC_TENANT_ID", "Tenant Id") },
    ],
    [t]
  );

  const toggleColumn = (id) => {
    if (id === "applicationNo") return;
    setVisibleColumnIds((prev) => (prev.includes(id) ? prev.filter((colId) => colId !== id) : [...prev, id]));
  };

  const visibleColumns = useMemo(() => columns.filter((col) => visibleColumnIds.includes(col.id)), [columns, visibleColumnIds]);

  // The search hook returns [{ display: "ES_COMMON_NO_DATA" }] when there are no results.
  const isEmptyResult = !data || data.length === 0 || !!data?.[0]?.display;
  const rows = useMemo(() => (isEmptyResult ? [] : data), [data, isEmptyResult]);

  const filteredRows = useMemo(() => {
    const term = localSearchTerm.trim().toLowerCase();
    if (!term) return rows;
    return rows.filter((row) => Object.values(row).some((val) => String(val ?? "").toLowerCase().includes(term)));
  }, [rows, localSearchTerm]);

  // Same structure as HRMS: the search form is passed to InboxWrapper as its `topBar` card.
  const topBar = (
    <form className="new-inbox-topbar pt-new-inbox-search fnoc-search-topbar" onSubmit={handleSubmit(onSubmit)}>
      <SearchFormFieldsComponent onSubmit={onSubmit} handleSubmit={handleSubmit} isMobileView={false} />
    </form>
  );

  const headerAction = (
    <Link to="/digit-ui/employee/firenoc/new-application" className="pt-new-inbox-search-button fnoc-new-app-btn">
      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" aria-hidden="true">
        <line x1="12" y1="5" x2="12" y2="19"></line>
        <line x1="5" y1="12" x2="19" y2="12"></line>
      </svg>
      {t("NOC_NEW_APPLICATION")}
    </Link>
  );

  const tableHeaderAction = rows.length > 0 && (
    <div className="fnoc-table-actions">
      <div className="new-inbox-search">
        <SearchIcon />
        <input
          type="text"
          className="new-inbox-search-input"
          value={localSearchTerm}
          onChange={(e) => setLocalSearchTerm(e.target.value)}
          placeholder={tr("NOC_SEARCH_TABLE_PLACEHOLDER", "Search in results...")}
          aria-label={tr("NOC_SEARCH_TABLE_PLACEHOLDER", "Search in results...")}
        />
        {localSearchTerm && (
          <button type="button" className="fnoc-search-clear-x" onClick={() => setLocalSearchTerm("")} aria-label="Clear search">
            &times;
          </button>
        )}
      </div>

      <div className="fnoc-columns">
        <button
          type="button"
          className={`fnoc-icon-btn ${isColumnMenuOpen ? "is-active" : ""}`}
          onClick={() => setIsColumnMenuOpen((open) => !open)}
          aria-expanded={isColumnMenuOpen}
          aria-haspopup="true"
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <rect x="3" y="3" width="18" height="18" rx="2" ry="2"></rect>
            <line x1="9" y1="3" x2="9" y2="21"></line>
            <line x1="15" y1="3" x2="15" y2="21"></line>
          </svg>
          {tr("SHOW_HIDE_COLUMNS", "Columns")}
        </button>

        {isColumnMenuOpen && (
          <React.Fragment>
            <div className="fnoc-columns__backdrop" onClick={() => setIsColumnMenuOpen(false)} />
            <div className="fnoc-columns__menu" role="menu">
              <div className="fnoc-columns__title">{tr("SELECT_COLUMNS", "Select columns")}</div>
              {allColumnsList.map((col) => {
                const locked = col.id === "applicationNo";
                return (
                  <label key={col.id} className={`fnoc-columns__item ${locked ? "is-locked" : ""}`}>
                    <input type="checkbox" disabled={locked} checked={visibleColumnIds.includes(col.id)} onChange={() => toggleColumn(col.id)} />
                    {col.label}
                  </label>
                );
              })}
            </div>
          </React.Fragment>
        )}
      </div>
    </div>
  );

  const emptyMessage = (
    <div className="fnoc-search-empty">
      <div className="fnoc-search-empty__icon" aria-hidden="true">
        <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <circle cx="11" cy="11" r="8"></circle>
          <line x1="21" y1="21" x2="16.65" y2="16.65"></line>
        </svg>
      </div>
      <p className="fnoc-search-empty__title">
        {localSearchTerm ? tr("NOC_SEARCH_NO_MATCH", "No results match your search") : t("ES_COMMON_NO_DATA").replace(/\\n/g, " ")}
      </p>
      <p className="fnoc-search-empty__hint">
        {localSearchTerm
          ? tr("NOC_SEARCH_NO_MATCH_HINT", "Try a different keyword or clear the search box.")
          : tr("NOC_SEARCH_EMPTY_HINT", "Try changing or clearing the filters above, then search again.")}
      </p>
    </div>
  );

  const tableProps = {
    t,
    translateStatus: false,
    data: filteredRows,
    columns: visibleColumns,
    getCellProps: (cellInfo) => ({
      style: {
        minWidth: cellInfo.column.id === "applicationNo" ? "220px" : "",
        padding: "16px 18px",
        fontSize: "14px",
      },
    }),
    isPaginationRequired: filteredRows.length > 0,
    manualPagination: false,
    pageSizeLimit: 10,
    onSort,
    disableSort: false,
    sortParams: [{ id: getValues("sortBy"), desc: getValues("sortOrder") === "DESC" }],
  };

  return (
    <div className="fnoc-search">
      <style>{searchPageStyles}</style>
      <InboxWrapper
        title={t("ACTION_TEST_SEARCH_NOC_APPLICATION")}
        totalCount={localSearchTerm ? filteredRows.length : Count || rows.length}
        headerAction={headerAction}
        topBar={topBar}
        isLoading={isLoading}
        tableData={filteredRows}
        tableProps={tableProps}
        tableHeader="SEARCH_RESULTS_FOR_NOC"
        tableHeaderAction={tableHeaderAction}
        emptyMessage={emptyMessage}
        showExport={true}
        showTableOnEmpty={localSearchTerm.length > 0}
        showSkeletonOnLoad={true}
        skeletonRows={8}
      />
    </div>
  );
};

export default SearchApplicationDesktopView;
