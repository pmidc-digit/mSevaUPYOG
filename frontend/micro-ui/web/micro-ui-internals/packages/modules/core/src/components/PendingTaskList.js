import React, { useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { useTranslation } from "react-i18next";
import CryptoJS from "crypto-js";
import { Loader, Table } from "@mseva/digit-ui-react-components";
import usePendingTasks, { PENDING_TASKS_LIMIT } from "../hooks/usePendingTasks";
import "./PendingTaskList.scss";

// The OBPS and NOC detail pages decrypt the id in their URL with this same key (see encryptId in the obps module).
const encryptId = (id) => {
  const key = localStorage.getItem("token");
  if (!key) return null;
  return CryptoJS.AES.encrypt(id, key).toString().replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "");
};

const encryptedLink = (path) => ({ application_no, tenant_id }) => {
  const id = encryptId(application_no);
  return id && `/digit-ui/employee/${path}/${id}?tenantId=${tenant_id}`;
};

// Water and sewerage applications open in the older employee app, which is served outside /digit-ui
const waterSewerageLink = (service) => ({ application_no, tenant_id, application_status }) =>
  `/employee/wns/search-preview?applicationNumber=${application_no}&tenantId=${tenant_id}&history=true&service=${service}&applicationStatus=${application_status}`;

// Same base URL rule as the Quick Services cards
const getExternalHref = (path) => `${window?.globalConfigs?.getConfig?.("EXTERNAL_MODULE_BASE_URL") || window.location.origin}${path}`;

// Unlike the OBPS pages, the NOC page reads the tenant from the path
const nocLink = ({ application_no, tenant_id }) => {
  const id = encryptId(application_no);
  return id && `/digit-ui/employee/noc/inbox/application-overview/${id}/${tenant_id}`;
};

const bpaModule = { label: "Building Plan Approval", getLink: encryptedLink("obps/inbox/bpa") };

// Keyed by the module_name the pendency API returns. Without getLink the application number is shown as plain text:
// the PT page, for one, needs a property id, which the API does not return.
const MODULES = {
  "tl-services": { label: "Trade License", getLink: ({ application_no }) => `/digit-ui/employee/tl/application-details/${application_no}` },
  "bpa-service": bpaModule,
  "bpa-services": bpaModule,
  "clu-service": { label: "Change of Land Use", getLink: encryptedLink("obps/clu/application-overview") },
  "layout-service": { label: "Layout", getLink: encryptedLink("obps/layout/inbox/application-overview") },
  "noc-service": { label: "NOC", getLink: nocLink },
  fireNoc: {
    label: "Fire NOC",
    getLink: ({ application_no, tenant_id }) => `/digit-ui/employee/firenoc/inbox/application-overview/${application_no}?tenantId=${tenant_id}`,
  },
  "ws-services": { label: "Water", getLink: waterSewerageLink("WATER") },
  "sw-services": { label: "Sewerage", getLink: waterSewerageLink("SEWERAGE") },
  "swach-reform": {
    label: "Swachh Bharat",
    getLink: ({ application_no, tenant_id }) => `/digit-ui/employee/swach/complaint/details/${application_no}/${tenant_id}`,
  },
  "pet-service": {
    label: "Pet Registration",
    getLink: ({ application_no }) => `/digit-ui/employee/ptr/petservice/application-details/${application_no}`,
  },
  PT: { label: "Property Tax" },
};

// Many workflow states have no separators, e.g. CITIZENACTIONREQUIRED or PENDINGFORREASSIGNMENT.
const humanize = (code) =>
  String(code || "-")
    .replace(/PENDINGFOR(?=[A-Z])/g, "PENDING_FOR_")
    .replace(/(CITIZEN|ACTION|FIELD|PENDING|DOCUMENT|SANCTION)(?=[A-Z])/g, "$1_")
    .replace(/[_-]+/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (letter) => letter.toUpperCase());

const DAY_IN_MS = 24 * 60 * 60 * 1000;
const getModuleLabel = ({ module_name }) => MODULES[module_name]?.label || humanize(module_name);
const getAgeInDays = ({ last_modified_time }) => Math.max(0, Math.floor((Date.now() - last_modified_time) / DAY_IN_MS));

const getHeight = (selector) => document.querySelector(selector)?.offsetHeight || 0;

const PendingTaskList = () => {
  const { t } = useTranslation();
  const tenantId = Digit.ULBService.getCurrentTenantId();
  const assigneeUuid = Digit.UserService.getUser()?.info?.uuid;
  const { data, isLoading, isError, refetch } = usePendingTasks({ tenantId, assigneeUuid });
  const tasks = data?.tasks || [];
  const [showDetails, setShowDetails] = useState(false);
  const [selectedModule, setSelectedModule] = useState(null);
  const [searchText, setSearchText] = useState("");
  // Table is remounted when the filters change, to go back to page one; this carries the chosen sort over
  const sortRef = useRef([]);

  // Opening the details fills the screen, between the fixed top bar and footer, with this section only
  const sectionRef = useRef(null);
  useEffect(() => {
    const section = sectionRef.current;
    if (!showDetails) {
      section.style.minHeight = "";
      return;
    }
    const topBarHeight = getHeight(".digit-emp-topbar");
    // Without a minimum height a short list could not be scrolled all the way up
    section.style.minHeight = `calc(100vh - ${topBarHeight + getHeight(".digit-emp-footer")}px)`;
    section.style.scrollMarginTop = `${topBarHeight}px`;
    const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    section.scrollIntoView({ behavior: reduceMotion ? "auto" : "smooth", block: "start" });
  }, [showDetails]);

  const moduleCounts = useMemo(() => {
    const counts = {};
    tasks.forEach((task) => (counts[getModuleLabel(task)] = (counts[getModuleLabel(task)] || 0) + 1));
    return Object.entries(counts).sort((a, b) => b[1] - a[1]);
  }, [data]);

  const visibleTasks = useMemo(() => {
    const query = searchText.trim().toLowerCase();
    return tasks.filter(
      (task) => (!selectedModule || getModuleLabel(task) === selectedModule) && (!query || task.application_no.toLowerCase().includes(query))
    );
  }, [data, selectedModule, searchText]);

  const summary = [
    { label: t("PENDING_TASKS_TOTAL", "Total pending"), value: tasks.length, tone: "total" },
    { label: t("PENDING_TASKS_OVER_SLA", "Over SLA"), value: tasks.filter((task) => task.sla === "OVER_SLA").length, tone: "danger" },
    {
      label: t("PENDING_TASKS_OVER_30_DAYS", "Pending over 30 days"),
      value: tasks.filter((task) => getAgeInDays(task) > 30).length,
      tone: "warning",
    },
    { label: t("PENDING_TASKS_THIS_WEEK", "Assigned in last 7 days"), value: tasks.filter((task) => getAgeInDays(task) < 7).length, tone: "success" },
  ];

  const columns = useMemo(
    () => [
      {
        Header: t("PENDING_TASKS_APPLICATION_NO", "Application No."),
        accessor: "application_no",
        Cell: ({ row, value }) => {
          const link = MODULES[row.original.module_name]?.getLink?.(row.original);
          if (!link) return <span>{value}</span>;
          const label = <span className="link">{value}</span>;
          return link.startsWith("/digit-ui/") ? <Link to={link}>{label}</Link> : <a href={getExternalHref(link)}>{label}</a>;
        },
      },
      {
        Header: t("PENDING_TASKS_MODULE", "Module"),
        id: "module",
        accessor: getModuleLabel,
      },
      {
        Header: t("PENDING_TASKS_STAGE", "Pending At"),
        id: "stage",
        accessor: ({ business_service_code, workflow_state }) =>
          t(`WF_${String(business_service_code).toUpperCase().replace(/\./g, "_")}_${workflow_state}`, humanize(workflow_state)),
      },
      {
        Header: t("PENDING_TASKS_ASSIGNED_ON", "Assigned On"),
        accessor: "last_modified_time",
        sortType: "basic",
        // assigned_at_ist is "yyyy-MM-dd HH:mm:ss"
        Cell: ({ row }) => <span>{row.original.assigned_at_ist?.split(" ")[0].split("-").reverse().join("/") || "-"}</span>,
      },
      {
        Header: t("PENDING_TASKS_AGE", "Pending For"),
        id: "age",
        accessor: getAgeInDays,
        sortType: "basic",
        Cell: ({ value }) => (
          <span>
            {value.toLocaleString("en-IN")} {value === 1 ? t("PENDING_TASKS_DAY", "day") : t("PENDING_TASKS_DAYS", "days")}
          </span>
        ),
      },
      {
        Header: t("PENDING_TASKS_SLA", "SLA"),
        accessor: "sla", // not sla_status: Table shows the raw value as a pill when the accessor contains "status"
        Cell: ({ value }) => (
          <span className={`pending-task-list__sla ${value === "OVER_SLA" ? "pending-task-list__sla--over" : ""}`}>
            {value === "OVER_SLA" ? t("PENDING_TASKS_OVER_SLA", "Over SLA") : humanize(value)}
          </span>
        ),
      },
    ],
    [t]
  );

  const renderContent = () => {
    if (isLoading) return <Loader />;
    if (isError)
      return (
        <div className="pending-task-list__message" role="alert">
          {t("PENDING_TASKS_ERROR", "Pending tasks could not be loaded.")}{" "}
          <button type="button" onClick={() => refetch()}>
            {t("PENDING_TASKS_RETRY", "Retry")}
          </button>
        </div>
      );
    if (!tasks.length) return <div className="pending-task-list__message">{t("PENDING_TASKS_EMPTY", "You have no pending tasks.")}</div>;
    return (
      <React.Fragment>
        {data.isTruncated && (
          <p className="pending-task-list__note">
            {t("PENDING_TASKS_TRUNCATED", `Showing tasks from your oldest ${PENDING_TASKS_LIMIT} assignments.`)}
          </p>
        )}
        <div className="pending-task-list__summary">
          {summary.map(({ label, value, tone }) => (
            <div key={tone} className={`pending-task-list__stat pending-task-list__stat--${tone}`}>
              <span className="pending-task-list__stat-value">{value.toLocaleString("en-IN")}</span>
              <span className="pending-task-list__stat-label">{label}</span>
            </div>
          ))}
        </div>
        {showDetails && (
          <div id="pending-task-list-details">
            <div className="pending-task-list__toolbar">
              <div className="pending-task-list__filters" role="group" aria-label={t("PENDING_TASKS_FILTER", "Filter by module")}>
                {[[null, tasks.length], ...moduleCounts].map(([label, count]) => (
                  <button key={label || "all"} type="button" aria-pressed={selectedModule === label} onClick={() => setSelectedModule(label)}>
                    {label || t("PENDING_TASKS_ALL", "All")} <span>{count}</span>
                  </button>
                ))}
              </div>
              <input
                type="search"
                className="pending-task-list__search"
                value={searchText}
                onChange={(e) => setSearchText(e.target.value)}
                placeholder={t("PENDING_TASKS_SEARCH", "Search application no.")}
                aria-label={t("PENDING_TASKS_SEARCH", "Search application no.")}
              />
            </div>
            {visibleTasks.length ? (
              <Table
                key={`${selectedModule}|${searchText}`}
                t={t}
                data={visibleTasks}
                columns={columns}
                getCellProps={() => ({})}
                manualPagination={false}
                totalRecords={visibleTasks.length}
                disableSort={false}
                manualSort={false}
                sortParams={sortRef.current}
                onSort={(sortBy) => (sortRef.current = sortBy)}
              />
            ) : (
              <div className="pending-task-list__message">{t("PENDING_TASKS_NO_MATCH", "No tasks match your search.")}</div>
            )}
          </div>
        )}
      </React.Fragment>
    );
  };

  return (
    <section ref={sectionRef} className="pending-task-list" aria-labelledby="pending-task-list-title">
      <header className="pending-task-list__header">
        <div>
          <h2 id="pending-task-list-title">{t("PENDING_TASKS_TITLE", "Pending Tasks")}</h2>
          <p>{t("PENDING_TASKS_SUBTITLE", "Applications assigned to you that need action")}</p>
        </div>
        {tasks.length > 0 && (
          <button
            type="button"
            className="pending-task-list__toggle"
            aria-expanded={showDetails}
            aria-controls="pending-task-list-details"
            onClick={() => setShowDetails(!showDetails)}
          >
            {showDetails ? t("PENDING_TASKS_HIDE_DETAILS", "Hide details") : t("PENDING_TASKS_VIEW_DETAILS", "View details")}
          </button>
        )}
      </header>
      {renderContent()}
    </section>
  );
};

export default PendingTaskList;
