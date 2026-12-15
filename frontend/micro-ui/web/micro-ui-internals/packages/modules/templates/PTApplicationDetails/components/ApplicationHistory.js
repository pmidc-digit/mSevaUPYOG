import { Modal } from "@mseva/digit-ui-react-components";
import React, { useState } from "react";
import { useTranslation } from "react-i18next";
import DetailsAccordionCard, { HistoryIcon } from "./DetailsAccordionCard";

const Close = () => (
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF">
    <path d="M0 0h24v24H0V0z" fill="none" />
    <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
  </svg>
);

const CloseBtn = (props) => (
  <div className="icon-bg-secondary" onClick={props.onClick}>
    <Close />
  </div>
);

const POSITIVE_STATUSES = ["ACTIVE", "APPROVED"];
const NEGATIVE_STATUSES = ["INACTIVE", "REJECTED", "CANCELLED"];

const ApplicationHistory = ({ applicationData }) => {
  const { t } = useTranslation();
  const [showPreview, setShowPreview] = useState(false);
  const PropertyApplicationDetails = Digit?.ComponentRegistryService?.getComponent("PropertyApplicationDetails");
  const tf = (key, fallback) => (t(key) !== key ? t(key) : fallback);

  const formatDate = (timestamp) => {
    if (!timestamp) return "N/A";
    const date = new Date(timestamp);
    const options = { day: "2-digit", month: "short", year: "numeric" };
    return date.toLocaleDateString("en-GB", options).replace(/ /g, "-");
  };

  if (!applicationData) return null;

  const status = String(applicationData?.status || "");
  const statusClass = POSITIVE_STATUSES.includes(status.toUpperCase())
    ? "digit-details-status-pill--active"
    : NEGATIVE_STATUSES.includes(status.toUpperCase())
    ? "digit-details-status-pill--inactive"
    : "";

  return (
    <React.Fragment>
      <DetailsAccordionCard title={tf("PT_APPLICATION_HISTORY", "Application History")} icon={<HistoryIcon />} count={1}>
        <div className="digit-details-list">
          <div className="digit-details-list-item">
            <div className="digit-details-list-item-main">
              <div className="digit-details-list-item-top">
                <span className="digit-details-id-chip">{applicationData?.acknowldgementNumber || "N/A"}</span>
                {status && (
                  <span className={`digit-details-status-pill ${statusClass}`}>
                    <span className="digit-details-status-dot" />
                    {t(status)}
                  </span>
                )}
              </div>
              <div className="digit-details-kv-grid digit-details-kv-grid--three">
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_APPLICATION_NUMBER", "Application Number")}</span>
                  <span className="digit-details-kv-value">{applicationData?.acknowldgementNumber || "N/A"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_PROPERTY_ID_NO", "Property ID No.")}</span>
                  <span className="digit-details-kv-value">{applicationData?.propertyId || "N/A"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_APPLICATION_TYPE", "Application Type")}</span>
                  <span className="digit-details-kv-value">NEW PROPERTY</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_CREATION_DATE", "Creation Date")}</span>
                  <span className="digit-details-kv-value">{formatDate(applicationData?.auditDetails?.createdTime)}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_MOBILE_NUMBER", "Mobile Number")}</span>
                  <span className="digit-details-kv-value">{applicationData?.owners?.[0]?.mobileNumber || "N/A"}</span>
                </div>
                <div className="digit-details-kv-item">
                  <span className="digit-details-kv-label">{tf("PT_STATUS", "Status")}</span>
                  <span className="digit-details-kv-value">{status ? t(status) : "N/A"}</span>
                </div>
              </div>
            </div>
            <div className="digit-details-list-item-actions">
              <button type="button" className="digit-details-btn digit-details-btn--outline" onClick={() => setShowPreview(true)}>
                {tf("PT_VIEW_DETAIL", "View Detail")}
              </button>
            </div>
          </div>
        </div>
      </DetailsAccordionCard>

      {showPreview && PropertyApplicationDetails && (
        <Modal
          headerBarMain={<h1 className="heading-m">{tf("PT_APPLICATION_HISTORY", "Application History")}</h1>}
          headerBarEnd={<CloseBtn onClick={() => setShowPreview(false)} />}
          hideSubmit={true}
          popupStyles={{ width: "75%", zIndex: 100001 }}
          popupModuleMianStyles={{ maxHeight: "80vh", overflowY: "auto" }}
        >
          <PropertyApplicationDetails applicationNumber={applicationData?.acknowldgementNumber} propertyId={applicationData?.propertyId} />
        </Modal>
      )}
    </React.Fragment>
  );
};

export default ApplicationHistory;
