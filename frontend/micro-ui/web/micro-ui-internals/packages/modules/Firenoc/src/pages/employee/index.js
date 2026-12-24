import { ModuleBreadCrumb, PrivateRoute, SubmitBar } from "@mseva/digit-ui-react-components";
import React, { Fragment, useEffect } from "react";
import { useTranslation } from "react-i18next";
import SearchApplication from "./SearchApplication";
import { Switch, useLocation, useHistory, Link } from "react-router-dom";
import Response from "./Response";

const NOCBreadCrumbs = ({ location }) => {
  const { t } = useTranslation();

  const pathname = location.pathname;
  const isOverview = pathname.includes("/digit-ui/employee/firenoc/search/application-overview");

  const crumbs = [
    {
      path: "/digit-ui/employee",
      content: t("ES_COMMON_HOME"),
      show: true,
    },
    {
      path: `${path}/search/application`,
      content: t("ES_COMMON_INBOX"),
      show: true,
    },
    {
      path: `${path}/search`,
      content: t("ES_COMMON_APPLICATION_SEARCH"),
      show: pathname.includes("/digit-ui/employee/firenoc/search") && !pathname.endsWith("/search/application"),
    },
    {
      path: pathname,
      content: t("NOC_APP_OVER_VIEW_HEADER"),
      show: isOverview,
    },
  ];

  return <ModuleBreadCrumb crumbs={crumbs} />;
};

const EmployeeApp = ({ path }) => {
  const location = useLocation();
  const { t } = useTranslation();
  // const ApplicationOverview = Digit?.ComponentRegistryService?.getComponent("FIRENOCApplicationOverview");
  const Inbox = Digit?.ComponentRegistryService?.getComponent("FIRENOCInbox");
  const NewNOCApplication = Digit?.ComponentRegistryService?.getComponent("FIRENOCStepperForm");
  const NOCEmployeeApplicationOverview = Digit?.ComponentRegistryService?.getComponent("FIRENOCEmployeeApplicationOverview");
  const NewNOCEditApplication = Digit?.ComponentRegistryService?.getComponent("FIRENOCEditApplication");
  const NOCCitizenApplicationOverview = Digit?.ComponentRegistryService?.getComponent("NOCCitizenApplicationOverview");
  const NOCEsignResponse = Digit?.ComponentRegistryService?.getComponent("FIRENOCEsignResponse");
  const FIRENOCCitizenApplicationOverview = Digit?.ComponentRegistryService?.getComponent("FIRENOCCitizenApplicationOverview");

  const history = useHistory();

  const isResponse = window.location.href.includes("/response");
  const isMobile = window.Digit.Utils.browser.isMobile();
  useEffect(() => {
    if (window.location.pathname.endsWith("/complete")) {
      history.push(`/digit-ui/employee/firenoc-home`);

    }

  }, []);

  const isSearchPage = /\/firenoc\/search\/?$/.test(location.pathname);

  const showNewApplicationButton =
    !location.pathname.includes("new-application") &&
    !location.pathname.includes("edit-application") &&
    !location.pathname.includes("firenoc/inbox") &&
    !location.pathname.includes("application-overview") &&
    // On the desktop search page the button sits in the page header instead (SearchAtom/desktop.js)
    !(isSearchPage && !isMobile) &&
    !isResponse;

  return (
    <div className="ground-container">
      {!isResponse ? (
        <div
          className="fnoc-breadcrumb-wrapper"
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            flexWrap: "wrap",
            gap: "12px",
          }}
        >
          <NOCBreadCrumbs location={location} />
          {/* {showNewApplicationButton && (
            <Link style={{ marginRight: "10px" }} to="/digit-ui/employee/firenoc/new-application">
              <SubmitBar label={t("NOC_NEW_APPLICATION")} />
            </Link>
          )} */}
        </div>
      ) : null}
      <Switch>
        <PrivateRoute path={`${path}/inbox/application-overview/:id`} component={FIRENOCCitizenApplicationOverview} />
        <PrivateRoute path={`${path}/search/application-overview/:id`} component={FIRENOCCitizenApplicationOverview} />
        <PrivateRoute path={`${path}/inbox`} component={(props) => <Inbox {...props} parentRoute={path} />} />
        <PrivateRoute path={`${path}/new-application`} component={NewNOCApplication} />
        <PrivateRoute path={`${path}/edit-application/:id`} component={NewNOCEditApplication} />
        <PrivateRoute path={`${path}/search`} component={(props) => <SearchApplication {...props} parentRoute={path} />} />
        <PrivateRoute path={`${path}/response/:id`} component={Response} />
        <PrivateRoute path={`${path}/search/application`} component={NOCCitizenApplicationOverview} />
        <PrivateRoute path={`${path}/esign/complete/:id/:file`} component={NOCEsignResponse} />
        <PrivateRoute path={`${path}/application-overview/:appNo`} component={FIRENOCCitizenApplicationOverview} />
      </Switch>
    </div>
  );
};

export default EmployeeApp;
