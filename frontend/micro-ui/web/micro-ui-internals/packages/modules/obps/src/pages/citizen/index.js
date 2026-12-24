// import React from "react";
import React, { useEffect, useState } from "react";
import OBPSSearchApplication from "../../components/SearchApplication";
import Search from "../employee/Search";
import { useTranslation } from "react-i18next";
import { Switch, useLocation, Route, Link } from "react-router-dom";
import { PrivateRoute, BackButton, AppContainer } from "@mseva/digit-ui-react-components";
// import NewBuildingPermit from "./NewBuildingPermit";
// import CreateEDCR from "./EDCR";
// import CreateOCEDCR from "./OCEDCR";
// import BPACitizenHomeScreen from "./home";
// import StakeholderRegistration from "./StakeholderRegistration";
import MyApplication from "./MyApplication";
import ApplicationDetails from "./ApplicationDetail";
// import OCBuildingPermit from "./OCBuildingPermit";
// import BpaApplicationDetail from "./BpaApplicationDetail";
// import BPASendToArchitect from "./BPASendToArchitect";
// import OCSendToArchitect from "./OCSendToArchitect";
// import BPASendBackToCitizen from "./BPASendBackToCitizen";
// import OCSendBackToCitizen from "./OCSendBackToCitizen";
// import Inbox from "./ArchitectInbox";
//import EdcrInbox from "./EdcrInbox";
import OBPSResponse from "../employee/OBPSResponse";
import Inbox from "../employee/Inbox";
import LayoutResponseCitizen from "./Applications/LayoutResponseCitizen";
import LayoutApplicantDetails from "../../pageComponents/LayoutApplicantDetails";
import LayoutApplicationDetails from "./Applications/LayoutApplicationSummary";
import { OCStepperForm } from "./OcupationalCertificateStepper/OCStepperForm";
import BPAEsignResponse from "../employee/BPAEsignResponse";
import BPASanctionEsignResponse from "../employee/BPASanctionEsignResponse";
import CLUInbox from "../employee/cluInbox/CLUInbox";
import LayoutInbox from "../employee/Inbox/LayoutInbox";
import CitizenLaoyoutInbox from "../employee/Inbox/CitizenLaoyoutInbox";
import CitizenCLUInbox from "../employee/cluInbox/CitizenCLUInbox";
import CitizenInbox from "../employee/Inbox/CitizenInbox";
import VerifyDocument from "./VerifyDocument";

const BPA_APP_ORIGIN_KEY = "OBPS_BPA_APP_ORIGIN";

const OBPSBreadCrumbs = ({ location }) => {
  const { t } = useTranslation();
  const user = Digit.UserService.getUser();
  const tenantId = localStorage.getItem("CITIZEN.CITY");
  const isUserRegistered =
    user?.info?.roles?.some((role) => role?.code === "BPA_ARCHITECT") ||
    user?.info?.roles?.some((role) => role?.code?.includes("BPA") && role?.tenantId === tenantId);

  const pathname = location.pathname || "";

  // Track which inbox/entry route led into the shared bpa-app detail page so breadcrumbs stay in the same flow.
  useEffect(() => {
    if (pathname.includes("obps/bpa/inbox") || pathname.includes("obps/home")) {
      sessionStorage.setItem(BPA_APP_ORIGIN_KEY, "bpa-inbox");
    } else if (pathname.includes("obps/my-applications")) {
      sessionStorage.setItem(BPA_APP_ORIGIN_KEY, "citizen-bpa");
    } else if (pathname.includes("/obps/search/application") || pathname.includes("/obps/search/obps-application")) {
      sessionStorage.setItem(BPA_APP_ORIGIN_KEY, "search");
    }
  }, [pathname]);

  const getBreadcrumbs = () => {
    const breadcrumbs = [];
    const isBpaApp = pathname.includes("obps/bpa-app");
    const isProfessionalBpaInbox = pathname.includes("obps/bpa/inbox");
    const locationOrigin = location?.state?.from;
    const sessionOrigin = sessionStorage.getItem(BPA_APP_ORIGIN_KEY);
    const bpaAppOrigin =
      locationOrigin ||
      (isUserRegistered ? sessionOrigin || "bpa-inbox" : "citizen-bpa");
    const isCitizenBpaApp = isBpaApp && bpaAppOrigin === "citizen-bpa";
    const isProfessionalBpaApp = isBpaApp && !isCitizenBpaApp;

    const isMyApplications =
      pathname.includes("obps/my-applications") ||
      isCitizenBpaApp ||
      pathname.includes("obps/layout/application-overview") ||
      pathname.includes("obps/clu/application-overview") ||
      (pathname.includes("obps/stakeholder") && !pathname.includes("obps/stakeholder/apply"));

    const subCardLabelMap = {
      "citizen-bpa": { label: "Building Plan Approval", link: "/digit-ui/citizen/obps/my-applications/citizen-bpa" },
      "citizen-stakeholder-inbox": { label: "Professional (Architect)", link: "/digit-ui/citizen/obps/my-applications/citizen-stakeholder-inbox" },
      "citizen-others": { label: "Professional (Others)", link: "/digit-ui/citizen/obps/my-applications/stakeholder-inbox/citizen-others" },
      "citizen-layout": { label: "Layout", link: "/digit-ui/citizen/obps/my-applications/citizen-layout" },
      "citizen-clu": { label: "Change of Land Use", link: "/digit-ui/citizen/obps/my-applications/citizen-clu" },
    };
    let subCardKey = Object.keys(subCardLabelMap)?.find((key) => pathname.includes(key));
    if (!subCardKey) {
      if (isCitizenBpaApp) subCardKey = "citizen-bpa";
      else if (pathname.includes("obps/layout/application-overview")) subCardKey = "citizen-layout";
      else if (pathname.includes("obps/clu/application-overview")) subCardKey = "citizen-clu";
    }
    const hasSecondBreadcrumb =
      pathname.includes("obps/bpa") ||
      pathname.includes("obps/ocbpa") ||
      pathname.includes("obps/my-applications") ||
      pathname.includes("obps/stakeholder") ||
      pathname.includes("obps/edcrscrutiny") ||
      pathname.includes("obps/layout") ||
      pathname.includes("obps/clu") ||
      pathname.includes("obps/edcr") ||
      pathname.includes("/response") ||
      pathname.includes("obps/search") ||
      pathname.includes("obps/home");

    const bpainbox =
      isProfessionalBpaApp ||
      isProfessionalBpaInbox ||
      pathname.includes("obps/bpa/building_plan_scrutiny") ||
      pathname.includes("obps/self-certification/response") ||
      pathname.includes("obps/ocbpa/PB") ||
      pathname.includes("/obps/search/application");

    const layoutinbox =
      pathname.includes("obps/layout/application-overview") ||
      pathname.includes("obps/layout/my-applications") ||
      pathname.includes("obps/layout/response") ||
      pathname.includes("/obps/my-applications/citizen-layout");
      
      const cluinbox =
        pathname.includes("obps/clu/application-overview") ||
        pathname.includes("obps/clu/my-applications") ||
        pathname.includes("obps/clu/response") ||
        pathname.includes("/obps/my-applications/citizen-clu");

    const showObapsHome = hasSecondBreadcrumb && (isUserRegistered || isProfessionalBpaInbox || isProfessionalBpaApp);
    const showBpaInbox = bpainbox && (isUserRegistered || isProfessionalBpaInbox || isProfessionalBpaApp);
    const showLayoutInbox = layoutinbox && isUserRegistered;
    const showCluInbox = cluinbox && isUserRegistered;
    const hasAfterModuleObps = showObapsHome || isMyApplications || Boolean(subCardKey) || showBpaInbox || showLayoutInbox || showCluInbox;
    const hasAfterProfessionalHome = isMyApplications || Boolean(subCardKey) || showBpaInbox || showLayoutInbox || showCluInbox;

    breadcrumbs.push(
      <span key="home">
        <Link to="/digit-ui/citizen" style={{ textDecoration: "none", marginRight: "5px" }}>
          {t("ES_COMMON_HOME")}
        </Link>
        <span style={{ marginRight: "5px" }}>/</span>
      </span>
    );

    breadcrumbs.push(
      <span key="obps-home">
        <Link
          to="/digit-ui/citizen/obps-home"
          style={{ textDecoration: "none", marginRight: "5px" }}
        >
          {t("MODULE_OBPS")}
        </Link>
        {hasAfterModuleObps && <span style={{ marginRight: "5px" }}>/</span>}
      </span>
      );

    if (showObapsHome) {
      breadcrumbs.push(
        <span key="obps">
          <Link
            to="/digit-ui/citizen/obps/home"
            style={{ textDecoration: "none", marginRight: "5px" }}
          >
            {t("OBAPS Home")}
          </Link>
          {hasAfterProfessionalHome && <span style={{ marginRight: "5px" }}>/</span>}
        </span>
      );
    }

    if (isMyApplications) {
      breadcrumbs.push(
        <span key="my-applications">
          <Link
            to="/digit-ui/citizen/obps/my-applications"
            style={{ textDecoration: "none", marginRight: "5px" }}
          >
            {t("ES_COMMON_OBPS_INBOX_LABEL")}
          </Link>
          {(subCardKey || showBpaInbox || showLayoutInbox || showCluInbox) && <span style={{ marginRight: "5px" }}>/</span>}
        </span>
      );
    }

  if (subCardKey) {
      const isDetail = pathname.includes("bpa-app") || pathname.includes("application-overview");
      const hasNextBreadcrumb = showBpaInbox || showLayoutInbox || showCluInbox;

      breadcrumbs.push(
        <span key="sub-card">
          {isDetail ? (
            <Link to={subCardLabelMap[subCardKey].link} style={{ textDecoration: "none", marginRight: "5px" }}>
              {subCardLabelMap[subCardKey].label}
            </Link>
          ) : (
            <span style={{ marginRight: "5px" }}>{subCardLabelMap[subCardKey].label}</span>
          )}
          {hasNextBreadcrumb && <span style={{ marginRight: "5px" }}>/</span>}
        </span>
      );
    }



    if (showBpaInbox) {
      breadcrumbs.push(
        <span key="bpa-inbox">
          {isProfessionalBpaInbox ? (
            <span>{t("CS_COMMON_INBOX")}</span>
          ) : (
            <Link to="/digit-ui/citizen/obps/bpa/inbox" style={{ textDecoration: "none" }}>
              {t("CS_COMMON_INBOX")}
            </Link>
          )}
          {/* {hasThirdBreadcrumb && <span style={{ marginRight: "5px" }}>/</span>} */}
        </span>
      );
    }

    if (showLayoutInbox) {
      breadcrumbs.push(
        <span key="layout-inbox">
          <Link to="/digit-ui/citizen/obps/layout/my-applications" className="obps-pages-citizen-index--style-6">
             {t("CS_COMMON_INBOX")}
          </Link>
        </span>
      );
    }
    if (showCluInbox) {
    breadcrumbs.push(
      <span key="clu-inbox">
        <Link to="/digit-ui/citizen/obps/clu/my-applications" className="obps-pages-citizen-index--style-6">
          {t("CS_COMMON_INBOX")}
        </Link>
      </span>
    );
  }

    return breadcrumbs;
  };

  return <div style={{ marginBottom: "16px", display: "flex", alignItems: "center" }}>{getBreadcrumbs()}</div>;
};

const App = ({ path }) => {
  const location = useLocation();
  const { t } = useTranslation();
  let isCommonPTPropertyScreen = window.location.href.includes("/ws/create-application/property-details");
  let isAcknowledgement =
    window.location.href.includes("/acknowledgement") ||
    window.location.href.includes("/disconnect-acknowledge") ||
    window.location.href.includes("/building_plan_scrutiny/new_construction/stepper");
  const BPACitizenHomeScreen = Digit?.ComponentRegistryService?.getComponent("BPACitizenHomeScreen");
  const CreateEDCR = Digit?.ComponentRegistryService?.getComponent("ObpsCreateEDCR");
  const CreateOCEDCR = Digit?.ComponentRegistryService?.getComponent("ObpsCreateOCEDCR");
  const NewBuildingPermit = Digit?.ComponentRegistryService?.getComponent("ObpsNewBuildingPermit");
  const OCBuildingPermit = Digit?.ComponentRegistryService?.getComponent("ObpsOCBuildingPermit");
  const StakeholderRegistration = Digit?.ComponentRegistryService?.getComponent("ObpsStakeholderRegistration");
  const EdcrInbox = Digit?.ComponentRegistryService?.getComponent("ObpsEdcrInbox");
  const BpaApplicationDetail = Digit?.ComponentRegistryService?.getComponent("ObpsCitizenBpaApplicationDetail");
  const BPASendToArchitect = Digit?.ComponentRegistryService?.getComponent("ObpsBPASendToArchitect");
  const OCSendToArchitect = Digit?.ComponentRegistryService?.getComponent("ObpsOCSendToArchitect");
  const BPASendBackToCitizen = Digit?.ComponentRegistryService?.getComponent("ObpsBPASendBackToCitizen");
  const OCSendBackToCitizen = Digit?.ComponentRegistryService?.getComponent("ObpsOCSendBackToCitizen");
  const SelfCertificationStepper = Digit?.ComponentRegistryService?.getComponent("NewSelfCertificationStepForm");
  const isDocScreenAfterEdcr = sessionStorage.getItem("clickOnBPAApplyAfterEDCR") === "true" ? true : false;

  const LayoutStepperForm = Digit?.ComponentRegistryService?.getComponent("LayoutStepperForm");
  const LayoutResponseCitizen = Digit.ComponentRegistryService.getComponent("LayoutResponseCitizen");
  const LayoutResponseEmployee = Digit.ComponentRegistryService.getComponent("LayoutResponseEmployee");
  const LayoutApplicationSummary = Digit.ComponentRegistryService.getComponent("LayoutApplicationSummary");
  const NewLayoutEditLayoutApplication = Digit.ComponentRegistryService.getComponent("NewLayoutEditLayoutApplication");
  const LayoutSearchApplication = Digit?.ComponentRegistryService?.getComponent("LayoutSearchApplication");
  const LayoutMyApplications = Digit?.ComponentRegistryService?.getComponent("LayoutMyApplications");
  const SelfCertificationResponse = Digit?.ComponentRegistryService?.getComponent("SelfCertificationResponse");
  const OCStepperForm = Digit?.ComponentRegistryService?.getComponent("OCStepperForm");
  const hideBreadcrumb = window.location.href.includes("/verify-document");


  const getBackPageNumber = () => {
    let goBacktoFromProperty = -1;
    if (sessionStorage.getItem("VisitedCommonPTSearch") === "true" && isCommonPTPropertyScreen) {
      goBacktoFromProperty = -4;
      return goBacktoFromProperty;
    }
    return goBacktoFromProperty;
  };
  const CLUStepperForm = Digit?.ComponentRegistryService?.getComponent("CLUStepperForm");
  const CLUResponse = Digit?.ComponentRegistryService?.getComponent("CLUResponse");
  const CLUApplicationDetails = Digit?.ComponentRegistryService?.getComponent("CLUApplicationDetails");
  const CLUEditApplication = Digit?.ComponentRegistryService?.getComponent("CLUEditApplication");
  const CLUMyApplications = Digit?.ComponentRegistryService?.getComponent("CLUMyApplications");
  const CLUSearchApplication = Digit?.ComponentRegistryService?.getComponent("CLUSearchApplication");
  const isResponse = window.location.href.includes("/response");
  const isMobile = window.Digit.Utils.browser.isMobile();
  const useSharedPageContainer = [
    `${path}/edcr/inbox`,
    `${path}/bpa/inbox`,
    `${path}/search/clu-application`,
    `${path}/layout/search-application`,
  ].includes(location.pathname.replace(/\/$/, ""));
  const PageContainer = useSharedPageContainer ? AppContainer : React.Fragment;
  return (
    <span
      className={useSharedPageContainer ? "pgr-citizen-wrapper" : "ws-citizen-wrapper"}
      style={{
        width: "100%",
        paddingRight: useSharedPageContainer ? 0 : "25px",
        paddingLeft: useSharedPageContainer ? 0 : "25px",
        ...(!useSharedPageContainer && (window.location.href.includes("inbox") ||
        window.location.href.includes("search/application") ||
        window.location.href.includes("search/clu-application"))
          ? { paddingTop: "56px" }
          : {}),
      }}
    >
      <PageContainer>
      {!hideBreadcrumb ? (
        <div className="citizen-breadcrumb-wrapper">
          <OBPSBreadCrumbs location={location} />
        </div>
      ) : null}
      <Switch>
        <Route
          path={`${path}/verify-document`}
          component={(props) => (
            <AppContainer>
              <VerifyDocument {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/layout/search-application`}
          component={(props) => (
              <LayoutSearchApplication {...props} />
          )}
        />
        <PrivateRoute
          path={`${path}/layout/application-overview/:layid`}
          component={(props) => (
            <AppContainer>
              <LayoutApplicationSummary {...props} />
            </AppContainer>
          )}
        />
        {/* <PrivateRoute
          path={`${path}/layout/my-applications`}
          component={(props) => (
            <AppContainer>
              <LayoutMyApplications {...props} />
            </AppContainer>
          )}
        /> */}
        <PrivateRoute
          path={`${path}/layout/my-applications`}
          component={(props) => (
            <AppContainer>
              <LayoutInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/layout/edit-application/:id`}
          component={(props) => (
            <AppContainer>
              <NewLayoutEditLayoutApplication {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute path={`${path}/layout/apply`} component={LayoutStepperForm} />
        <PrivateRoute
          path={`${path}/layout/response/:id`}
          component={(props) => (
            <AppContainer>
              <LayoutResponseCitizen {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/layout/response/:id`}
          component={(props) => (
            <AppContainer>
              <LayoutResponseEmployee {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/layout/:id`}
          component={(props) => (
            <AppContainer>
              <LayoutApplicationSummary {...props} />
            </AppContainer>
          )}
        />

        <PrivateRoute path={`${path}/clu/apply`} component={CLUStepperForm} />
        <PrivateRoute
          path={`${path}/clu/response/:id`}
          component={(props) => (
            <AppContainer>
              <CLUResponse {...props} />
            </AppContainer>
          )}
        />
        {/* <PrivateRoute
          path={`${path}/clu/my-applications`}
          component={(props) => (
            <AppContainer>
              <CLUMyApplications {...props} />
            </AppContainer>
          )}
        /> */}
        <PrivateRoute
          path={`${path}/clu/my-applications`}
          component={(props) => (
            <AppContainer>
              <CLUInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/clu/application-overview/:cluid`}
          component={(props) => (
            <AppContainer>
              <CLUApplicationDetails {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/search/clu-application`}
          component={(props) => (
              <CLUSearchApplication {...props} />
          )}
        />
        <PrivateRoute
          path={`${path}/clu/edit-application/:cluid`}
          component={(props) => (
            <AppContainer>
              <CLUEditApplication {...props} />
            </AppContainer>
          )}
        />

        <PrivateRoute
          path={`${path}/home`}
          component={(props) => (
            <AppContainer>
              <BPACitizenHomeScreen {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/search/application`}
          component={(props) => (
            <AppContainer>
              <Search {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/search/obps-application`}
          component={(props) => (
            <AppContainer>
              <Search {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/edcrscrutiny/apply`}
          component={(props) => (
            <AppContainer>
              <CreateEDCR {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/edcrscrutiny/oc-apply`}
          component={(props) => (
            <AppContainer>
              <CreateOCEDCR {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute path={`${path}/bpa/esign/complete/:id/:file`} component={BPAEsignResponse} />
        <PrivateRoute path={`${path}/bpa/:applicationType/:serviceType`} component={NewBuildingPermit} />
        <PrivateRoute path={`${path}/bpa/:applicationType/:serviceType/stepper`} component={SelfCertificationStepper} />
        <PrivateRoute path={`${path}/ocbpa/:applicationType/:serviceType`} component={OCBuildingPermit} />
        <PrivateRoute
          path={`${path}/stakeholder/apply`}
          component={(props) => (
            <AppContainer>
              <StakeholderRegistration {...props} />
            </AppContainer>
          )}
        />
        <Route
          path={`${path}/openlink/stakeholder/apply`}
          component={(props) => (
            <AppContainer>
              <StakeholderRegistration {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications/citizen-layout`}
          component={(props) => (
            <AppContainer>
              <CitizenLaoyoutInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications/citizen-bpa`}
          component={(props) => (
            <AppContainer>
              <CitizenInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications/citizen-stakeholder-inbox`}
          component={(props) => (
            <AppContainer>
              <CitizenInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications/stakeholder-inbox/citizen-others`}
          component={(props) => (
            <AppContainer>
              <CitizenInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications/citizen-clu`}
          component={(props) => (
            <AppContainer>
              <CitizenCLUInbox {...props} parentRoute={path} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/my-applications`}
          component={(props) => (
            <AppContainer>
              <MyApplication {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/bpa/inbox`}
          component={(props) => (
              <Inbox {...props} parentRoute={path} />
          )}
        />
        <PrivateRoute
          path={`${path}/edcr/inbox`}
          component={(props) => (
              <EdcrInbox {...props} parentRoute={path} />
          )}
        />
        <PrivateRoute
          path={`${path}/stakeholder/:id`}
          component={(props) => (
            <AppContainer>
              <ApplicationDetails {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/bpa-app/:bpaid`}
          component={(props) => (
            <AppContainer>
              <BpaApplicationDetail {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/editApplication/bpa/:tenantId/:applicationNo`}
          component={(props) => (
            <AppContainer>
              <BPASendToArchitect {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/editApplication/ocbpa/:tenantId/:applicationNo`}
          component={(props) => (
            <AppContainer>
              <OCSendToArchitect {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/sendbacktocitizen/bpa/:tenantId/:applicationNo`}
          component={(props) => (
            <AppContainer>
              <BPASendBackToCitizen {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/sendbacktocitizen/ocbpa/:tenantId/:applicationNo`}
          component={(props) => (
            <AppContainer>
              <OCSendBackToCitizen {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/response`}
          component={(props) => (
            <AppContainer>
              <OBPSResponse {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/self-certification/response/:id`}
          component={(props) => (
            <AppContainer>
              <SelfCertificationResponse {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute
          path={`${path}/ocbpa/:applicationType/:serviceType/stepper`}
          component={(props) => (
            <AppContainer>
              <OCStepperForm {...props} />
            </AppContainer>
          )}
        />
        <PrivateRoute path={`${path}/filestore/:id/:drawing`} component={BPASanctionEsignResponse} />
      </Switch>
      </PageContainer>
    </span>
  );
};

export default App;
