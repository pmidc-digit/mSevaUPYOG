import React from "react";
import { useTranslation } from "react-i18next";
import { Switch, useLocation, useRouteMatch } from "react-router-dom";
import { PrivateRoute, ModuleBreadCrumb } from "@mseva/digit-ui-react-components";
import JurisdictionManagement from "./JurisdictionManagement";
import JurisdictionDetails from "./JurisdictionDetails";
import WorkflowCustomization from "./WorkflowCustomization";

/**
 * Employee App Router for Transfer & Appointment Module
 * Supports distinct routes for Search & Results vs. Employee Jurisdiction Details
 */
const App = ({ path: propPath, url: propUrl }) => {
  const { t } = useTranslation();
  const match = useRouteMatch();
  const rawPath = propPath || match?.path;
  const path = (Array.isArray(rawPath) ? rawPath[0] : (typeof rawPath === "string" ? rawPath.split(",")[0] : rawPath)) || "/digit-ui/employee/transferAppointment";
  const location = useLocation();

  const isDetailsRoute = location.pathname.includes("/details/");
  const isPowerDelegationRoute = location.pathname.toLowerCase().includes("/powerdelegation");
  const isWorkflowCustomizationRoute = location.pathname.toLowerCase().includes("/workflowcustomization");
  const pathParts = location.pathname.split("/");
  const employeeCode = isDetailsRoute ? pathParts[pathParts.length - 1] : "";

  const crumbs = [
    {
      path: "/digit-ui/employee",
      content: t("ES_COMMON_HOME") || "Home",
      show: true,
    },
    {
      path: isWorkflowCustomizationRoute
        ? `${path}/workflowCustomization`
        : isPowerDelegationRoute
        ? `${path}/powerDelegation`
        : `${path}/jurisdiction`,
      content: isWorkflowCustomizationRoute
        ? t("TA_WORKFLOW_CUSTOMIZATION") !== "TA_WORKFLOW_CUSTOMIZATION"
          ? t("TA_WORKFLOW_CUSTOMIZATION")
          : "Workflow Customization"
        : isPowerDelegationRoute
        ? t("HR_POWER_DELEGATION") !== "HR_POWER_DELEGATION"
          ? t("HR_POWER_DELEGATION")
          : "Power Delegation"
        : t("JUR_BREADCRUMB_TITLE") || "Jurisdiction Management",
      show: true,
      isclickable: isDetailsRoute,
    },
    ...(isDetailsRoute
      ? [
          {
            path: location.pathname,
            content: `${
              isPowerDelegationRoute
                ? t("TA_POWER_DELEGATION_DETAILS") !== "TA_POWER_DELEGATION_DETAILS"
                  ? t("TA_POWER_DELEGATION_DETAILS")
                  : "Power Delegation Details"
                : t("JUR_DETAILS_BREADCRUMB") || "Jurisdiction Details"
            } - ${employeeCode}`,
            show: true,
            isclickable: false,
          },
        ]
      : []),
  ];

  return (
    <div className="ground-container">
      <div style={{ padding: "0 1.5rem" }}>
        <ModuleBreadCrumb crumbs={crumbs} />
      </div>
      <Switch>
        <PrivateRoute
          path={[
            `${path}/workflowCustomization`,
            "/digit-ui/employee/transferAppointment/workflowCustomization",
            "/digit-ui/employee/transferappointment/workflowcustomization",
          ]}
          component={WorkflowCustomization}
        />
        <PrivateRoute
          path={[
            `${path}/powerDelegation/details/:tenantId/:code`,
            "/digit-ui/employee/transferAppointment/powerDelegation/details/:tenantId/:code",
            "/digit-ui/employee/transferappointment/powerdelegation/details/:tenantId/:code",
          ]}
          component={() => <JurisdictionDetails isPowerDelegation={true} />}
        />
        <PrivateRoute
          path={[
            `${path}/powerDelegation`,
            "/digit-ui/employee/transferAppointment/powerDelegation",
            "/digit-ui/employee/transferappointment/powerdelegation",
          ]}
          component={() => <JurisdictionManagement isPowerDelegation={true} />}
        />
        <PrivateRoute
          path={[
            `${path}/jurisdiction/details/:tenantId/:code`,
            `${path}/details/:tenantId/:code`,
            "/digit-ui/employee/transferAppointment/jurisdiction/details/:tenantId/:code",
            "/digit-ui/employee/transferappointment/jurisdiction/details/:tenantId/:code",
            "/digit-ui/employee/transferAppointment/details/:tenantId/:code",
            "/digit-ui/employee/transferappointment/details/:tenantId/:code",
          ]}
          component={() => <JurisdictionDetails />}
        />
        <PrivateRoute
          path={[
            `${path}/jurisdiction`,
            "/digit-ui/employee/transferAppointment/jurisdiction",
            "/digit-ui/employee/transferappointment/jurisdiction",
            `${path}`,
            "/digit-ui/employee/transferAppointment",
            "/digit-ui/employee/transferappointment",
          ]}
          component={() => <JurisdictionManagement />}
        />
      </Switch>
    </div>
  );
};

export default App;

