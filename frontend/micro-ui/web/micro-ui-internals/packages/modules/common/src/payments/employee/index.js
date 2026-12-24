import React, { useEffect, useState } from "react";
// import { useTranslation } from "react-i18next";
import { useRouteMatch, Switch, Route, Link } from "react-router-dom";
import { CollectPayment } from "./payment-collect";
import { SelectPaymentType } from "./payment-type";
import { SuccessfulPayment, FailedPayment } from "./response";
// import { SubformComposer } from "../../hoc";
// import { subFormRegistry } from "../../hoc/subFormClass";
import { testForm } from "../../hoc/testForm-config";
import { subFormRegistry } from "@mseva/digit-ui-libraries";
import { useTranslation } from "react-i18next";
import IFrameInterface from "./IFrameInterface";
import { ModuleBreadCrumb } from "@mseva/digit-ui-react-components";

subFormRegistry.addSubForm("testForm", testForm);

const EmployeePayment = ({ stateCode, cityCode, moduleCode }) => {
  const userType = "employee";
  const { path: currentPath } = useRouteMatch();

  const { t } = useTranslation();

  const [link, setLink] = useState(null);

  const commonProps = { stateCode, cityCode, moduleCode, setLink };

  const isFsm = location?.pathname?.includes("fsm") || location?.pathname?.includes("FSM");
  const isMobile = window.Digit.Utils.browser.isMobile()
  
  return (
    <React.Fragment>
      <div className="employee-payment-breadcrumb">
        <ModuleBreadCrumb
          crumbs={[
            { path: "/digit-ui/employee", content: t("ES_COMMON_HOME"), show: true },
            { path: "/digit-ui/employee/fsm/home", content: t("ES_TITLE_FSM"), show: !!isFsm },
            { path: "/digit-ui/employee/fsm/inbox", content: t("ES_TITLE_INBOX"), show: !!isFsm },
            { content: link, show: !!link },
          ]}
        />
      </div>
      <Switch>
        <Route path={`${currentPath}/collect/:businessService/:consumerCode`}>
          <CollectPayment {...commonProps} basePath={currentPath} />
        </Route>
        <Route path={`${currentPath}/challan/collect/:businessService/:consumerCode`}>
          <SelectPaymentType {...commonProps} basePath={currentPath} stateCode={stateCode} />
        </Route>

        <Route path={`${currentPath}/success/:businessService/:receiptNumber/:consumerCode`}>
          <SuccessfulPayment {...commonProps} />
        </Route>
        <Route path={`${currentPath}/challan/success/:businessService/:consumerCode`}>
          <SuccessfulPayment {...commonProps} />
        </Route>
        <Route path={`${currentPath}/integration/:moduleName/:pageName`}>
          <IFrameInterface {...commonProps} />
        </Route>
        <Route path={`${currentPath}/failure`}>
          <FailedPayment {...commonProps} />
        </Route>
      </Switch>
    </React.Fragment>
  );
};

export default EmployeePayment;
