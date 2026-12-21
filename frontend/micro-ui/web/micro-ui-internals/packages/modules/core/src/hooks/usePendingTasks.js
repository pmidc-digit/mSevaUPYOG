import { useQuery } from "react-query";

const PENDENCY_SEARCH_URL = "/egov-searcher/workflow-pendency/pendencySearch/_get";
export const PENDING_TASKS_LIMIT = 1000;

// Uses fetch, not Digit's Request: the global Axios interceptor redirects the whole page to an
// error screen on a server error, and a failure here must not take the dashboard down.
const fetchPendingTasks = async (tenantId, assigneeUuid) => {
  const response = await fetch(PENDENCY_SEARCH_URL, {
    method: "POST",
    headers: { "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify({
      RequestInfo: {
        apiId: "Rainmaker",
        msgId: `${Date.now()}|${Digit.StoreData.getCurrentLanguage()}`,
        authToken: Digit.UserService.getUser()?.access_token || null,
      },
      // pb.punjab is the state-level login, whose tasks span all ULBs, so it must not filter by tenant
      searchCriteria: { tenantId: tenantId === "pb.punjab" ? null : tenantId, assigneeUuid, noOfRecords: PENDING_TASKS_LIMIT, offset: 0 },
    }),
  });
  if (!response.ok) throw new Error(`Pending task search failed with status ${response.status}`);

  const records = (await response.json())?.PendencyReport || [];

  // An application is returned once per assignment, oldest first; keep only its latest assignment.
  const latest = new Map();
  records.forEach((record) => {
    const existing = latest.get(record.application_no);
    if (!existing || record.last_modified_time >= existing.last_modified_time) latest.set(record.application_no, record);
  });

  return {
    tasks: [...latest.values()].sort((a, b) => a.last_modified_time - b.last_modified_time).map((task) => ({ ...task, sla: task.sla_status })),
    isTruncated: records.length >= PENDING_TASKS_LIMIT,
  };
};

const usePendingTasks = ({ tenantId, assigneeUuid }) =>
  useQuery(["PENDING_TASKS", tenantId, assigneeUuid], () => fetchPendingTasks(tenantId, assigneeUuid), {
    enabled: Boolean(tenantId && assigneeUuid),
    staleTime: 0, // tasks change as soon as the employee acts on one
  });

export default usePendingTasks;
