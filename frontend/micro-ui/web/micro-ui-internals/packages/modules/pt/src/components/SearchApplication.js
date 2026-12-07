import React, { useCallback, useMemo, useEffect } from "react";
import { useForm, Controller } from "react-hook-form";
import { TextInput, SubmitBar, CardLabelError, Table, Loader } from "@mseva/digit-ui-react-components";
import { Link } from "react-router-dom";
import MobileSearchApplication from "./MobileSearchApplication";

// Visual language shared with the employee property search page (pages/employee/Search.js)
const styles = {
  headerRow: { display: "flex", alignItems: "center", justifyContent: "space-between", flexWrap: "wrap", gap: "16px", marginBottom: "16px" },
  titleBlock: { margin: "1rem 1rem 0 1rem" },
  title: { margin: 0, fontSize: "24px", fontWeight: 700, color: "#0b0c0c", lineHeight: 1.3 },
  headerLinks: { display: "flex", flexWrap: "wrap", justifyContent: "flex-end", gap: "12px", marginLeft: "auto" },
  card: {
    borderRadius: "12px",
    backgroundColor: "#ffffff",
    border: "1px solid #e0e3eb",
    boxShadow: "0 2px 8px rgba(15, 23, 42, 0.06)",
    boxSizing: "border-box",
    width: "100%",
    minWidth: 0,
  },
  formBody: { padding: "20px 24px 8px 24px" },
  sectionTitle: { margin: 0, fontSize: "18px", fontWeight: 600, color: "#0b0c0c" },
  sectionHelp: { margin: "4px 0 20px 0", fontSize: "14px", color: "#505A5F" },
  grid: { display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))", gap: "4px 24px" },
  label: { display: "block", marginBottom: "6px", fontSize: "14px", fontWeight: 600, color: "#0b0c0c" },
  actions: {
    display: "flex",
    justifyContent: "flex-end",
    alignItems: "center",
    gap: "12px",
    padding: "16px 24px",
    borderTop: "1px solid #eef0f4",
    backgroundColor: "#fafbfc",
    borderRadius: "0 0 12px 12px",
  },
  secondaryButton: {
    height: "40px",
    padding: "0 20px",
    borderRadius: "8px",
    border: "1px solid #d6d5d4",
    backgroundColor: "#ffffff",
    color: "#0b0c0c",
    fontSize: "16px",
    fontWeight: 500,
    cursor: "pointer",
  },
  results: { marginTop: "20px", overflow: "hidden" },
  resultsHeader: {
    display: "flex",
    alignItems: "center",
    justifyContent: "space-between",
    gap: "12px",
    padding: "16px 24px",
    borderBottom: "1px solid #eef0f4",
  },
  countBadge: { padding: "2px 10px", borderRadius: "999px", backgroundColor: "#f1f3f6", color: "#505A5F", fontSize: "13px", fontWeight: 600 },
  tableWrap: { overflowX: "auto" },
  emptyState: { padding: "48px 24px", textAlign: "center", color: "#505A5F" },
  emptyIcon: {
    width: "56px",
    height: "56px",
    margin: "0 auto 12px auto",
    borderRadius: "50%",
    backgroundColor: "#f1f3f6",
    display: "flex",
    alignItems: "center",
    justifyContent: "center",
  },
  loaderWrap: { padding: "32px 0" },
  // Mirrors .employee .pt-new-inbox-application-button for citizen pages, where that rule doesn't apply
  citizenPrimaryButton: {
    display: "inline-flex",
    alignItems: "center",
    justifyContent: "center",
    minHeight: "42px",
    padding: "9px 13px",
    borderRadius: "8px",
    fontSize: "0.84rem",
    fontWeight: 700,
    textDecoration: "none",
    border: "1px solid var(--mseva-green-800, #216f17)",
    background: "var(--mseva-green-800, #216f17)",
    color: "#ffffff",
  },
};

const STATUS_PILL = {
  ACTIVE: { backgroundColor: "#e8f5e9", color: "#1b5e20" },
  INWORKFLOW: { backgroundColor: "#fff4e5", color: "#8a5300" },
  INACTIVE: { backgroundColor: "#fdecea", color: "#b71c1c" },
};
const pillBase = { display: "inline-block", padding: "4px 10px", borderRadius: "999px", fontSize: "13px", fontWeight: 600, whiteSpace: "nowrap" };

const SearchIcon = () => (
  <svg width="26" height="26" viewBox="0 0 24 24" fill="#9aa1a9" aria-hidden="true">
    <path d="M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z" />
  </svg>
);

const DEFAULT_FORM = {
  acknowledgementIds: "",
  propertyIds: "",
  mobileNumber: "",
  offset: 0,
  limit: 10,
  sortBy: "commencementDate",
  sortOrder: "DESC",
};

const PTSearchApplication = ({ tenantId, isLoading, t, onSubmit, data, count, setShowToast }) => {
  const isMobile = window.Digit.Utils.browser.isMobile();
  const isCitizen = window.location.pathname.includes("/citizen");
  const { register, control, handleSubmit, setValue, getValues, reset, formState } = useForm({
    defaultValues: {
      offset: 0,
      limit: !isMobile && 10,
      sortBy: "commencementDate",
      sortOrder: "DESC",
    },
  });
  useEffect(() => {
    register("offset", 0);
    register("limit", 10);
    register("sortBy", "commencementDate");
    register("sortOrder", "DESC");
  }, [register]);

  const getaddress = (address) => {
    let newaddr = `${address?.doorNo ? `${address?.doorNo}, ` : ""} ${address?.street ? `${address?.street}, ` : ""}${
      address?.landmark ? `${address?.landmark}, ` : ""
    }${t(address?.locality?.code)}, ${t(address?.city)},${t(address?.pincode) ? `${address.pincode}` : " "}`;
    return newaddr;
  };
  const GetCell = (value) => <span className="cell-text">{value}</span>;
  const StatusPill = (status) => (
    <span style={{ ...pillBase, ...(STATUS_PILL[status] || { backgroundColor: "#f1f3f6", color: "#505A5F" }) }}>
      {t((status && `WF_PT_${status}`) || "NA")}
    </span>
  );
  const getOwnerNames = (owners = []) => {
    const sorted = owners?.[0]?.additionalDetails?.ownerSequence
      ? [...owners].sort((a, b) => a.additionalDetails.ownerSequence - b.additionalDetails.ownerSequence)
      : owners;
    return sorted.map((o) => o.name).join(", ");
  };

  const columns = useMemo(
    () => [
      {
        Header: t("PT_SEARCHPROPERTY_TABEL_PID"),
        disableSortBy: true,
        accessor: "propertyId",
        Cell: ({ row }) => (
          <span className="link">
            <Link
              to={
                isCitizen
                  ? `/digit-ui/citizen/pt/property/my-property/${row.original["propertyId"]}`
                  : `/digit-ui/employee/pt/property-details/${row.original["propertyId"]}`
              }
            >
              {row.original["propertyId"]}
            </Link>
          </span>
        ),
      },
      {
        Header: t("PT_APPLICATION_NO_LABEL"),
        accessor: "acknowldgementNumber",
        disableSortBy: true,
        Cell: ({ row }) => (
          <span className="link">
            <Link
              to={
                isCitizen
                  ? `/digit-ui/citizen/pt/property/application/${row.original["acknowldgementNumber"]}/${row.original["tenantId"]}`
                  : `/digit-ui/employee/pt/applicationsearch/application-details/${row.original["propertyId"]}`
              }
            >
              {row.original["acknowldgementNumber"]}
            </Link>
          </span>
        ),
      },
      {
        Header: t("PT_SEARCHPROPERTY_TABEL_APPLICATIONTYPE"),
        disableSortBy: true,
        accessor: (row) => GetCell(row.creationReason || ""),
      },
      {
        Header: t("PT_COMMON_TABLE_COL_OWNER_NAME"),
        accessor: (row) => GetCell(getOwnerNames(row.owners) || ""),
        disableSortBy: true,
      },
      {
        Header: t("ES_SEARCH_PROPERTY_STATUS"),
        accessor: (row) => StatusPill(row?.status),
        disableSortBy: true,
      },
      {
        Header: t("PT_ADDRESS_LABEL"),
        disableSortBy: true,
        accessor: (row) => GetCell(getaddress(row.address) || ""),
      },
    ],
    []
  );

  const onSort = useCallback((args) => {
    if (args.length === 0) return;
    setValue("sortBy", args.id);
    setValue("sortOrder", args.desc ? "DESC" : "ASC");
  }, []);

  function onPageSizeChange(e) {
    setValue("limit", Number(e.target.value));
    handleSubmit(onSubmit)();
  }

  function nextPage() {
    setValue("offset", getValues("offset") + getValues("limit"));
    handleSubmit(onSubmit)();
  }
  function previousPage() {
    setValue("offset", getValues("offset") - getValues("limit"));
    handleSubmit(onSubmit)();
  }

  const clearAll = () => {
    reset(DEFAULT_FORM);
    setShowToast(null);
  };

  const hasResults = !isLoading && Array.isArray(data) && data.length > 0;
  const isEmpty = !isLoading && data?.display;

  if (isMobile) {
    return (
      <MobileSearchApplication
        {...{ Controller, register, control, t, reset, previousPage, handleSubmit, tenantId, data, onSubmit, formState, setShowToast }}
      />
    );
  }

  return (
    <div>
      <div style={styles.headerRow}>
        <div style={styles.titleBlock}>
          <h1 style={styles.title}>{t("PT_SEARCH_PROP_APP")}</h1>
        </div>
        <div style={styles.headerLinks}>
          {isCitizen ? (
            // Citizens only get the registration button; the button classes are styled under .employee only, hence inline style
            <Link to="/digit-ui/citizen/pt/property/create-application" className="pt-new-inbox-application-button" style={styles.citizenPrimaryButton}>
              {t("ES_TITLE_NEW_REGISTRATION")}
            </Link>
          ) : (
            <React.Fragment>
              <Link to="/digit-ui/employee/pt/new-application" className="pt-new-inbox-application-button">
                {t("ES_TITLE_NEW_REGISTRATION")}
              </Link>
              <Link to="/digit-ui/employee/pt/search" className="pt-new-inbox-secondary-link">
                {t("PT_SEARCH_PROPERTY")}
              </Link>
            </React.Fragment>
          )}
        </div>
      </div>

      <form style={styles.card} onSubmit={handleSubmit(onSubmit)}>
        <div style={styles.formBody}>
          <h2 style={styles.sectionTitle}>{t("ES_COMMON_SEARCH")}</h2>
          <p style={styles.sectionHelp}>{t("Provide at least one parameter to search for an application")}</p>
          <div style={styles.grid}>
            <div>
              <label style={styles.label} htmlFor="pt-search-ack">
                {t("PT_APPLICATION_NO_LABEL")}
              </label>
              <TextInput id="pt-search-ack" name="acknowledgementIds" inputRef={register({})} placeholder={t("PT_APPLICATION_NO_LABEL")} />
            </div>
            <div>
              <label style={styles.label} htmlFor="pt-search-pid">
                {t("PT_SEARCHPROPERTY_TABEL_PID")}
              </label>
              <TextInput id="pt-search-pid" name="propertyIds" inputRef={register({})} placeholder={t("PT_SEARCHPROPERTY_TABEL_PID")} />
            </div>
            <div>
              <label style={styles.label} htmlFor="pt-search-mobile">
                {t("PT_OWNER_MOBILE_NO")}
              </label>
              <TextInput
                id="pt-search-mobile"
                name="mobileNumber"
                type="text"
                maxlength={10}
                placeholder={t("PT_OWNER_MOBILE_NO")}
                inputRef={register({
                  minLength: { value: 10, message: t("CORE_COMMON_MOBILE_ERROR") },
                  maxLength: { value: 10, message: t("CORE_COMMON_MOBILE_ERROR") },
                  pattern: { value: /[6789][0-9]{9}/, message: t("CORE_COMMON_MOBILE_ERROR") },
                })}
              />
              <CardLabelError>{formState?.errors?.["mobileNumber"]?.message}</CardLabelError>
            </div>
          </div>
        </div>
        <div style={styles.actions}>
          <button type="button" style={styles.secondaryButton} onClick={clearAll}>
            {t("ES_COMMON_CLEAR_ALL")}
          </button>
          <SubmitBar label={t("ES_COMMON_SEARCH")} submit />
        </div>
      </form>

      {isLoading && (
        <div style={styles.loaderWrap}>
          <Loader />
        </div>
      )}

      {isEmpty && (
        <div style={{ ...styles.card, ...styles.results }}>
          <div style={styles.emptyState}>
            <div style={styles.emptyIcon}>
              <SearchIcon />
            </div>
            {t(data.display)
              .split("\\n")
              .map((text, index) => (
                <p key={index} style={{ margin: "4px 0", fontSize: "16px" }}>
                  {text}
                </p>
              ))}
          </div>
        </div>
      )}

      {hasResults && (
        <div style={{ ...styles.card, ...styles.results }}>
          <div style={styles.resultsHeader}>
            <h2 style={styles.sectionTitle}>{t("CS_SEARCH_RESULTS")}</h2>
            <span style={styles.countBadge}>{count ?? data.length}</span>
          </div>
          <div style={styles.tableWrap}>
            <Table
              t={t}
              data={data}
              totalRecords={count}
              columns={columns}
              getCellProps={(cellInfo) => ({
                style: {
                  minWidth: cellInfo.column.Header === t("ES_INBOX_APPLICATION_NO") ? "240px" : "",
                  padding: "14px 18px",
                  fontSize: "15px",
                  verticalAlign: "middle",
                },
              })}
              onPageSizeChange={onPageSizeChange}
              currentPage={getValues("offset") / getValues("limit")}
              onNextPage={nextPage}
              onPrevPage={previousPage}
              pageSizeLimit={getValues("limit")}
              onSort={onSort}
              disableSort={false}
              sortParams={[{ id: getValues("sortBy"), desc: getValues("sortOrder") === "DESC" ? true : false }]}
            />
          </div>
        </div>
      )}
    </div>
  );
};

export default PTSearchApplication;
