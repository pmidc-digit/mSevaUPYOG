import React from "react";
import { useTranslation } from "react-i18next";
import { processPTPayment } from "./ptPaymentProcessor";
import DetailsAccordionCard, { PaymentIcon } from "./DetailsAccordionCard";

const DownloadIcon = () => (
  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
    <polyline points="7 10 12 15 17 10" />
    <line x1="12" y1="15" x2="12" y2="3" />
  </svg>
);

const PaymentHistory = ({ payments, assessmentData = null, applicationData = null }) => {
  const { t } = useTranslation();
  const tf = (key, fallback) => (t(key) !== key ? t(key) : fallback);

  const formatDate = (epoch) => {
    if (!epoch) return "N/A";
    const date = new Date(epoch);
    const day = String(date.getDate()).padStart(2, "0");
    const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
    return `${day}-${months[date.getMonth()]}-${date.getFullYear()}`;
  };

  const handleDownloadReceipt = async (payment) => {
    try {
      const tenantId = payment?.tenantId || Digit.ULBService.getCurrentTenantId();
      const businessService = payment?.paymentDetails?.[0]?.businessService || "PT";
      const receiptNo = payment.paymentDetails?.[0]?.receiptNumber || payment.receiptNumber;

      // Process PT payment with assessment and application data if provided
      let receiptPTData = null;
      if (businessService === "PT" && applicationData && assessmentData) {
        receiptPTData = processPTPayment(payment, applicationData, assessmentData);
      }

      // 1. Fetch latest payment details from /collection-services/payments/{businessService}/_search
      const searchResponse = await Digit.PaymentService.getReciept(tenantId, businessService, { receiptNumbers: receiptNo });

      // Use receiptPTData for PT, otherwise use searchResponse
      const latestPayment = businessService === "PT" ? receiptPTData || payment : searchResponse?.Payments?.[0] || payment;

      // 2. Generate PDF using the fetched payment object
      let pdfKey = "consolidatedreceipt";
      if (businessService === "PT") {
        pdfKey = "property-receipt";
      } else if (businessService === "TL") {
        pdfKey = "tl-receipt";
      }

      const response = await Digit.PaymentService.generatePdf(tenantId, { Payments: [latestPayment] }, pdfKey);
      const fileStoreId = response?.filestoreIds?.[0];

      if (fileStoreId) {
        const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: fileStoreId });
        window.open(fileStore[fileStoreId], "_blank");
      } else {
        alert("NO File Found against this ID");
      }
    } catch (error) {}
  };

  const list = payments || [];

  return (
    <DetailsAccordionCard id="payment-history" title={tf("PT_PAYMENT_HISTORY", "Payment History")} icon={<PaymentIcon />} count={list.length}>
      {list.length === 0 ? (
        <div className="digit-details-empty">{tf("PT_NO_PAYMENTS_FOUND", "No Payments found")}</div>
      ) : (
        <div className="digit-details-list">
          {list.map((payment, index) => {
            const receiptNo = payment.paymentDetails?.[0]?.receiptNumber || payment.receiptNumber || "N/A";
            const amountPaid = payment.totalAmountPaid !== undefined ? payment.totalAmountPaid : payment.amount !== undefined ? payment.amount : "0";
            const rawStatus = payment.paymentStatus || "N/A";
            const status = rawStatus === "DEPOSITED" ? "Deposited" : rawStatus === "SUCCESSFUL" ? "Successful" : rawStatus;
            const isSuccess = ["DEPOSITED", "SUCCESSFUL"].includes(rawStatus);
            const paymentDate = payment.transactionDate || payment.paymentDetails?.[0]?.receiptDate || payment.receiptDate;
            const billNo = payment.paymentDetails?.[0]?.bill?.billNumber || "N/A";
            const billDetails = payment.paymentDetails?.[0]?.bill?.billDetails?.[0];
            const billPeriodStr =
              billDetails?.fromPeriod && billDetails?.toPeriod ? `${formatDate(billDetails.fromPeriod)} to ${formatDate(billDetails.toPeriod)}` : "N/A";

            return (
              <div key={payment.id || index} className={`digit-details-list-item ${isSuccess ? "digit-details-list-item--success" : ""}`}>
                <div className="digit-details-list-item-main">
                  <div className="digit-details-list-item-top">
                    <span className="digit-details-id-chip">
                      {tf("PT_RECEIPT_NO", "Receipt No")}: {receiptNo}
                    </span>
                    <span
                      className={`digit-details-status-pill ${
                        isSuccess ? "digit-details-status-pill--active" : rawStatus === "CANCELLED" ? "digit-details-status-pill--inactive" : ""
                      }`}
                    >
                      <span className="digit-details-status-dot" />
                      {t(status)}
                    </span>
                    <span className="digit-details-amount">₹ {amountPaid}</span>
                  </div>
                  <div className="digit-details-kv-grid digit-details-kv-grid--three">
                    <div className="digit-details-kv-item">
                      <span className="digit-details-kv-label">{tf("PT_PAYMENT_DATE", "Payment Date")}</span>
                      <span className="digit-details-kv-value">{formatDate(paymentDate)}</span>
                    </div>
                    <div className="digit-details-kv-item">
                      <span className="digit-details-kv-label">{tf("PT_BILL_NO", "Bill No.")}</span>
                      <span className="digit-details-kv-value">{billNo}</span>
                    </div>
                    <div className="digit-details-kv-item">
                      <span className="digit-details-kv-label">{tf("PT_BILL_PERIOD", "Bill Period")}</span>
                      <span className="digit-details-kv-value">{billPeriodStr}</span>
                    </div>
                  </div>
                </div>
                <div className="digit-details-list-item-actions">
                  <button type="button" className="digit-details-btn digit-details-btn--primary" onClick={() => handleDownloadReceipt(payment)}>
                    <DownloadIcon />
                    {tf("PT_DOWNLOAD_RECEIPT", "Download Receipt")}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </DetailsAccordionCard>
  );
};

export default PaymentHistory;
