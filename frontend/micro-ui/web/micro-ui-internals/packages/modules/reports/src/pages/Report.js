import React, { useState, useRef, useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useParams } from "react-router-dom";
import { useQueryClient } from "react-query";
import { Toast } from "@mseva/digit-ui-react-components";
import EmailReportModal from "../components/EmailReportModal";
import { MAX_INLINE_DAYS, buildSearchParams, getDateRangeDays, getEmailEnabledReportCodes, isEmailEnabledReport, getMissingMandatoryFields, getReportEndpoint, getResultLabel } from "../util";

// Generic report page — same flow as the old rainmaker report module (report.js + searchForm.js):
//  1. POST /{report|report-v2}/{module}/metadata/_get   -> search form definition
//  2. POST /{report|report-v2}/{module}/count/_get      -> total rows for the search, on "Apply"
//  3. POST /{report|report-v2}/{module}/_get            -> one page of rows (limit / offset)
//     once a page is on screen the previous and next pages are prefetched into the react-query cache,
//     so moving one page either way renders at once from cache
// fromDate..toDate over MAX_INLINE_DAYS, for reports in the MDMS master report.EmailEnabledReports: no count / page calls; a popup asks for the email ID (the profile email
// or another one), then one _get with sendMail: true + emailId asks the service to email the report, and its
// message is shown instead of the table.
// If the count call fails (report service without the count API) the page falls back to loading all rows
// in one call and paging them in the browser, as before.
// Works for every report defined in the report service; nothing here is report specific
// except the two rules the old module also had (oldPGR date strings, PT ReceiptRegister_V2 7-day limit).

const getErrorMessage = (error, t) => {
  const apiError = error?.response?.data?.Errors?.[0];
  const msg = apiError?.message || apiError?.code;
  return msg ? t(msg) : t("Something went wrong or try again later");
};

const DEFAULT_PAGE_SIZE = 10;
// how long a fetched page is reused without asking the server again / kept in memory once unused
const PAGE_STALE_TIME = 5 * 60 * 1000;
const PAGE_CACHE_TIME = 10 * 60 * 1000;

// same key as useReportMeta.fetchReportData, so prefetched pages are found by the hook
const reportDataKey = (endpoint, moduleName, reportName, tenantId, searchParams, pagination) => [
  "reportMetaData",
  endpoint,
  moduleName,
  reportName,
  tenantId,
  searchParams,
  pagination,
];

// active codes of MDMS report.EmailEnabledReports, once loaded (in memory, for this browser session)
let emailEnabledReportsCache = null;

const Report = () => {
  const { endpoint: routeEndpoint, moduleName, reportName } = useParams();
  const endpoint = getReportEndpoint(routeEndpoint);
  const { t } = useTranslation();
  const tenantId = Digit.ULBService.getCurrentTenantId();
  const queryClient = useQueryClient();

  const [filter, setFilter] = useState(null);
  const [searchData, setSearchData] = useState({});
  const [resultLabel, setResultLabel] = useState("");
  const [toast, setToast] = useState(null);
  const [pageIndex, setPageIndex] = useState(0);
  const [pageSize, setPageSize] = useState(DEFAULT_PAGE_SIZE);
  // filter whose rows are on screen, so a page change dims the table instead of replacing it with a loader
  const [loadedFilterKey, setLoadedFilterKey] = useState(null);
  // large date range sent by email: null | { status: "sending" } | { status: "queued", message }
  const [emailExport, setEmailExport] = useState(null);
  // searchParams waiting for the user to choose the email ID in the popup
  const [pendingEmailSearch, setPendingEmailSearch] = useState(null);
  const profileEmail = Digit.UserService.getUser()?.info?.emailId || "";

  // reports with the "send by email" option: MDMS report.EmailEnabledReports (active entries), read when Search
  // is pressed. MdmsService.call is used directly: getMultipleTypesWithFilter keeps responses in localStorage and
  // would keep returning an old (empty) answer after the master is added. If MDMS fails, nothing is emailed.
  const loadEmailEnabledReports = async () => {
    if (emailEnabledReportsCache) return emailEnabledReportsCache;
    try {
      const res = await Digit.MDMSService.call(Digit.ULBService.getStateId(), {
        moduleDetails: [{ moduleName: "report", masterDetails: [{ name: "EmailEnabledReports" }] }],
      });
      const codes = getEmailEnabledReportCodes(res?.MdmsRes);
      if (codes.length) emailEnabledReportsCache = codes; // keep only a real answer for the rest of the session
      else console.warn("[reports] MDMS report.EmailEnabledReports is empty", res?.MdmsRes);
      return codes;
    } catch (err) {
      console.error("[reports] could not load MDMS report.EmailEnabledReports", err);
      return [];
    }
  };
  const lastFilter = useRef(null);

  const showError = (label) => setToast({ label, error: true });

  useEffect(() => {
    if (!toast) return;
    const timer = setTimeout(() => setToast(null), 5000);
    return () => clearTimeout(timer);
  }, [toast]);

  const { isLoading: SearchFormIsLoading, data: SearchFormUIData, isError: isMetaError, error: metaError } =
    Digit.Hooks.reports.useReportMeta.fetchMetaData(moduleName, reportName, tenantId, endpoint, {
      onError: (err) => showError(getErrorMessage(err, t)),
    });

  const filterKey = filter === null ? null : JSON.stringify(filter);

  const {
    data: totalCount,
    isError: isCountError,
    isFetching: isCountFetching,
    refetch: refetchCount,
  } = Digit.Hooks.reports.useReportMeta.fetchReportCount(moduleName, reportName, tenantId, filter, {
    enabled: filter !== null,
    retry: false,
    refetchOnWindowFocus: false,
  }, endpoint);

  // count API available -> ask the server for one page; otherwise load everything (old behaviour)
  const isServerPaginated = filter !== null && !isCountError;
  const pagination = isServerPaginated ? { limit: pageSize, offset: pageIndex * pageSize } : null;
  // the count of this search is known (undefined while the first count of a new search is loading)
  const isCountLoaded = filter !== null && typeof totalCount === "number";
  // count says 0 rows -> the main _get is not called at all
  const isZeroCount = isServerPaginated && isCountLoaded && totalCount === 0;

  const { isFetching: isLoadingReportsData, data: ReportsData } = Digit.Hooks.reports.useReportMeta.fetchReportData(
    moduleName,
    reportName,
    tenantId,
    filter,
    {
      // wait for the count: call _get only when it found rows, or when the count API failed (load-all fallback)
      enabled: filter !== null && (isCountError || (isCountLoaded && totalCount > 0)),
      keepPreviousData: true,
      refetchOnWindowFocus: false,
      staleTime: PAGE_STALE_TIME,
      cacheTime: PAGE_CACHE_TIME,
      onError: (err) => showError(getErrorMessage(err, t)),
    },
    endpoint,
    pagination
  );

  useEffect(() => {
    if (!isLoadingReportsData && ReportsData) setLoadedFilterKey(filterKey);
  }, [isLoadingReportsData, ReportsData, filterKey]);

  // large date ranges are not returned inline: the report service emails them and answers with a message
  const isEmailQueued = !!ReportsData?.emailQueued;
  useEffect(() => {
    if (isEmailQueued && ReportsData?.message) setToast({ label: ReportsData.message, error: false });
  }, [isEmailQueued, ReportsData]);

  // prefetch the neighbouring pages (previous + next) of the page on screen into the cache
  const lastPage = totalCount > 0 ? Math.ceil(totalCount / pageSize) - 1 : 0;
  useEffect(() => {
    // wait until the current page is in; never prefetch when the server answered by queuing an email
    // (every _get for that range would queue another one)
    if (!isServerPaginated || isZeroCount || isLoadingReportsData || isCountFetching || !ReportsData || isEmailQueued) return;
    [pageIndex - 1, pageIndex + 1]
      .filter((index) => index >= 0 && index <= lastPage)
      .forEach((index) => {
        const page = { limit: pageSize, offset: index * pageSize };
        queryClient.prefetchQuery(
          reportDataKey(endpoint, moduleName, reportName, tenantId, filter, page),
          () => Digit.ReportsService.fetchReportsData({ moduleName, reportName, tenantId, searchParams: filter, endpoint, pagination: page }),
          { staleTime: PAGE_STALE_TIME, cacheTime: PAGE_CACHE_TIME, retry: false }
        );
      });
  }, [isServerPaginated, isLoadingReportsData, isCountFetching, ReportsData, isEmailQueued, pageIndex, pageSize, lastPage, filterKey]);

  // all rows of the current search, for PDF / Excel downloads when only one page is loaded
  const fetchAllRows = async () => {
    if (!isServerPaginated) return ReportsData?.reportData || [];
    const res = await Digit.ReportsService.fetchReportsData({ moduleName, reportName, tenantId, searchParams: filter, endpoint });
    return res?.reportData || [];
  };

  const goToPage = (index) => setPageIndex(Math.max(0, index));
  const lastPageIndex = lastPage;
  const paginationProps = isServerPaginated
    ? {
        isServerPaginated: true,
        currentPage: pageIndex,
        pageSize,
        totalRecords: totalCount || 0,
        onNextPage: () => goToPage(Math.min(pageIndex + 1, lastPageIndex)),
        onPrevPage: () => goToPage(pageIndex - 1),
        onFirstPage: () => goToPage(0),
        onLastPage: () => goToPage(lastPageIndex),
        onPageSizeChange: (e) => {
          setPageSize(Number(e?.target?.value || e) || DEFAULT_PAGE_SIZE);
          setPageIndex(0);
        },
      }
    : { isServerPaginated: false };

  const SearchApplication = Digit.ComponentRegistryService.getComponent("ReportSearchApplication");

  const onSubmit = async (data) => {
    const searchFields = SearchFormUIData?.reportDetails?.searchParams || [];

    if (getMissingMandatoryFields(data, searchFields).length) {
      showError(t("COMMON_MANDATORY_MISSING_ERROR") !== "COMMON_MANDATORY_MISSING_ERROR" ? t("COMMON_MANDATORY_MISSING_ERROR") : "Please fill all mandatory fields to search");
      return;
    }

    const emailEnabledReports = await loadEmailEnabledReports();
    const isEmailReport = isEmailEnabledReport(reportName, emailEnabledReports);

    const { searchParams, error } = buildSearchParams({ formData: data, searchFields, moduleName, reportName, emailEnabledReports });
    if (error) {
      const fallback = {
        REPORT_SEARCHFORM_DATE_GREATER: "To date should be greater than or equal to From date",
        COMMON_MANDATORY_SEVEN_ERROR: "Date range should not be more than 7 days",
      };
      showError(t(error) !== error ? t(error) : fallback[error] || error);
      return;
    }

    setSearchData(data);
    setResultLabel(getResultLabel(data, t));

    // email-enabled report and more than MAX_INLINE_DAYS: don't load on screen (no count / search calls),
    // ask for the report by email. Other reports load on screen as usual.
    const rangeDays = getDateRangeDays(data);
    if (isEmailReport && rangeDays !== null && rangeDays > MAX_INLINE_DAYS) {
      if (emailExport?.status === "sending") return;
      setFilter(null);
      lastFilter.current = null;
      setPageIndex(0);
      setEmailExport(null);
      setPendingEmailSearch(searchParams);
      return;
    }
    setEmailExport(null);

    // Same filter again -> fetch again (old "Apply" always re-queried); a new search starts on page 1
    const key = JSON.stringify(searchParams);
    if (lastFilter.current === key && filter !== null) {
      // "Apply" again = fresh data: every cached page of this search becomes stale (the page on screen
      // refetches now, page 1 refetches when we go back to it, neighbours are prefetched again)
      queryClient.invalidateQueries(["reportMetaData", endpoint, moduleName, reportName, tenantId, filter]);
      refetchCount();
    }
    lastFilter.current = key;
    setPageIndex(0);
    setFilter(searchParams);
  };

  const requestReportEmail = async (searchParams, emailId) => {
    setEmailExport({ status: "sending" });
    try {
      const res = await Digit.ReportsService.fetchReportsData({ moduleName, reportName, tenantId, searchParams, endpoint, sendMail: true, emailId });
      if (!res?.emailQueued) {
        setEmailExport(null);
        showError(
          t("REPORTS_EMAIL_NOT_AVAILABLE") !== "REPORTS_EMAIL_NOT_AVAILABLE"
            ? t("REPORTS_EMAIL_NOT_AVAILABLE")
            : `Date range should not be more than ${MAX_INLINE_DAYS} days`
        );
        return;
      }
      const fallback = `The report is being generated and will be sent to ${emailId}.`;
      const message = res.message || (t("REPORTS_EMAIL_QUEUED") !== "REPORTS_EMAIL_QUEUED" ? t("REPORTS_EMAIL_QUEUED") : fallback);
      setEmailExport({ status: "queued", message });
      setToast({ label: message, error: false });
    } catch (err) {
      setEmailExport(null);
      showError(getErrorMessage(err, t));
    }
  };

  const onReset = () => {
    setEmailExport(null);
    setPendingEmailSearch(null);
    setFilter(null);
    lastFilter.current = null;
    setPageIndex(0);
    setResultLabel("");
  };

  // full loader for a new search; page changes keep the current rows on screen
  const isNewSearchLoading = filter !== null && (isLoadingReportsData || isCountFetching) && loadedFilterKey !== filterKey;
  // (with keepPreviousData, ReportsData may still hold the previous search's rows when the count is 0: never show them)
  const hasResult = filter !== null && !isNewSearchLoading && (isZeroCount || ReportsData);
  const noData = hasResult && (isZeroCount || isEmailQueued || !(ReportsData?.reportData?.length > 0));
  const noDataDisplay = !isZeroCount && isEmailQueued && ReportsData?.message ? ReportsData.message : "ES_COMMON_NO_DATA";

  return (
    <React.Fragment>
      <SearchApplication
        onSubmit={onSubmit}
        onReset={onReset}
        isLoading={SearchFormIsLoading}
        isMetaError={isMetaError}
        metaError={metaError}
        data={SearchFormUIData}
        tableData={
          emailExport?.status === "queued"
            ? { display: emailExport.message }
            : filter === null
            ? null
            : noData
            ? { display: noDataDisplay }
            : ReportsData
        }
        isTableDataLoading={isNewSearchLoading || emailExport?.status === "sending"}
        isPageLoading={filter !== null && isLoadingReportsData && !isNewSearchLoading}
        Count={isServerPaginated ? totalCount || 0 : ReportsData?.reportData?.length || 0}
        fetchAllRows={fetchAllRows}
        {...paginationProps}
        searchData={searchData}
        reportName={reportName}
        moduleName={moduleName}
        resultLabel={resultLabel}
        tenantId={tenantId}
      />
      {pendingEmailSearch ? (
        <EmailReportModal
          t={t}
          defaultEmail={profileEmail}
          maxInlineDays={MAX_INLINE_DAYS}
          onCancel={() => setPendingEmailSearch(null)}
          onConfirm={(emailId) => {
            const searchParams = pendingEmailSearch;
            setPendingEmailSearch(null);
            requestReportEmail(searchParams, emailId);
          }}
        />
      ) : null}
      {toast && (
        <Toast error={toast.error} label={toast.label} isDleteBtn={true} onClose={() => setToast(null)} style={{ zIndex: 10000 }} />
      )}
    </React.Fragment>
  );
};

export default Report;
