import EmployeeModuleMappings from "./EmployeeModuleMappings";
import { PrivateRoute, ModuleBreadCrumb, BackButton } from "@mseva/digit-ui-react-components";
import React, { Fragment } from "react";
import { Switch, useLocation } from "react-router-dom";
import { useTranslation } from "react-i18next";
// import ApplicationDetail from "./ApplicationDetail";
// import BpaApplicationDetail from "./BpaApplicationDetails";
import Search from "./Search";
import OBPSResponse from "./OBPSResponse";
import StakeholderResponse from "./StakeholderResponse";
import BPAEsignResponse from "./BPAEsignResponse";
import BPASanctionEsignResponse from "./BPASanctionEsignResponse";



const OBPSBreadCrumbs = ({ location }) => {
  const { t } = useTranslation();
  const crumbs = [
    {
      path: "/digit-ui/employee",
      content: t("ES_COMMON_HOME"),
      show: true,
    },
    {
      path: "/digit-ui/employee/obps/inbox",
      content: t("ES_COMMON_OBPS_INBOX_TITLE"),
      show: location.pathname.includes("obps/inbox") ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/layout/inbox",
      content: t("Layout Inbox"),
      show:
        location.pathname.includes("layout/inbox") ||
        location.pathname.includes("layout/application-overview/") ||
        location.pathname.includes("layout/edit-application/")
          ? true
          : false,
    },
    {
      path: "/digit-ui/employee/obps/layout/inbox/application-overview/:id",
      content: t("Application Overview"),
      show:
        location.pathname.includes("layout/inbox/application-overview/") ||
        location.pathname.includes("layout/application-overview/") ||
        location.pathname.includes("layout/edit-application/")
          ? true
          : false,
    },
    {
      path: "/digit-ui/employee/obps/clu/inbox",
      content: t("ES_COMMON_INBOX"),
      show: (location.pathname.includes("clu/inbox") ||  location.pathname.includes("clu/application-overview/")) ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/clu/application-overview/:id",
      content: t("Application Overview"),
      show: location.pathname.includes("clu/application-overview/") ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/stakeholder-inbox",
      content: t("ES_COMMON_STAKEHOLDER_INBOX_LABEL"),
      show: location.pathname.includes("obps/stakeholder-inbox") ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/inbox/bpa/:id",
      content: t("ES_OBPS_SEARCH_BPA"),
      show: location.pathname.includes("obps/inbox/bpa") || location.pathname.includes("obps/inbox/editApplication/bpa") ? true : false,
    },
    // {
    //   path: "/digit-ui/employee/obps/inbox",
    //   content: t("ES_COMMON_OBPS_INBOX_TITLE"),
    //   show: location.pathname.includes("obps/response") ? true : false,
    // },
    {
      path: "/digit-ui/employee/obps/inbox/stakeholder/:id",
      content: t("ES_OBPS_SEARCH_BPA"),
      show: location.pathname.includes("obps/stakeholder-inbox/stakeholder") ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/inbox",
      content: t("ES_COMMON_OBPS_INBOX_TITLE"),
      show: location.pathname.includes("/obps/search/application") ? true : false,
    },
    {
      path: "/digit-ui/employee/obps/search/application/bpa/:id",
      content: t("ES_OBPS_SEARCH_BPA"),
      show:
        location.pathname.includes("/obps/search/application/bpa") ||
        location.pathname.includes("/obps/search/application/editApplication/bpa")
          ? true
          : false,
    },
    {
      path: "/digit-ui/employee/obps/search/application/stakeholder/:id",
      content: t("ES_OBPS_SEARCH_BPA"),
      show: location.pathname.includes("/obps/search/application/stakeholder/") ? true : false,
    },
    {
      content: t("Employee Module Mappings"),
      show: location.pathname.endsWith("/employee-module-mappings"),
    },
  ];

  return <ModuleBreadCrumb crumbs={crumbs.filter((crumb) => crumb.show)} />;
}

const EmployeeApp = ({ path }) => {

  const location = useLocation()
  const { t } = useTranslation();
  const Inbox = Digit.ComponentRegistryService.getComponent("BPAInbox");
  const LayoutInbox = Digit.ComponentRegistryService.getComponent("LayoutInbox");
  const LayoutApplicationOverview = Digit.ComponentRegistryService.getComponent("LayoutApplicationOverview");
  const StakeholderInbox = Digit.ComponentRegistryService.getComponent("StakeholderInbox");
  const ApplicationDetail = Digit.ComponentRegistryService.getComponent("ObpsEmpApplicationDetail");
  const BpaApplicationDetail = Digit.ComponentRegistryService.getComponent("ObpsEmployeeBpaApplicationDetail");
  const NewLayoutEditLayoutApplication = Digit.ComponentRegistryService.getComponent("NewLayoutEditLayoutApplication");
  const LayoutResponseEmployee = Digit.ComponentRegistryService.getComponent("LayoutResponseEmployee");
  const isLocation = window.location.href.includes("bpa") || window.location.href.includes("stakeholder-inbox/stakeholder") || window.location.href.includes("application");
  const isFromNoc = window.location.href.includes("digit-ui/employee/obps/bpa/");
  const isRes = window.location.href.includes("obps/response") || window.location.href.includes("obps/stakeholder-response");

  const CLUInbox = Digit.ComponentRegistryService.getComponent("CLUInbox");
  const CLUEmployeeApplicationDetails = Digit.ComponentRegistryService.getComponent("CLUEmployeeApplicationDetails");
  const LayoutEmployeeApplicationDetails = Digit.ComponentRegistryService.getComponent("LayoutEmployeeApplicationDetails");
  const CLUResponse = Digit?.ComponentRegistryService?.getComponent("CLUResponse");
  const CLUEsignResponse = Digit?.ComponentRegistryService?.getComponent("CLUEsignResponse");
  const LayoutEsignResponse = Digit?.ComponentRegistryService?.getComponent("LayoutEsignResponse");

  return (
    <Fragment>
      <div className="ground-container">
        {!isFromNoc ? <OBPSBreadCrumbs location={location} /> : null}
        <Switch>
          <PrivateRoute exact path={`${path}/employee-module-mappings`} component={EmployeeModuleMappings} />
           <PrivateRoute path={`${path}/layout/application-overview/:id`} component={(props) => <LayoutEmployeeApplicationDetails {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/layout/response/:id`} component={(props) => <LayoutResponseEmployee {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/layout/inbox/application-overview/:layid`} component={(props) => <LayoutApplicationOverview {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/layout/edit-application/:id`} component={(props) => <NewLayoutEditLayoutApplication {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/layout/esign/complete/:id/:file`} component={LayoutEsignResponse} />
          <PrivateRoute path={`${path}/layout/inbox`} component={(props) => <LayoutInbox {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/stakeholder-inbox/stakeholder/:id`} component={ApplicationDetail} />
          <PrivateRoute path={`${path}/search/application/stakeholder/:id`} component={ApplicationDetail} />
          <PrivateRoute path={`${path}/search/application/editApplication/bpa/:bpaid`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/search/application/bpa/:bpaid`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/search/application`} component={(props) => <Search {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/inbox/editApplication/bpa/:bpaid`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/filestore/:id/:drawing`} component={BPASanctionEsignResponse} />
          <PrivateRoute path={`${path}/inbox/bpa/:bpaid/:tenant`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/inbox/bpa/:bpaid`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/inbox`} component={(props) => <Inbox {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/stakeholder-inbox`} component={(props) => <StakeholderInbox {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/bpa/esign/complete/:id/:file`} component={BPAEsignResponse} />
          <PrivateRoute path={`${path}/bpa/:bpaid`} component={BpaApplicationDetail} />
          <PrivateRoute path={`${path}/response`} component={OBPSResponse} />
          <PrivateRoute path={`${path}/stakeholder-response`} component={StakeholderResponse} />

          <PrivateRoute path={`${path}/clu/inbox`} component={(props) => <CLUInbox {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/clu/application-overview/:cluid`} component={(props) => <CLUEmployeeApplicationDetails {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/clu/response/:id`} component={(props) => <CLUResponse {...props} parentRoute={path} />} />
          <PrivateRoute path={`${path}/clu/esign/complete/:id/:file`} component={CLUEsignResponse} />
        </Switch>
      </div>
    </Fragment>
  )
}

export default EmployeeApp;