import React from "react";
import { useTranslation } from "react-i18next";
import { Switch, useLocation, Route } from "react-router-dom";
import { ModuleBreadCrumb, BackButton, PrivateRoute } from "@mseva/digit-ui-react-components";
import DocumentCategories from "./Documents/DocumentCategories";
import ViewDocument from "./Documents/ViewDocument";
import Response from "./CitizenSurvey/Response";
import ActiveAndOpenSurveys from "../../components/Surveys/ActiveAndOpenSurveys";
import FillQuestions from "../../components/Surveys/FillQuestions";
import SubmitResponse from "./Responses/submit";

const SurveyBreadCrumbs = ({ location }) => {
  const { t } = useTranslation();
  const crumbs = [
    {
      path: "/digit-ui/citizen",
      content: t("ES_COMMON_HOME"),
      show: true,
    },
    {
      path: "/digit-ui/citizen",
      content: t("Survey"),
      show: location.pathname.includes("/engagement") ? true : false,
    },
  ];
  return <ModuleBreadCrumb crumbs={crumbs} />;
};

const CitizenApp = ({ path, url, userType, tenants }) => {
  const location = useLocation();
  const { t } = useTranslation();
  const NotificationsOrWhatsNew = Digit.ComponentRegistryService.getComponent("NotificationsAndWhatsNew");
  const Events = Digit.ComponentRegistryService.getComponent("EventsListOnGround");
  const EventDetails = Digit.ComponentRegistryService.getComponent("EventDetails");
  const Documents = Digit.ComponentRegistryService.getComponent("DocumentList");
  const SurveyList = Digit.ComponentRegistryService.getComponent("SurveyList");
  const FillSurvey = Digit.ComponentRegistryService.getComponent("FillSurvey");
  const ShowSurvey = Digit.ComponentRegistryService.getComponent("ShowSurvey");
  const isResponse = window.location.href.includes("/response");
  const isMobile = window.Digit.Utils.browser.isMobile();
  return (
    <React.Fragment>
      <div className="engagement-citizen-wrapper">
        {/* {!location.pathname.includes("response") && <BackButton>{t("CS_COMMON_BACK")}</BackButton>} */}
        {!isResponse ? (
          <div style={window.location.href.includes("application-overview") || isMobile ? { marginLeft: "10px" } : {}}>
            <SurveyBreadCrumbs location={location} />
          </div>
        ) : null}
        <Switch>
          <Route path={`${path}/notifications`} component={() => <NotificationsOrWhatsNew variant="notifications" parentRoute={path} />} />
          <PrivateRoute path={`${path}/whats-new`} component={() => <NotificationsOrWhatsNew variant="whats-new" parentRoute={path} />} />
          <PrivateRoute exact path={`${path}/events`} component={() => <Events variant="events" parentRoute={path} />} />
          <PrivateRoute path={`${path}/events/details/:id`} component={() => <EventDetails parentRoute={path} />} />
          <PrivateRoute path={`${path}/docs`} component={() => <DocumentCategories t={t} {...{ path }} />} />
          <PrivateRoute path={`${path}/documents/viewDocument`} component={() => <ViewDocument t={t} {...{ path }} />} />
          <PrivateRoute path={`${path}/documents/list/:category/:count`} component={(props) => <Documents {...props} />} />
          <PrivateRoute path={`${path}/surveys/list`} component={(props) => <SurveyList {...props} />} />
          <PrivateRoute path={`${path}/surveys/submit-response`} component={(props) => <Response {...props} />} />
          <PrivateRoute path={`${path}/surveys/show-survey`} component={(props) => <ShowSurvey {...props} />} />
          {/* <PrivateRoute path={`${path}/surveys/fill-survey`} component={(props) =>  /> */}
          {/* New Development */}
          <PrivateRoute path={`${path}/surveys/active-open-surveys`} component={(props) => <ActiveAndOpenSurveys {...props} userType={userType} />} />
          <PrivateRoute path={`${path}/surveys/fill-survey`} component={(props) => <FillQuestions {...props} userType={userType} />} />
          <PrivateRoute path={`${path}/surveys/submit-survey-response`} component={(props) => <SubmitResponse {...props} />} />
        </Switch>
      </div>
    </React.Fragment>
  );
};
export default CitizenApp;
