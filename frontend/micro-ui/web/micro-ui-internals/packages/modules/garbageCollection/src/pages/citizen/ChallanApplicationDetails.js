import React, { useEffect, useState } from "react";
import { Header, MultiLink, Modal, Toast } from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { useParams, useHistory } from "react-router-dom";
import { Loader } from "../../components/Loader";
import { getAcknowledgementData } from "../../utils/index";
import CHBDocument from "../../components/ChallanDocument";
import NewApplicationTimeline from "../../../../templates/ApplicationDetails/components/NewApplicationTimeline";

const getInitials = (name) => {
  if (!name || typeof name !== "string") return "GC";
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "GC";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const translateWithFallback = (t, key, fallback) => (t(key) !== key ? t(key) : fallback);

// Map an application status to the pill colour
const ACTIVE_STATUSES = ["CONNECTION_ACTIVATED", "APPROVED", "APPROVED_FOR_CONNECTION"];
const INACTIVE_STATUSES = ["REJECTED", "DISCONNECTED", "CANCELLED", "INACTIVE"];
const getStatusTone = (status) => {
  if (!status) return "pending";
  if (ACTIVE_STATUSES.includes(status)) return "active";
  if (INACTIVE_STATUSES.includes(status) || status.includes("REJECT") || status.includes("DISCONNECT")) return "inactive";
  return "pending";
};
const PENDING_PILL_STYLE = { background: "#fef3c7", color: "#92400e", border: "1px solid #fde68a" };
const EDITABLE_STATUSES = ["INITIATED", "PENDING_FOR_CITIZEN_ACTION"];

const ChallanApplicationDetails = () => {
  const { t } = useTranslation();
  const history = useHistory();
  const { acknowledgementIds, tenantId: routeTenantId } = useParams();
  const id = acknowledgementIds;
  const tenantId = routeTenantId || window.localStorage.getItem("CITIZEN.CITY");
  const [showOptions, setShowOptions] = useState(false);
  const [loader, setLoader] = useState(false);
  const [getChallanData, setChallanData] = useState();
  const [showToast, setShowToast] = useState(false);
  const [toastLabel, setToastLabel] = useState("");
  const [toastError, setToastError] = useState(false);
  const [showDiscontinueConfirm, setShowDiscontinueConfirm] = useState(false);
  const { data: storeData } = Digit.Hooks.useStore.getInitData();
  const { tenants } = storeData || {};

  const { printReceipt: printBillReceipt } = Digit.Hooks.usePrintBillReceipt({ tenantId, setLoader, t, pdfkey: "garbage-receipt" });

  const fetchChallans = async (filters) => {
    setLoader(true);
    try {
      const responseData = await Digit.GCService.search({ tenantId, filters });
      setChallanData(responseData?.GarbageConnection?.[0]);
    } catch (error) {
      // ignore: page shows nothing when search fails
    } finally {
      setLoader(false);
    }
  };

  useEffect(() => {
    if (id) fetchChallans({ applicationNumber: id });
  }, [id]);

  const workflowDetails = Digit.Hooks.useWorkflowDetails({
    tenantId: tenantId,
    id: id,
    moduleCode: getChallanData?.processInstance?.businessService || "NewGC",
    role: "EMPLOYEE",
  });

  if (workflowDetails?.data?.actionState?.nextActions && !workflowDetails.isLoading)
    workflowDetails.data.actionState.nextActions = [...workflowDetails?.data?.nextActions];

  if (workflowDetails && workflowDetails.data && !workflowDetails.isLoading) {
    workflowDetails.data.initialActionState = workflowDetails?.data?.initialActionState || { ...workflowDetails?.data?.actionState } || {};
    workflowDetails.data.actionState = { ...workflowDetails.data };
  }

  const { data: reciept_data, isLoading: recieptDataLoading } = Digit.Hooks.useRecieptSearch(
    {
      tenantId: tenantId,
      businessService: "GC.ONE_TIME_FEE",
      consumerCodes: id,
      isEmployee: false,
    },
    { enabled: id ? true : false }
  );

  const isPaid = (reciept_data?.Payments?.length || 0) > 0;

  // Fetch the pending bill only when no payment exists for this application
  const { data: billData, isLoading: billDataLoading } = Digit.Hooks.useFetchPayment(
    { tenantId, consumerCode: id, businessService: "GC.ONE_TIME_FEE" },
    { enabled: !!id && !!tenantId && !recieptDataLoading && !isPaid }
  );
  const pendingBill = !isPaid ? billData?.Bill?.[0] : null;

  const getAcknowledgement = async () => {
    setLoader(true);
    try {
      const applications = getChallanData;
      const tenantInfo = tenants.find((tenant) => tenant.code === applications.tenantId);
      const acknowldgementDataAPI = await getAcknowledgementData({ ...applications }, tenantInfo, t);
      setTimeout(() => {
        Digit.Utils.pdf.generate(acknowldgementDataAPI);
        setLoader(false);
      }, 0);
    } catch (error) {
      setLoader(false);
    }
  };

  const dowloadOptions = [
    {
      label: t("CHB_DOWNLOAD_ACK_FORM"),
      onClick: () => getAcknowledgement(),
    },
  ];

  if (isPaid && !recieptDataLoading) {
    dowloadOptions.push({
      label: t("PTR_FEE_RECIEPT"),
      onClick: () =>
        printBillReceipt({
          businessService: "GC.ONE_TIME_FEE",
          receiptNumber: id,
          rootKey: "PAYMENTS",
        }),
    });
  }

  const handleDiscontinue = async (data) => {
    setLoader(true);
    const payload = {
      GarbageConnection: {
        ...data,
        applicationType: "DISCONNECT_GARBAGE_CONNECTION",
        processInstance: {
          ...data?.processInstance,
          action: "INITIATE",
        },
      },
      disconnectRequest: true,
    };

    try {
      const response = await Digit.GCService.create(payload);
      await Digit.GCService.update({
        GarbageConnection: {
          ...response?.GarbageConnection?.[0],
          processInstance: {
            ...response?.GarbageConnection?.[0]?.processInstance,
            action: "SUBMIT_APPLICATION",
          },
        },
      });
      setLoader(false);
      setToastLabel(translateWithFallback(t, "GC_DISCONNECTION_REQUEST_SUBMITTED", "Disconnection request submitted successfully"));
      setToastError(false);
      setShowToast(true);
      setTimeout(() => {
        history.push("/digit-ui/citizen/garbagecollection/my-applications");
      }, 2000);
    } catch (error) {
      setLoader(false);
      setToastLabel(error?.response?.data?.Errors?.[0]?.message || translateWithFallback(t, "CS_SOMETHING_WENT_WRONG", "Something went wrong"));
      setToastError(true);
      setShowToast(true);
    }
  };

  const owner = getChallanData?.connectionHolders?.[0] || {};
  const applicationStatus = getChallanData?.applicationStatus;
  const statusTone = getStatusTone(applicationStatus);
  const documents = getChallanData?.documents || [];
  const payments = reciept_data?.Payments || [];
  const totalPaidAmount = payments.reduce((sum, p) => sum + (Number(p?.totalAmountPaid) || 0), 0);
  const isPendingForPayment = applicationStatus === "PENDING_FOR_PAYMENT";
  const amountDue = Number(pendingBill?.totalAmount) || 0;
  const showAmountDue = isPendingForPayment && !isPaid;
  const showPayButton = showAmountDue && amountDue > 0;
  const formatDate = (epoch) => (epoch ? new Date(epoch).toLocaleDateString("en-GB") : null);
  const canEdit = EDITABLE_STATUSES.includes(applicationStatus);
  const canDiscontinue = applicationStatus == "CONNECTION_ACTIVATED" && getChallanData?.status == "Active";

  const renderKV = (label, value, full = false) => (
    <div className={`digit-details-kv-item ${full ? "digit-details-kv-item--full" : ""}`}>
      <span className="digit-details-kv-label">{label}</span>
      <span className="digit-details-kv-value">{value || t("CS_NA")}</span>
    </div>
  );

  return (
    <React.Fragment>
      <div className="fullwidth">
        <div className="cardHeaderWithOptions ral-app-details-header" style={{ maxWidth: "100%" }}>
          <Header className="ral-header-32">{t("GC_APPLICATION_DETAILS")}</Header>
          {getChallanData && dowloadOptions.length > 0 && (
            <MultiLink
              className="multilinkWrapper"
              onHeadClick={() => setShowOptions(!showOptions)}
              displayOptions={showOptions}
              options={dowloadOptions}
            />
          )}
        </div>

        {getChallanData && (
          <div className="digit-details-page">
            {/* Hero Summary Card */}
            <div className="digit-details-hero">
              <div className="digit-details-hero-left">
                <div className="digit-details-avatar">{getInitials(owner?.name)}</div>
                <div className="digit-details-hero-meta">
                  <div className="digit-details-name-row">
                    <h2 className="digit-details-name">{owner?.name || t("CS_NA")}</h2>
                    {applicationStatus && (
                      <span
                        className={`digit-details-status-pill ${
                          statusTone === "active"
                            ? "digit-details-status-pill--active"
                            : statusTone === "inactive"
                            ? "digit-details-status-pill--inactive"
                            : ""
                        }`}
                        style={statusTone === "pending" ? PENDING_PILL_STYLE : undefined}
                      >
                        <span className="digit-details-status-dot" />
                        {t(applicationStatus)}
                      </span>
                    )}
                  </div>
                  <div className="digit-details-sub-row">
                    <span className="digit-details-id-chip">
                      {t("APPLICATION_NUMBER")}: {getChallanData?.applicationNo || t("CS_NA")}
                    </span>
                    {getChallanData?.connectionNo && (
                      <span className="digit-details-id-chip">
                        {translateWithFallback(t, "GC_CONNECTION_NUMBER", "Connection No")}: {getChallanData.connectionNo}
                      </span>
                    )}
                    {owner?.mobileNumber && (
                      <span>
                        {t("CORE_COMMON_PROFILE_MOBILE_NUMBER")}: +91 {owner.mobileNumber}
                      </span>
                    )}
                  </div>
                </div>
              </div>

              {(canEdit || canDiscontinue || showAmountDue || isPaid) && (
                <div className="digit-details-hero-actions">
                  {canEdit && (
                    <button
                      type="button"
                      className="digit-details-btn digit-details-btn--primary"
                      onClick={() => history.push(`/digit-ui/citizen/garbagecollection/create-application/${getChallanData?.applicationNo}`)}
                    >
                      {t("COMMON_EDIT")}
                    </button>
                  )}
                  {(showAmountDue || isPaid) && (
                    <div style={{ display: "flex", flexDirection: "column", lineHeight: 1.2 }}>
                      <span className="digit-details-kv-label">
                        {isPaid
                          ? translateWithFallback(t, "GC_TOTAL_AMOUNT_PAID", "Total Amount Paid")
                          : translateWithFallback(t, "PAYMENT_CS_TOTAL_AMOUNT_DUE", "Total Amount Due")}
                      </span>
                      <strong style={{ fontSize: "1.5rem", fontWeight: 700, color: "#0f172a" }}>
                        ₹ {Number(isPaid ? totalPaidAmount : amountDue).toLocaleString("en-IN")}
                      </strong>
                    </div>
                  )}
                  {showPayButton && (
                    <button
                      type="button"
                      className="digit-details-btn digit-details-btn--success"
                      onClick={() => history.push(`/digit-ui/citizen/payment/collect/GC.ONE_TIME_FEE/${id}/${tenantId}?tenantId=${tenantId}`)}
                    >
                      {translateWithFallback(t, "CS_APPLICATION_DETAILS_MAKE_PAYMENT", "Pay Now")}
                    </button>
                  )}
                  {canDiscontinue && (
                    <button
                      type="button"
                      className="digit-details-btn digit-details-btn--danger"
                      onClick={() => setShowDiscontinueConfirm(true)}
                      disabled={loader}
                    >
                      {t("GC_DISCONTINUE_SERVICE")}
                    </button>
                  )}
                </div>
              )}
            </div>

            {/* Owner & Connection Details */}
            <div className="digit-details-grid-two">
              <div className="digit-details-card">
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{t("GC_OWNER_DETAILS")}</h3>
                </div>
                <div className="digit-details-kv-grid">
                  {renderKV(t("CORE_COMMON_NAME"), owner?.name)}
                  {renderKV(t("CORE_COMMON_PROFILE_MOBILE_NUMBER"), owner?.mobileNumber)}
                  {renderKV(t("CORE_EMAIL_ID"), owner?.emailId)}
                  {renderKV(t("PTR_ADDRESS"), owner?.permanentAddress, true)}
                </div>
              </div>

              <div className="digit-details-card">
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{t("GC_CONNECTION_DETAILS")}</h3>
                </div>
                <div className="digit-details-kv-grid">
                  {renderKV(t("APPLICATION_NUMBER"), getChallanData?.applicationNo)}
                  {renderKV(t("Connection Number"), getChallanData?.connectionNo)}
                  {renderKV(t("ACTION_TEST_APPLICATION_STATUS"), applicationStatus && t(applicationStatus))}
                  {renderKV(t("GC_FREQUENCY"), getChallanData?.frequency)}
                  {renderKV(t("GC_WASTE_TYPE"), getChallanData?.typeOfWaste)}
                </div>
              </div>
            </div>

            {/* Property Details */}
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("PT_DETAILS")}</h3>
              </div>
              <div className="digit-details-kv-grid digit-details-kv-grid--three">
                {renderKV(t("NDC_MSG_PROPERTY_LABEL"), getChallanData?.propertyId)}
                {renderKV(t("NDC_MSG_PROPERTY_TYPE_LABEL"), getChallanData?.propertyType)}
                {renderKV(t("PDF_STATIC_LABEL_WS_CONSOLIDATED_ACKNOWELDGMENT_PLOT_SIZE"), getChallanData?.plotSize)}
                {renderKV(t("Rented"), getChallanData?.additionalDetails?.isRented ? "Yes" : "No")}
                {renderKV(t("Amount"), getChallanData?.additionalDetails?.defAmount)}
                {renderKV(t("GC_LOCATION"), getChallanData?.location, true)}
              </div>
            </div>

            {/* Payment Details */}
            {payments.length > 0 && (
              <div className="digit-details-card">
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{translateWithFallback(t, "GC_PAYMENT_DETAILS", "Payment Details")}</h3>
                  {payments.length > 1 && <span className="digit-details-count-badge">{payments.length}</span>}
                </div>
                {payments.map((payment, index) => {
                  const detail = payment?.paymentDetails?.[0] || {};
                  return (
                    <div
                      key={payment?.id || index}
                      className="digit-details-kv-grid digit-details-kv-grid--three"
                      style={index > 0 ? { marginTop: "16px", paddingTop: "16px", borderTop: "1px solid #e2e8f0" } : undefined}
                    >
                      {renderKV(translateWithFallback(t, "GC_RECEIPT_NUMBER", "Receipt Number"), detail?.receiptNumber)}
                      {renderKV(translateWithFallback(t, "GC_RECEIPT_DATE", "Receipt Date"), formatDate(detail?.receiptDate || payment?.transactionDate))}
                      {renderKV(
                        translateWithFallback(t, "GC_AMOUNT_PAID", "Amount Paid"),
                        payment?.totalAmountPaid != null ? `₹ ${payment.totalAmountPaid}` : null
                      )}
                      {renderKV(translateWithFallback(t, "GC_PAYMENT_MODE", "Payment Mode"), payment?.paymentMode && t(payment.paymentMode))}
                      {renderKV(translateWithFallback(t, "GC_TRANSACTION_NUMBER", "Transaction Number"), payment?.transactionNumber)}
                      {renderKV(translateWithFallback(t, "GC_PAYMENT_STATUS", "Payment Status"), payment?.paymentStatus && t(payment.paymentStatus))}
                      {renderKV(translateWithFallback(t, "GC_PAID_BY", "Paid By"), payment?.paidBy || payment?.payerName)}
                      {renderKV(translateWithFallback(t, "GC_PAYER_MOBILE", "Payer Mobile Number"), payment?.mobileNumber)}
                    </div>
                  );
                })}
              </div>
            )}

            {/* Bill Details (shown when application is not yet paid) */}
            {pendingBill && (
              <div className="digit-details-card">
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{translateWithFallback(t, "GC_BILL_DETAILS", "Bill Details")}</h3>
                  <span className="digit-details-status-pill" style={PENDING_PILL_STYLE}>
                    <span className="digit-details-status-dot" />
                    {translateWithFallback(t, "GC_PAYMENT_PENDING", "Payment Pending")}
                  </span>
                </div>
                <div className="digit-details-kv-grid digit-details-kv-grid--three">
                  {renderKV(translateWithFallback(t, "GC_BILL_NUMBER", "Bill Number"), pendingBill?.billNumber)}
                  {renderKV(translateWithFallback(t, "GC_BILL_DATE", "Bill Date"), formatDate(pendingBill?.billDate))}
                  {renderKV(translateWithFallback(t, "GC_BILL_EXPIRY_DATE", "Due Date"), formatDate(pendingBill?.billDetails?.[0]?.expiryDate))}
                  {(pendingBill?.billDetails?.[0]?.billAccountDetails || [])
                    .filter((item) => Number(item?.amount) !== 0)
                    .map((item, idx) => (
                      <React.Fragment key={item?.id || idx}>{renderKV(t(item?.taxHeadCode), `₹ ${item?.amount}`)}</React.Fragment>
                    ))}
                  {renderKV(
                    translateWithFallback(t, "GC_TOTAL_AMOUNT_DUE", "Total Amount Due"),
                    pendingBill?.totalAmount != null ? `₹ ${pendingBill.totalAmount}` : null
                  )}
                </div>
              </div>
            )}

            {/* Documents */}
            <div className="digit-details-card">
              <div className="digit-details-card-header">
                <h3 className="digit-details-card-title">{t("CS_COMMON_DOCUMENTS")}</h3>
                {documents.length > 0 && <span className="digit-details-count-badge">{documents.length}</span>}
              </div>
              {documents.length > 0 ? (
                <div className="digit-details-docs">
                  {documents.map((doc, index) => (
                    <div className="digit-details-doc-card" key={index}>
                      <CHBDocument value={documents} Code={doc?.documentType} index={index} />
                      <p className="digit-details-doc-name">{t(doc?.documentType)}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="digit-details-kv-value" style={{ color: "#64748b" }}>
                  {t("CS_NO_DOCUMENTS_UPLOADED")}
                </div>
              )}
            </div>
          </div>
        )}

        <NewApplicationTimeline workflowDetails={workflowDetails} t={t} />
      </div>

      {showDiscontinueConfirm && (
        <Modal
          headerBarMain={<h1 className="heading-m">{translateWithFallback(t, "GC_DISCONTINUE_SERVICE", "Discontinue Service")}</h1>}
          headerBarEnd={
            <div className="icon-bg-secondary" onClick={() => setShowDiscontinueConfirm(false)} style={{ cursor: "pointer" }}>
              <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF" width="24" height="24">
                <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
              </svg>
            </div>
          }
          actionCancelLabel={translateWithFallback(t, "CS_COMMON_CANCEL", "Cancel")}
          actionCancelOnSubmit={() => setShowDiscontinueConfirm(false)}
          actionSaveLabel={translateWithFallback(t, "CS_COMMON_CONFIRM", "Confirm")}
          actionSaveOnSubmit={() => {
            setShowDiscontinueConfirm(false);
            handleDiscontinue(getChallanData);
          }}
          isDisabled={loader}
        >
          <div style={{ padding: "16px 0", fontSize: "16px", lineHeight: 1.5 }}>
            {translateWithFallback(
              t,
              "GC_DISCONTINUE_CONFIRM_MESSAGE",
              `Are you sure you want to discontinue the garbage collection connection${
                getChallanData?.connectionNo ? ` ${getChallanData.connectionNo}` : ""
              }? This action cannot be undone.`
            )}
          </div>
        </Modal>
      )}

      {showToast && <Toast isDleteBtn={true} error={toastError} label={toastLabel} onClose={() => setShowToast(false)} />}

      {(loader || recieptDataLoading || (billDataLoading && !isPaid && !!id) || workflowDetails?.isLoading) && <Loader page={true} />}
    </React.Fragment>
  );
};

export default ChallanApplicationDetails;
