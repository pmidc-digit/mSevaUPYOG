import React, { useState, useEffect } from "react";
import { useTranslation } from "react-i18next";
import { useQueryClient } from "react-query";
import { Redirect, Route, Switch, useHistory, useLocation, useRouteMatch } from "react-router-dom";
import { newConfig as newConfigEDCR } from "../../../config/edcrConfig";
import { uuidv4 } from "../../../utils";
import { Toast, Loader, Modal } from "@mseva/digit-ui-react-components";
// import EDCRAcknowledgement from "./EDCRAcknowledgement";

const Close = () => (
  <svg width="24" height="24" viewBox="0 0 24 24" fill="#FFFFFF" xmlns="http://www.w3.org/2000/svg">
    <path d="M19 6.41L17.59 5L12 10.59L6.41 5L5 6.41L10.59 12L5 17.59L6.41 19L12 13.41L17.59 19L19 17.59L13.41 12L19 6.41Z" fill="#0B0C0C" />
  </svg>
);

const CloseBtn = (props) => {
  return (
    <div className="icon-bg-secondary obps-pages-citizen-edcr-index--style-1" onClick={props.onClick}>
      <Close />
    </div>
  );
};

const CreateEDCR = ({ parentRoute }) => {
  const queryClient = useQueryClient();
  const match = useRouteMatch();
  const { t } = useTranslation();
  const { pathname } = useLocation();
  const history = useHistory();
  let config = [];
  const [params, setParams, clearParams] = Digit.Hooks.useSessionStorage("EDCR_CREATE", {});
  const [isShowToast, setIsShowToast] = useState(null);
  const [isSubmitBtnDisable, setIsSubmitBtnDisable] = useState(false);
  Digit.SessionStorage.set("EDCR_BACK", "IS_EDCR_BACK");
  const userInfo = Digit.UserService.getUser();
  const userRoles = userInfo?.info?.roles?.map((roleData) => roleData.code);
  const stateCode = Digit.ULBService.getStateId();
  const [stakeHolderRoles, setStakeholderRoles] = useState(false);
  const { data: stakeHolderDetails, isLoading: stakeHolderDetailsLoading } = Digit.Hooks.obps.useMDMS(
    stateCode,
    "StakeholderRegistraition",
    "TradeTypetoRoleMapping"
  );
  const [showToast, setShowToast] = useState(null);

  const stateId = Digit.ULBService.getStateId();
  let { data: newConfig } = Digit.Hooks.obps.SearchMdmsTypes.getFormConfig(stateId, []);
  const user = Digit.UserService?.getUser();
  const tenantId = localStorage.getItem("CITIZEN.CITY");
  const isUserLoggedIn = user?.access_token;
  const isUserRegistered =
    user?.info?.roles?.some((role) => role?.code === "BPA_ARCHITECT") ||
    user?.info?.roles?.some((role) => role?.code?.includes("BPA") && role?.tenantId === tenantId);
  const [showModal, setShowModal] = useState(false);

  useEffect(() => {
    if (!stakeHolderDetailsLoading) {
      let roles = [];
      stakeHolderDetails?.StakeholderRegistraition?.TradeTypetoRoleMapping?.map((type) => {
        type?.role?.map((role) => {
          roles.push(role);
        });
      });
      const uniqueRoles = roles?.filter((item, i, ar) => ar.indexOf(item) === i);
      let isRoute = false;
      uniqueRoles?.map((unRole) => {
        if (userRoles?.includes(unRole) && !isRoute) {
          isRoute = true;
        }
      });
      if (!isUserRegistered) {
        setStakeholderRoles(false);
        setShowToast({ key: "true", message: t("BPA_LOGIN_HOME_VALIDATION_MESSAGE_LABEL") });
      } else {
        setStakeholderRoles(true);
      }
    }
  }, [stakeHolderDetailsLoading]);

  const closeModal = () => {
    setShowModal(false);
  };

  async function handleSelect(key, data, skipStep, index) {
    setIsSubmitBtnDisable(true);
    const loggedInuserInfo = Digit.UserService.getUser();
    const formTenantId = data?.tenantId || data?.ulb;
    // const userInfo = { id: loggedInuserInfo?.info?.uuid, tenantId: loggedInuserInfo?.info?.tenantId };
    const userInfo = JSON.parse(localStorage.getItem("user-info"));

    let edcrRequest = {
      transactionNumber: "",
      edcrNumber: "",
      planFile: null,
      tenantId: "",
      RequestInfo: {
        apiId: "",
        ver: "",
        ts: "",
        action: "",
        did: "",
        authToken: "",
        key: "",
        msgId: "",
        correlationId: "",
        userInfo: userInfo,
      },
    };

    const applicantName = data?.applicantName;
    // const coreArea = data?.coreArea?.code;
    const coreArea = data?.areaType?.code === "SCHEME_AREA" ? "NO" : data?.coreArea?.code;
    // const tenantId = userInfo?.tenantId;
    const tenantId = formTenantId;
    const ulb = data?.ulb;
    const areaType = data?.areaType?.code;
    const schName = data?.schName;
    const siteReserved = data?.siteReserved?.code === "YES" ? true : false;
    const approvedCS = data?.approvedCS?.code === "YES" ? true : false;
    const cluApprove = data?.cluApprove?.code === "YES" ? true : false;
    const isAffordable = data?.isAffordable?.code === "YES" ? true : false;
    const nonSchemeArea = data?.isAffordable?.code === "YES" ? data?.nonSchemeArea?.code : undefined;
    const purchasableFar = data?.purchasableFar?.code === "YES" ? true : false;
    const schemeArea = data?.schemeArea?.code;
    const transactionNumber = uuidv4();
    const isLayoutUpload = areaType === "SCHEME_AREA" && siteReserved && approvedCS;
    const uploadPlanFile = async (file, existingId) => {
      if (typeof file === "string") return file;
      if (!file) {
        if (existingId) return existingId;
        throw new Error("Required plan file is missing");
      }
      const response = await Digit.UploadServices.Filestorage("OBPS", file, tenantId);
      const fileStoreId = response?.data?.files?.[0]?.fileStoreId;
      if (!fileStoreId) throw new Error("FileStore ID was not returned for the plan file");
      return fileStoreId;
    };

    let dxfFileStoreId;
    let controlSheet;
    try {
      dxfFileStoreId = await uploadPlanFile(data?.dxfFile, data?.dxfFileStoreId);
      if (isLayoutUpload) {
        controlSheet = await uploadPlanFile(data?.layoutFile, data?.controlSheet);
      }
    } catch (uploadError) {
      setIsSubmitBtnDisable(false);
      setIsShowToast({ key: true, label: "CS_FILE_UPLOAD_ERROR" });
      return;
    }
    const appliactionType = "BUILDING_PLAN_SCRUTINY";
    const applicationSubType = "NEW_CONSTRUCTION";
    const additionalDetails = {
      roadType: data?.roadType?.name || null,
      source: "OBPAS",
    };

    edcrRequest = { ...edcrRequest, tenantId };
    edcrRequest = { ...edcrRequest, transactionNumber };
    edcrRequest = { ...edcrRequest, applicantName };
    edcrRequest = { ...edcrRequest, coreArea };
    edcrRequest = { ...edcrRequest, appliactionType };
    edcrRequest = { ...edcrRequest, applicationSubType };
    // sub type to clu aprove
    edcrRequest = { ...edcrRequest, applicationSubType };
    edcrRequest = { ...edcrRequest, ulb };
    edcrRequest = { ...edcrRequest, areaType };
    edcrRequest = { ...edcrRequest, schName };
    edcrRequest = { ...edcrRequest, siteReserved };
    edcrRequest = { ...edcrRequest, approvedCS };
    edcrRequest = { ...edcrRequest, schemeArea };
    edcrRequest = { ...edcrRequest, cluApprove };
    edcrRequest = { ...edcrRequest, isAffordable };
    edcrRequest = { ...edcrRequest, nonSchemeArea };
    edcrRequest = { ...edcrRequest, purchasableFar };
    edcrRequest = { ...edcrRequest, additionalDetails };
    edcrRequest = { ...edcrRequest, dxfFileStoreId, ...(isLayoutUpload ? { controlSheet } : {}) };

    const bodyFormData = new FormData();
    bodyFormData.append("edcrRequest", JSON.stringify(edcrRequest));

    Digit.EDCRService.create({ data: bodyFormData }, tenantId)
      .then((result, err) => {
        setIsSubmitBtnDisable(false);
        if (result?.data?.edcrDetail) {
          sessionStorage.setItem("plotArea", result?.data?.edcrDetail[0].planDetail?.plot?.area || 0);
          setParams(result?.data?.edcrDetail);
          history.replace(
            `/digit-ui/citizen/obps/edcrscrutiny/apply/acknowledgement`, ///${result?.data?.edcrDetail?.[0]?.edcrNumber}
            { data: result?.data?.edcrDetail }
          );
        }
      })
      .catch((e) => {
        if (e?.response?.data?.errorCode === "EDCR-34") {
          setShowModal(true);
          setIsSubmitBtnDisable(false);
        } else {
          setParams({ data: e?.response?.data?.errorCode ? e?.response?.data?.errorCode : "BPA_INTERNAL_SERVER_ERROR", type: "ERROR" });
          setIsSubmitBtnDisable(false);
          setIsShowToast({ key: true, label: e?.response?.data?.errorCode ? e?.response?.data?.errorCode : "BPA_INTERNAL_SERVER_ERROR" });
        }
      });
  }

  const closeToast = () => {
    window.location.replace("/digit-ui/citizen/obps-home");
  };

  const handleSkip = () => {};
  const handleMultiple = () => {};

  const onSuccess = () => {
    sessionStorage.removeItem("CurrentFinancialYear");
    queryClient.invalidateQueries("TL_CREATE_TRADE");
  };
  newConfig = newConfig?.EdcrConfig ? newConfig?.EdcrConfig : newConfigEDCR;
  newConfig.forEach((obj) => {
    config = config.concat(obj.body.filter((a) => !a.hideInCitizen));
  });
  config.indexRoute = "home";

  const EDCRAcknowledgement = Digit?.ComponentRegistryService?.getComponent("EDCRAcknowledgement");

  if (stakeHolderDetailsLoading) {
    return <Loader />;
  }
  if (showToast) return <Toast error={true} label={t(showToast?.message)} isDleteBtn={true} onClose={closeToast} />;

  if (!showToast) {
    return (
      <Switch>
        {config.map((routeObj, index) => {
          const { component, texts, inputs, key } = routeObj;
          const Component = typeof component === "string" ? Digit.ComponentRegistryService.getComponent(component) : component;
          return (
            <Route path={`${match.path}/${routeObj.route}`} key={index}>
              <Component
                config={{ texts, inputs, key }}
                onSelect={handleSelect}
                onSkip={handleSkip}
                t={t}
                formData={params}
                onAdd={handleMultiple}
                isShowToast={isShowToast}
                isSubmitBtnDisable={isSubmitBtnDisable}
                setIsShowToast={setIsShowToast}
              />
              {showModal ? (
                <Modal
                  // headerBarMain={<Heading label={mdmsConfig && url ? t(`CCF_${mdmsConfig?.toUpperCase()}_HEADER`) : ""} />}
                  headerBarEnd={<CloseBtn onClick={closeModal} />}
                  actionCancelOnSubmit={closeModal}
                  formId="modal-action"
                  popupStyles={{ width: "750px", overflow: "auto" }}
                  className="obps-pages-citizen-edcr-index--style-2"
                  hideSubmit={true}
                  headerBarMainStyle={{ margin: "0px", height: "35px" }}
                >
                  <div className="investor-notice-container">
                    <p className="notice-salutation">Dear Investors,</p>
                    <p className="notice-body">
                      Please be informed that with effect from 15.05.2025, all building plan applications under the following categories will no
                      longer be accepted on the eNaksha Portal:{" "}
                      <a href="https://enaksha.lgpunjab.gov.in" target="_blank" rel="noopener noreferrer" className="notice-link">
                        https://enaksha.lgpunjab.gov.in
                      </a>{" "}
                      and{" "}
                      <a href="https://mseva.lgpunjab.gov.in/" target="_blank" rel="noopener noreferrer" className="notice-link">
                        https://mseva.lgpunjab.gov.in/
                      </a>
                    </p>
                    <ul className="notice-list">
                      <li>Industry</li>
                      <li>Hotel</li>
                      <li>Nursing Home / Hospital</li>
                      <li>Institutions</li>
                    </ul>
                    <p className="notice-body">
                      Instead, investors are requested to submit such applications exclusively through the Punjab Bureau of Investment Promotion
                      (PBIP) Portal:
                    </p>
                    <p className="notice-body-link">
                      <a href="https://fasttrack.punjab.gov.in/webportal/login" target="_blank" rel="noopener noreferrer" className="notice-link">
                        https://fasttrack.punjab.gov.in/webportal/login
                      </a>
                    </p>
                    <p className="notice-body">We request all stakeholders to kindly take note of this change and plan submissions accordingly.</p>
                    <p className="notice-footer">
                      Local Government Department,
                      <br />
                      Government of Punjab
                    </p>
                  </div>
                </Modal>
              ) : null}
            </Route>
          );
        })}
        <Route path={`${match.path}/acknowledgement`}>
          <EDCRAcknowledgement data={params} onSuccess={onSuccess} />
        </Route>
        <Route>
          <Redirect to={`${match.path}/${config.indexRoute}`} />
        </Route>
      </Switch>
    );
  }
};

export default CreateEDCR;
