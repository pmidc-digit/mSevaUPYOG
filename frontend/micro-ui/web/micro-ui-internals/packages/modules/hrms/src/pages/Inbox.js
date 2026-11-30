import { Header, Loader } from "@mseva/digit-ui-react-components";
import React, { useCallback, useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import DesktopInbox from "../components/inbox/DesktopInbox";
import MobileInbox from "../components/inbox/MobileInbox";

const Inbox = ({ parentRoute, businessService = "HRMS", initialStates = {}, filterComponent, isInbox }) => {
  const tenantId = Digit.ULBService.getCurrentTenantId();

  const { t } = useTranslation();
  const [pageOffset, setPageOffset] = useState(initialStates.pageOffset || 0);
  const [pageSize, setPageSize] = useState(initialStates.pageSize || 10);
  const [sortParams, setSortParams] = useState(initialStates.sortParams || [{ id: "createdTime", desc: false }]);
  const inboxStorageKey = `HRMS_INBOX_SEARCH_PARAMS_${tenantId}`;
  const [searchParams, setSearchParams] = useState(() => {
    try {
      const saved = window.sessionStorage.getItem(inboxStorageKey);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (parsed && typeof parsed === "object") {
          return { isActive: true, ...parsed };
        }
      }
    } catch (e) {
      // Ignore storage read errors
    }
    return { isActive: true, ...(initialStates.searchParams || {}) };
  });

  useEffect(() => {
    try {
      window.sessionStorage.setItem(inboxStorageKey, JSON.stringify(searchParams || {}));
    } catch (e) {
      // Ignore storage write errors
    }
  }, [inboxStorageKey, searchParams]);
  const activeTenantId = searchParams?.tenantId || tenantId;
  const { data: countRes } = Digit.Hooks.hrms.useHRMSCount(activeTenantId);

  let isMobile = window.Digit.Utils.browser.isMobile();
  let paginationParams = isMobile
    ? { limit: 100, offset: pageOffset, sortOrder: sortParams?.[0]?.desc ? "DESC" : "ASC" }
    : { limit: pageSize, offset: pageOffset, sortOrder: sortParams?.[0]?.desc ? "DESC" : "ASC" };
  const isupdate = Digit.SessionStorage.get("isupdate");
  const { isLoading: hookLoading, isError, error, data, ...rest } = Digit.Hooks.hrms.useHRMSSearch(
    searchParams,
    activeTenantId,
    paginationParams,
    isupdate
  );

  // useEffect(() => {
  //   // setTotalReacords(res?.EmployeCount?.totalEmployee);
  // }, [res]);

  useEffect(() => {}, [hookLoading, rest]);

  useEffect(() => {
    setPageOffset(0);
  }, [searchParams]);

  const fetchNextPage = () => {
    setPageOffset((prevState) => prevState + pageSize);
  };

  const fetchPrevPage = () => {
    setPageOffset((prevState) => prevState - pageSize);
  };

  const handleFilterChange = (filterParam) => {
    let keys_to_delete = filterParam.delete;
    let _new = { ...searchParams, ...filterParam };
    if (keys_to_delete) keys_to_delete.forEach((key) => delete _new[key]);
    filterParam.delete;
    delete _new.delete;
    setSearchParams({ ..._new });
  };

  const handleSort = useCallback((args) => {
    if (args.length === 0) return;
    setSortParams(args);
  }, []);

  // const handlePageSizeChange = (e) => {
  //   setPageSize(Number(e.target.value));
  // };
  const handlePageSizeChange = (e) => {
  const newPageSize = Number(e.target.value);
  setPageSize(newPageSize);
  setPageOffset(0);  
};

  const getSearchFields = () => {
    return [
      {
        label: t("HR_NAME_LABEL"),
        name: "names",
        placeholder: t("HR_NAME_PLACEHOLDER") || "Enter Employee Name",
      },
      {
        label: t("HR_MOB_NO_LABEL"),
        name: "phone",
        maxlength: 10,
        pattern: "[6-9][0-9]{9}",
        title: t("ES_SEARCH_APPLICATION_MOBILE_INVALID"),
        componentInFront: "+91",
        placeholder: t("HR_PHONE_PLACEHOLDER") || "Enter Mobile Number",
      },
      {
        label: t("HR_EMPLOYEE_ID_LABEL"),
        name: "codes",
        placeholder: t("HR_EMPLOYEE_ID_PLACEHOLDER") || "Enter Employee ID",
      },
      {
        label: t("HR_EMPLOYEE_DESG_LABEL"),
        name: "designations",
        type: "dropdown",
      },
    ];
  };

  // Hybrid total count:
  // 1) When no extra filters (only optional isActive/tenantId) are active, use tenant-wide EmployeCount from useHRMSCount.
  // 2) When extra filters are active (or count API hasn't returned), derive exact total if the current slice < pageSize;
  //    otherwise leave totalRecords undefined so pagination can advance and display "<loaded>+" in the header badge.
  const hasExtraFilters = Object.keys(searchParams || {}).some(
    (key) => key !== "isActive" && key !== "tenantId" && searchParams[key] !== undefined && searchParams[key] !== "" && searchParams[key] !== null
  );
  const currentEmployees = data?.Employees;
  let totalRecords;
  let badgeCount;

  if (!hasExtraFilters && countRes?.EmployeCount) {
    const { totalEmployee, activeEmployee, inactiveEmployee } = countRes.EmployeCount;
    if (searchParams?.isActive === false) {
      totalRecords =
        inactiveEmployee !== undefined
          ? Number(inactiveEmployee)
          : Math.max(0, Number(totalEmployee || 0) - Number(activeEmployee || 0));
    } else if (searchParams?.isActive === true) {
      totalRecords = Number(activeEmployee || 0);
    } else {
      totalRecords = Number(totalEmployee || 0);
    }
    badgeCount = totalRecords;
  } else if (Array.isArray(currentEmployees)) {
    if (currentEmployees.length < pageSize) {
      totalRecords = pageOffset + currentEmployees.length;
      badgeCount = totalRecords;
    } else {
      totalRecords = undefined;
      badgeCount = `${pageOffset + currentEmployees.length}+`;
    }
  }

  // if (isLoading) {
  //   return <Loader />;
  // }

  if (data?.length !== null) {
    if (isMobile) {
      return (
        <MobileInbox
          businessService={businessService}
          data={data}
          isLoading={hookLoading}
          defaultSearchParams={initialStates.searchParams}
          isSearch={!isInbox}
          onFilterChange={handleFilterChange}
          searchFields={getSearchFields()}
          onSearch={handleFilterChange}
          onSort={handleSort}
          onNextPage={fetchNextPage}
          tableConfig={rest?.tableConfig}
          onPrevPage={fetchPrevPage}
          currentPage={Math.floor(pageOffset / pageSize)}
          pageSizeLimit={pageSize}
          disableSort={false}
          onPageSizeChange={handlePageSizeChange}
          parentRoute={parentRoute}
          searchParams={searchParams}
          sortParams={sortParams}
          totalRecords={totalRecords}
          linkPrefix={"/digit-ui/employee/hrms/details/"}
          filterComponent={filterComponent}
        />
        // <div></div>
      );
    } else {
      return (
        <div className="hrms-overflow--x-auto">
          <DesktopInbox
            businessService={businessService}
            data={data}
            isLoading={hookLoading}
            defaultSearchParams={initialStates.searchParams}
            isSearch={!isInbox}
            onFilterChange={handleFilterChange}
            searchFields={getSearchFields()}
            onSearch={handleFilterChange}
            onSort={handleSort}
            onNextPage={fetchNextPage}
            onPrevPage={fetchPrevPage}
            currentPage={Math.floor(pageOffset / pageSize)}
            pageSizeLimit={pageSize}
            disableSort={false}
            onPageSizeChange={handlePageSizeChange}
            parentRoute={parentRoute}
            searchParams={searchParams}
            sortParams={sortParams}
            totalRecords={totalRecords}
            badgeCount={badgeCount}
            filterComponent={filterComponent}
          />
        </div>
      );
    }
  }
};

export default Inbox;
