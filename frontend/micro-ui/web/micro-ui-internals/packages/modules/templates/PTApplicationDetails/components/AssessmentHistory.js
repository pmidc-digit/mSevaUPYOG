import React from "react";
import { useTranslation } from "react-i18next";
import { useHistory } from "react-router-dom";
import DetailsAccordionCard, { AssessmentIcon } from "./DetailsAccordionCard";

const AssessmentHistory = ({ assessmentData = [], propertyId, tenantId, propertyStatus, applicationData }) => {
  const { t } = useTranslation();
  const history = useHistory();
  const isEmployee = window.location.href.includes("employee");
  const tf = (key, fallback) => (t(key) !== key ? t(key) : fallback);

  const handleReassess = (assessment) => {
    if (["INACTIVE", "INWORKFLOW"].includes(propertyStatus?.toUpperCase())) {
      alert("This operation is not allowed as Property is in INWORKFLOW or Inactive.");
      return;
    }

    const pathname = isEmployee
      ? `/digit-ui/employee/pt/assessment-details/${propertyId}`
      : `/digit-ui/citizen/pt/property/assessment-details/${propertyId}`;

    history.replace({
      pathname,
      state: {
        Assessment: {
          ...assessment,
          assessmentDate: Date.now(),
        },
        reAssess: true,
      },
    });
  };

  const handleCancel = async (assessment) => {
    const confirmCancel = window.confirm("are you sure you want to cancel the assessment");
    if (!confirmCancel) return;

    try {
      await Digit.PTService.assessmentCancel({ Assessment: assessment }, tenantId);
      alert("Assessment cancelled successfully.");
      window.location.reload();
    } catch (error) {
      alert(error?.response?.data?.Errors?.[0]?.message || error?.message || "Failed to cancel assessment.");
    }
  };

  const formatAssessmentDate = (timestamp) => {
    if (!timestamp) return "N/A";
    const date = new Date(timestamp);
    const options = { day: "2-digit", month: "short", year: "numeric" };
    return date.toLocaleDateString("en-GB", options).replace(/ /g, "-");
  };

  const sorted = [...(assessmentData || [])].sort((a, b) => b.assessmentDate - a.assessmentDate);

  return (
    <DetailsAccordionCard title={tf("PT_ASSESSMENT_HISTORY", "Assessment History")} icon={<AssessmentIcon />} count={sorted.length}>
      {sorted.length === 0 ? (
        <div className="digit-details-empty">{tf("PT_NO_ASSESSMENTS_FOUND", "No assessments found")}</div>
      ) : (
        <div className="digit-details-list">
          {sorted.map((assessment, index) => (
            <div key={assessment?.assessmentNumber || index} className={`digit-details-list-item ${index === 0 ? "digit-details-list-item--success" : ""}`}>
              <div className="digit-details-list-item-main">
                <div className="digit-details-list-item-top">
                  <span className="digit-details-id-chip">{assessment?.assessmentNumber || "N/A"}</span>
                  {index === 0 && <span className="digit-details-current-badge">{tf("PT_LATEST", "Latest")}</span>}
                </div>
                <div className="digit-details-kv-grid digit-details-kv-grid--three">
                  <div className="digit-details-kv-item">
                    <span className="digit-details-kv-label">{tf("PT_ASSESSMENT_DATE", "Assessment Date")}</span>
                    <span className="digit-details-kv-value">{formatAssessmentDate(assessment?.assessmentDate)}</span>
                  </div>
                  <div className="digit-details-kv-item">
                    <span className="digit-details-kv-label">{tf("PT_ASSESSMENT_YEAR", "Assessment Year")}</span>
                    <span className="digit-details-kv-value">{assessment?.financialYear || "N/A"}</span>
                  </div>
                  <div className="digit-details-kv-item">
                    <span className="digit-details-kv-label">{tf("PT_ASSESSMENT_NUMBER", "Assessment Number")}</span>
                    <span className="digit-details-kv-value">{assessment?.assessmentNumber || "N/A"}</span>
                  </div>
                </div>
              </div>
              <div className="digit-details-list-item-actions">
                <button type="button" className="digit-details-btn digit-details-btn--primary" onClick={() => handleReassess(assessment)}>
                  {tf("PT_REASSESS", "Re-assess")}
                </button>
                {isEmployee && (
                  <button type="button" className="digit-details-btn digit-details-btn--danger" onClick={() => handleCancel(assessment)}>
                    {tf("CORE_COMMON_CANCEL", "Cancel")}
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </DetailsAccordionCard>
  );
};

export default AssessmentHistory;
