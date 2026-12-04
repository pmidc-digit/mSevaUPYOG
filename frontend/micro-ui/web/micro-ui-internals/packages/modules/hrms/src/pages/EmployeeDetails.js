import { ActionBar, DocumentSVG, Header, Loader, Menu, SubmitBar } from "@mseva/digit-ui-react-components";
import React, { useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { useHistory, useParams } from "react-router-dom";
import ActionModal from "../components/Modal";
import { convertEpochFormateToDate, pdfDownloadLink } from "../components/Utils";

const getInitials = (name) => {
  if (!name || typeof name !== "string") return "EM";
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "EM";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const translateWithFallback = (t, key, fallback) => {
  const value = t(key);
  return value && value !== key ? value : fallback;
};

const Details = () => {
  const activeworkflowActions = ["DEACTIVATE_EMPLOYEE_HEAD", "COMMON_EDIT_EMPLOYEE_HEADER"];
  const deactiveworkflowActions = ["ACTIVATE_EMPLOYEE_HEAD"];
  const [selectedAction, setSelectedAction] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const { t } = useTranslation();
  const { id: employeeId, tenantId } = useParams();
  const history = useHistory();
  const [displayMenu, setDisplayMenu] = useState(false);
  const isupdate = Digit.SessionStorage.get("isupdate");
  const { isLoading, isError, error, data, ...rest } = Digit.Hooks.hrms.useHRMSSearch({ codes: employeeId }, tenantId, null, isupdate);
  const [errorInfo, setErrorInfo, clearError] = Digit.Hooks.useSessionStorage("EMPLOYEE_HRMS_ERROR_DATA", false);
  const [mutationHappened, setMutationHappened, clear] = Digit.Hooks.useSessionStorage("EMPLOYEE_HRMS_MUTATION_HAPPENED", false);
  const [successData, setsuccessData, clearSuccessData] = Digit.Hooks.useSessionStorage("EMPLOYEE_HRMS_MUTATION_SUCCESS_DATA", false);

  useEffect(() => {
    setMutationHappened(false);
    clearSuccessData();
    clearError();
  }, []);

  function onActionSelect(action) {
    setSelectedAction(action);
    setDisplayMenu(false);
  }

  const closeModal = () => {
    setSelectedAction(null);
    setShowModal(false);
  };

  const handleDownload = async (document) => {
    const res = await Digit.UploadServices.Filefetch([document?.documentId], Digit.ULBService.getStateId());
    let documentLink = pdfDownloadLink(res.data, document?.documentId);
    window.open(documentLink, "_blank");
  };

  const submitAction = () => {};

  useEffect(() => {
    switch (selectedAction) {
      case "DEACTIVATE_EMPLOYEE_HEAD":
        return setShowModal(true);
      case "ACTIVATE_EMPLOYEE_HEAD":
        return setShowModal(true);
      case "COMMON_EDIT_EMPLOYEE_HEADER":
        return history.push(`/digit-ui/employee/hrms/edit/${tenantId}/${employeeId}`);
      default:
        break;
    }
  }, [selectedAction]);

  if (isLoading) {
    return <Loader />;
  }

  const employee = data?.Employees?.[0];
  const isActive = Boolean(employee?.isActive);
  const latestDeactivation =
    employee?.isActive == false
      ? [...(employee?.deactivationDetails || [])].sort((a, b) => new Date(a.effectiveFrom) - new Date(b.effectiveFrom))[0]
      : null;

  return (
    <React.Fragment>
      <div className="hrms-header-wrapper hrms-header-wrapper--error">
        <Header>{t("HR_NEW_EMPLOYEE_FORM_HEADER")}</Header>
      </div>

      {!isLoading && data?.Employees?.length > 0 ? (
        <div className="digit-details-page">
          {/* Hero Summary Card */}
          <div className="digit-details-hero">
            <div className="digit-details-hero-left">
              <div className="digit-details-avatar">{getInitials(employee?.user?.name)}</div>
              <div className="digit-details-hero-meta">
                <div className="digit-details-name-row">
                  <h2 className="digit-details-name">{employee?.user?.name || "NA"}</h2>
                  <span className={`digit-details-status-pill ${isActive ? "digit-details-status-pill--active" : "digit-details-status-pill--inactive"}`}>
                    <span className="digit-details-status-dot" />
                    {isActive ? t("ACTIVE") : t("INACTIVE")}
                  </span>
                </div>
                <div className="digit-details-sub-row">
                  <span className="digit-details-id-chip">
                    {t("HR_EMPLOYEE_ID_LABEL")}: {employee?.code || "NA"}
                  </span>
                  {employee?.user?.mobileNumber && (
                    <span>
                      {t("HR_MOB_NO_LABEL")}: +91 {employee.user.mobileNumber}
                    </span>
                  )}
                  {employee?.employeeType && (
                    <span>{t(`EGOV_HRMS_EMPLOYEETYPE_${employee.employeeType}`)}</span>
                  )}
                </div>
              </div>
            </div>

            <div className="digit-details-hero-actions">
              {isActive ? (
                <React.Fragment>
                  <button
                    type="button"
                    className="digit-details-btn digit-details-btn--primary"
                    onClick={() => onActionSelect("COMMON_EDIT_EMPLOYEE_HEADER")}
                  >
                    {translateWithFallback(t, "HR_COMMON_EDIT_EMPLOYEE_HEADER", "Edit Employee")}
                  </button>
                  <button
                    type="button"
                    className="digit-details-btn digit-details-btn--danger"
                    onClick={() => onActionSelect("DEACTIVATE_EMPLOYEE_HEAD")}
                  >
                    {translateWithFallback(t, "HR_DEACTIVATE_EMPLOYEE_HEAD", "Deactivate")}
                  </button>
                </React.Fragment>
              ) : (
                <button
                  type="button"
                  className="digit-details-btn digit-details-btn--success"
                  onClick={() => onActionSelect("ACTIVATE_EMPLOYEE_HEAD")}
                >
                  {translateWithFallback(t, "HR_ACTIVATE_EMPLOYEE_HEAD", "Activate")}
                </button>
              )}
            </div>
          </div>

          {/* Personal & Employment Details */}
          <div className="digit-details-grid-two">
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("HR_PERSONAL_DETAILS_FORM_HEADER")}</h3>
              </div>
              <div className="digit-details-kv-grid">
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_NAME_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.user?.name || "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_MOB_NO_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.user?.mobileNumber || "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_GENDER_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.user?.gender ? t(employee.user.gender) || "NA" : "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_EMAIL_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.user?.emailId || "NA"}</span>
                </div>
                <div className="digit-details-kv-item digit-details-kv-item--full">
                  <span className="digit-details-kv-label">{t("HR_CORRESPONDENCE_ADDRESS_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.user?.correspondenceAddress || "NA"}</span>
                </div>
              </div>
            </div>

            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("HR_NEW_EMPLOYEE_FORM_HEADER")}</h3>
              </div>
              <div className="digit-details-kv-grid">
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_EMPLOYMENT_TYPE_LABEL")}</span>
                  <span className="digit-details-kv-value">
                    {t(employee?.employeeType ? `EGOV_HRMS_EMPLOYEETYPE_${employee.employeeType}` : "NA")}
                  </span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_APPOINTMENT_DATE_LABEL")}</span>
                  <span className="digit-details-kv-value">{convertEpochFormateToDate(employee?.dateOfAppointment) || "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_EMPLOYEE_ID_LABEL")}</span>
                  <span className="digit-details-kv-value">{employee?.code || "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_EMP_STATUS_LABEL")}</span>
                  <span className="digit-details-kv-value">{isActive ? t("ACTIVE") : t("INACTIVE")}</span>
                </div>
              </div>
            </div>
          </div>

          {/* Deactivation Details (Inactive Only) */}
          {employee?.isActive == false && (
            <div className="digit-details-card digit-details-card--danger">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">
                  {translateWithFallback(t, "HR_DEACTIVATION_DETAILS_HEADER", "Deactivation Details")}
                </h3>
              </div>
              <div className="digit-details-kv-grid digit-details-kv-grid--four">
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_EFFECTIVE_DATE")}</span>
                  <span className="digit-details-kv-value">
                    {latestDeactivation?.effectiveFrom ? convertEpochFormateToDate(latestDeactivation.effectiveFrom) : "NA"}
                  </span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_DEACTIVATION_REASON")}</span>
                  <span className="digit-details-kv-value">
                    {latestDeactivation?.reasonForDeactivation
                      ? t("EGOV_HRMS_DEACTIVATIONREASON_" + latestDeactivation.reasonForDeactivation) || "NA"
                      : "NA"}
                  </span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_ORDER_NO")}</span>
                  <span className="digit-details-kv-value">{latestDeactivation?.orderNo || "NA"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{t("HR_REMARKS")}</span>
                  <span className="digit-details-kv-value">{latestDeactivation?.remarks || "NA"}</span>
                </div>
              </div>
            </div>
          )}

          {/* Documents */}
          {employee?.documents?.length > 0 && (
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("TL_APPROVAL_UPLOAD_HEAD")}</h3>
                <span className="digit-details-count-badge">{employee.documents.length}</span>
              </div>
              <div className="digit-details-docs">
                {employee.documents.map((document, index) => (
                  <a onClick={() => handleDownload(document)} className="digit-details-doc-card" key={index}>
                    <DocumentSVG width={64} height={76} className="hrms-document-svg" />
                    <p className="digit-details-doc-name">{document.documentName}</p>
                  </a>
                ))}
              </div>
            </div>
          )}

          {/* Jurisdictions */}
          {employee?.jurisdictions?.length > 0 && (
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("HR_JURIS_DET_HEADER")}</h3>
                <span className="digit-details-count-badge">{employee.jurisdictions.length}</span>
              </div>
              <div className={`digit-details-subcards ${employee.jurisdictions.length === 1 ? "digit-details-subcards--single" : ""}`}>
                {employee.jurisdictions.map((element, index) => {
                  const matchedRoles =
                    employee?.user?.roles?.filter((ele) => ele.tenantId == element?.boundary) || [];
                  return (
                    <div key={index} className="digit-details-subcard">
                      <div className="digit-details-subcard-top">
                        <span className="digit-details-subcard-index">
                          {translateWithFallback(t, "HR_JURISDICTION", "Jurisdiction")} #{index + 1}
                        </span>
                      </div>
                      <div className="digit-details-kv-grid digit-details-kv-grid--three">
                        <div className="digit-details-kv-item">
                          <span className="digit-details-kv-label">{t("HR_HIERARCHY_LABEL")}</span>
                          <span className="digit-details-kv-value">
                            {t(element?.hierarchy ? `EGOV_LOCATION_TENANTBOUNDARY_${element.hierarchy}` : "NA")}
                          </span>
                        </div>
                        <div className="digit-details-kv-item">
                          <span className="digit-details-kv-label">{t("HR_BOUNDARY_TYPE_LABEL")}</span>
                          <span className="digit-details-kv-value">
                            {t(Digit.Utils.locale.convertToLocale(element?.boundaryType, "EGOV_LOCATION_BOUNDARYTYPE"))}
                          </span>
                        </div>
                        <div className="digit-details-kv-item">
                          <span className="digit-details-kv-label">{t("HR_BOUNDARY_LABEL")}</span>
                          <span className="digit-details-kv-value">{element?.boundary ? t(element.boundary) : "NA"}</span>
                        </div>
                        <div className="digit-details-kv-item digit-details-kv-item--full">
                          <span className="digit-details-kv-label">{t("HR_ROLE_LABEL")}</span>
                          {matchedRoles.length > 0 ? (
                            <div className="digit-details-role-list">
                              {matchedRoles.map((ele, rIdx) => (
                                <span key={rIdx} className="digit-details-role-chip">
                                  {t(`ACCESSCONTROL_ROLES_ROLES_${ele?.code}`)}
                                </span>
                              ))}
                            </div>
                          ) : (
                            <span className="digit-details-kv-value">NA</span>
                          )}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {/* Assignments */}
          {employee?.assignments?.length > 0 && (
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("HR_ASSIGN_DET_HEADER")}</h3>
                <span className="digit-details-count-badge">{employee.assignments.length}</span>
              </div>
              <div className={`digit-details-subcards ${employee.assignments.length === 1 ? "digit-details-subcards--single" : ""}`}>
                {employee.assignments.map((element, index) => (
                  <div key={index} className="digit-details-subcard">
                    <div className="digit-details-subcard-top">
                      <span className="digit-details-subcard-index">
                        {translateWithFallback(t, "HR_ASSIGNMENT", "Assignment")} #{index + 1}
                      </span>
                      {element?.isCurrentAssignment && (
                        <span className="digit-details-current-badge">Currently Working Here</span>
                      )}
                    </div>
                    <div className={`digit-details-kv-grid ${employee.assignments.length === 1 ? "digit-details-kv-grid--four" : ""}`}>
                      <div className="digit-details-kv-item">
                        <span className="digit-details-kv-label">{t("HR_ASMT_FROM_DATE_LABEL")}</span>
                        <span className="digit-details-kv-value">{convertEpochFormateToDate(element?.fromDate) || "NA"}</span>
                      </div>
                      <div className="digit-details-kv-item">
                        <span className="digit-details-kv-label">{t("HR_ASMT_TO_DATE_LABEL")}</span>
                        <span className="digit-details-kv-value">
                          {element?.isCurrentAssignment ? "Currently Working Here" : convertEpochFormateToDate(element?.toDate) || "NA"}
                        </span>
                      </div>
                      <div className="digit-details-kv-item">
                        <span className="digit-details-kv-label">{t("HR_DEPT_LABEL")}</span>
                        <span className="digit-details-kv-value">
                          {element?.department ? t("COMMON_MASTERS_DEPARTMENT_" + element.department) : "NA"}
                        </span>
                      </div>
                      <div className="digit-details-kv-item">
                        <span className="digit-details-kv-label">{t("HR_DESG_LABEL")}</span>
                        <span className="digit-details-kv-value">
                          {element?.designation ? t("COMMON_MASTERS_DESIGNATION_" + element.designation) : "NA"}
                        </span>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      ) : (
        <div className="digit-details-page">
          <div className="digit-details-card" style={{ textAlign: "center", color: "#64748b" }}>
            {translateWithFallback(t, "COMMON_TABLE_NO_RECORD_FOUND", "No employee record found.").replace(/\\n/g, " ")}
          </div>
        </div>
      )}

      {showModal ? (
        <ActionModal t={t} action={selectedAction} tenantId={tenantId} applicationData={data} closeModal={closeModal} submitAction={submitAction} />
      ) : null}

      <ActionBar>
        {displayMenu && data ? (
          <Menu
            localeKeyPrefix="HR"
            options={employee?.isActive ? activeworkflowActions : deactiveworkflowActions}
            t={t}
            onSelect={onActionSelect}
          />
        ) : null}
        <SubmitBar label={t("HR_COMMON_TAKE_ACTION")} onSubmit={() => setDisplayMenu(!displayMenu)} />
      </ActionBar>
    </React.Fragment>
  );
};

export default Details;
