import Urls from "../atoms/urls";
import { Request } from "../atoms/Utils/Request";

// Same URL rules as the old rainmaker report module (commons/url.js):
//   /{report | report-v2}/{moduleName}/metadata/_get   and   /{report | report-v2}/{moduleName}/_get
// The report name travels in the request body, never in the URL.
const getReportBase = (endpoint) => (endpoint === "report-v2" ? "/report-v2/" : Urls.reports.reportSearch);

export const ReportsService = {
    fetchMeta: ({ moduleName, reportName, tenantId, endpoint }) => {
        return Request({
            url: `${getReportBase(endpoint)}${moduleName}/metadata/_get`,
            params: { tenantId, pageSize: false, offset: 0 },
            method: "POST",
            auth: true,
            userService: false, // RequestInfo carries the authToken only, no userInfo
            reqTimestamp:true,
            data: { reportName: reportName, tenantId: tenantId },
        })
    },
    // pagination = { limit, offset } -> the report service adds LIMIT / OFFSET to the query; without it all rows come back
    // sendMail = true (date range over report.max.inline.days) -> the service emails the report instead of returning rows;
    // emailId overrides the recipient, otherwise it is the logged-in user's email
    fetchReportsData:({moduleName,reportName,tenantId,searchParams,endpoint,pagination,sendMail,emailId}) => {
        const page = pagination && pagination.limit ? { limit: pagination.limit, offset: pagination.offset || 0 } : {};
        const mail = sendMail ? { sendMail: true, ...(emailId ? { emailId } : {}) } : {};
        return Request({
            url: `${getReportBase(endpoint)}${moduleName}/_get`,
            params: { tenantId, pageSize: false, offset: 0 },
            method: "POST",
            auth: true,
            userService: false, // RequestInfo carries the authToken only, no userInfo
            reqTimestamp: true,
            data: { reportName: reportName, tenantId: tenantId, searchParams, ...page, ...mail },
        })
    },
    // POST /{report|report-v2}/{module}/count/_get -> total number of rows for the same searchParams (bare number)
    fetchReportsCount: async ({ moduleName, reportName, tenantId, searchParams, endpoint }) => {
        const res = await Request({
            url: `${getReportBase(endpoint)}${moduleName}/count/_get`,
            params: { tenantId },
            method: "POST",
            auth: true,
            userService: false, // RequestInfo carries the authToken only, no userInfo
            reqTimestamp: true,
            data: { reportName: reportName, tenantId: tenantId, searchParams },
        });
        if (typeof res === "number") return res;
        if (typeof res === "string" && res.trim() !== "" && !isNaN(Number(res))) return Number(res);
        // Request() turns a falsy body (a count of 0) into {}
        if (res && typeof res === "object" && Object.keys(res).length === 0) return 0;
        throw new Error("INVALID_REPORT_COUNT_RESPONSE");
    },
    fetchReportsData1: ({ moduleName, reportName, tenantId, searchParams }) => {
      return Request({
        url: `${Urls.reports.reportSearch}${moduleName}/_get`,
        params: {},
        method: "POST",
        auth: true,
        userService: false, // RequestInfo carries the authToken only, no userInfo
        reqTimestamp: true,
        data: { reportName: reportName, tenantId: tenantId, searchParams },
      });
    },
}
