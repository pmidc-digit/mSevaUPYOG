import { BreadCrumb, PrivateRoute, SubmitBar } from "@mseva/digit-ui-react-components";
import React, { Fragment, useEffect } from "react";
import { useTranslation } from "react-i18next";
import SearchApplication from "./SearchApplication";
import { Switch, useLocation, useHistory, Link } from "react-router-dom";
import Response from "./Response";

const NOCBreadCrumbs = ({ location, path }) => {
  const { t } = useTranslation();

  // Dynamic breadcrumbs based on current route
  const getBreadcrumbs = () => {
    const baseCrumbs = [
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
    ];

    const pathname = location.pathname;
    const searchCrumb = {
      path: `${path}/search`,
      content: t("ES_COMMON_APPLICATION_SEARCH"),
      show: true,
    };

    // Application Overview - checked first as it is nested under both inbox and search
    if (pathname.includes("/application-overview")) {
      if (pathname.includes("/search/")) {
        baseCrumbs.push(searchCrumb);
      }
      baseCrumbs.push({
        path: pathname,
        content: t("NOC_APPLICATION_OVERVIEW_HEADER"),
        show: true,
        isclickable: false,
      });
    }
    // Search
    else if (pathname.includes("/search")) {
      baseCrumbs.push({ ...searchCrumb, isclickable: false });
    }
    // New Application
    else if (pathname.includes("/new-application")) {
      baseCrumbs.push({
        path: pathname,
        content: t("NOC_NEW_APPLICATION"),
        show: true,
        isclickable: false,
      });
    }
    // Edit Application
    else if (pathname.includes("/edit-application")) {
      baseCrumbs.push({
        path: pathname,
        content: t("NOC_EDIT_APPLICATION", "Edit Application"),
        show: true,
        isclickable: false,
      });
    }
    // eSign
    else if (pathname.includes("/esign/")) {
      baseCrumbs.push({
        path: pathname,
        content: t("NOC_ESIGN", "eSign"),
        show: true,
        isclickable: false,
      });
    }

    return baseCrumbs;
  };

  return <BreadCrumb crumbs={getBreadcrumbs()} sticky={true} />;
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
        <div className="hrms-breadcrumb-wrapper digit-inbox-breadcrumb-wrap">
          <NOCBreadCrumbs location={location} path={path} />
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
