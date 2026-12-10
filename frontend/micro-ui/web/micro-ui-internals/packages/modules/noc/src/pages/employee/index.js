import { ModuleBreadCrumb, PrivateRoute } from "@mseva/digit-ui-react-components";
import React, { Fragment, useEffect } from "react";
import { useTranslation } from "react-i18next";
import SearchApplication from "./SearchApplication";
import { Switch, useLocation, useHistory } from "react-router-dom";
import Response from "./Response";

const NOCBreadCrumbs = ({ location }) => {
  const { t } = useTranslation();
  const crumbs = [
    {
      path: "/digit-ui/employee",
      content: t("ES_COMMON_HOME"),
      show: true,
    },
    {
      path: "/digit-ui/employee/noc/inbox",
      content: t("ES_COMMON_INBOX"),
      show: (location.pathname.includes("noc/inbox") || location.pathname.includes("noc/new-application")) ? true : false,
    },

    {
      path: "/digit-ui/employee/noc/search/application",
      content: t("ES_COMMON_SEARCH_APPLICATION"),
      show: location.pathname.includes("noc/search/application") ? true : false,

    },
    {
      path: "/digit-ui/employee/noc/inbox/application-overview/:id",
      content: t("NOC_APPLICATION_OVERVIEW_HEADER"),
      show: location.pathname.includes("noc/inbox/application-overview") ? true : false,
    },
    {
      path: "/digit-ui/employee/noc/search",
      content: t("ES_COMMON_APPLICATION_SEARCH"),
      show: location.pathname.includes("/digit-ui/employee/noc/search") ? true : false,
    },
    {
      path: "/digit-ui/employee/noc/search/application-overview/:id",
      content: t("NOC_APP_OVER_VIEW_HEADER"),
      show: location.pathname.includes("/digit-ui/employee/noc/search/application-overview") ? true : false,
    },
  ];
  return <ModuleBreadCrumb crumbs={crumbs.filter((crumb) => crumb.show)} />;
};

const EmployeeApp = ({ path }) => {

  const location = useLocation();
  const { t } = useTranslation();
  const ApplicationOverview = Digit?.ComponentRegistryService?.getComponent("NOCApplicationOverview");
  const Inbox = Digit?.ComponentRegistryService?.getComponent("NOCInbox");
  const NewNOCApplication = Digit?.ComponentRegistryService?.getComponent("NewNOCStepperForm");
  const NOCEmployeeApplicationOverview = Digit?.ComponentRegistryService?.getComponent("NOCEmployeeApplicationOverview");
  const NewNOCEditApplication = Digit?.ComponentRegistryService?.getComponent("NewNOCEditApplication");
  const NOCCitizenApplicationOverview = Digit?.ComponentRegistryService?.getComponent("NOCCitizenApplicationOverview");
  const NOCEsignResponse = Digit?.ComponentRegistryService?.getComponent("NOCEsignResponse");

    const history = useHistory();

  const isResponse = window.location.href.includes("/response");
  const isMobile = window.Digit.Utils.browser.isMobile();
    useEffect(() => {
      if (window.location.pathname.endsWith("/complete")) {
        history.push(`/digit-ui/employee/noc-home`);


      }

    }, []);

  return (
    <div className={location.pathname.replace(/\/$/, "") === `${path}/inbox` ? "ground-container" : undefined}>
      {!isResponse ? <div className={window.location.href.includes("application-overview") || isMobile ? "noc-employee__breadcrumbs--offset" : "noc-employee__breadcrumbs"}>
        <NOCBreadCrumbs location={location} />
      </div> : null} 
      <Switch>
        {/* <PrivateRoute path={`${path}/inbox/application-overview/:id`} component={ApplicationOverview} /> */}
        <PrivateRoute path={`${path}/inbox/application-overview/:nocid/:tenant`} component={NOCEmployeeApplicationOverview} />
        <PrivateRoute path={`${path}/inbox/application-overview/:nocid`} component={NOCEmployeeApplicationOverview} />
        <PrivateRoute path={`${path}/search/application-overview/:nocid`} component={ApplicationOverview} />
        <PrivateRoute path={`${path}/inbox`} component={(props) => <Inbox {...props} parentRoute={path} />} />
        <PrivateRoute path={`${path}/search`} component={(props) => <SearchApplication {...props} parentRoute={path} />} />
        <PrivateRoute path={`${path}/response/:id`} component={Response} />
        <PrivateRoute path={`${path}/search/application`} component={NOCCitizenApplicationOverview} />
        <PrivateRoute path={`${path}/esign/complete/:id/:file`} component={NOCEsignResponse} />

      </Switch>
    </div>
  );
};

export default EmployeeApp;
