import React, { useEffect, useState } from "react";
import { RadioButtons, FormComposer, Dropdown, CardSectionHeader, Loader, Toast, Card, Header } from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { useHistory, useParams, useRouteMatch, useLocation } from "react-router-dom";
import { useQueryClient } from "react-query";
import { useCashPaymentDetails } from "./ManualReciept";
import { useCardPaymentDetails } from "./card";
import { useChequeDetails } from "./cheque";
import { useDdDetails } from "./dd";
import { useNEFTDetails } from "./neft";
import { useRTGSDetails } from "./rtgs";
import { usePostalDetails } from "./postalOrder";
import { useQRDetails } from "./qrCode";
import isEqual from "lodash/isEqual";
import { BillDetailsFormConfig } from "./Bill-details/billDetails";

export const CollectPayment = (props) => {
  // const { formData, addParams } = props;
  const { workflow: ModuleWorkflow, IsDisconnectionFlow } = Digit.Hooks.useQueryParams();
  const { t } = useTranslation();
  const history = useHistory();
  const queryClient = useQueryClient();

  const { path: currentPath } = useRouteMatch();
  let { consumerCode, businessService } = useParams();

  // Update businessService to uppercase if it's "pt"
  if (businessService?.toLowerCase() === "pt") {
    businessService = "PT";
  }

  const isFireNocPayment = businessService === "FIRENOC";


  const tenantId = Digit.ULBService.getCurrentTenantId();
  // For FireNOC, verify the application exists before fetching the bill
  const {
    isLoading: isFireNOCLoading,
    isFetched: fireNOCFetched,
    isError: fireNOCError,
    data: fireNOC,
  } = Digit.Hooks.firenoc.useFIRENOCApplicationDetails({
    tenantId,
    applicationNumber: isFireNocPayment ? consumerCode : null,
  });
  const fireNOCNotFound = isFireNocPayment && (fireNOCError || (fireNOCFetched && !fireNOC));
  const canFetchBill = !isFireNocPayment || !!fireNOC;
  const location = useLocation();
  const search = useLocation().search;
  if (window.location.href.includes("ISWSAPP")) consumerCode = new URLSearchParams(search).get("applicationNumber");
  if (window.location.href.includes("ISWSCON") || ModuleWorkflow === "WS") consumerCode = decodeURIComponent(consumerCode);

  const { data: paymentdetails, isLoading } = Digit.Hooks.useFetchPayment(
    { tenantId: tenantId, consumerCode, businessService },
    { enabled: canFetchBill }
  );
  const bill = paymentdetails?.Bill ? paymentdetails?.Bill[0] : {};



  const { data: applicationData } = Digit.Hooks.fsm.useSearch(
    tenantId,
    { applicationNos: consumerCode },
    { staleTime: Infinity, enabled: businessService?.toUpperCase()?.includes("FSM") ? true : false }
  );

  const advanceBill = applicationData?.advanceAmount;

  // const { data: applicationData } = Digit.Hooks.fsm.useSearch(tenantId, { applicationNos: consumerCode }, { staleTime: Infinity });
  // const advanceBill = applicationData?.advanceAmount;

  // const { isLoading: storeLoading, data: store } = Digit.Services.useStore({
  //   stateCode: props.stateCode,
  //   moduleCode: businessService.split(".")[0],
  //   language: Digit.StoreData.getCurrentLanguage(),
  // });
  const [formState, setFormState] = useState({});
  const { cardConfig } = useCardPaymentDetails(props, t);
  const { chequeConfig } = useChequeDetails(props, t);
  const { cashConfig } = useCashPaymentDetails(props, t);
  const { ddConfig } = useDdDetails(props, t);
  const { neftConfig } = useNEFTDetails(props, t);
  const { rtgsConfig } = useRTGSDetails(props, t);
  const { postalOrderConfig } = usePostalDetails(props, t);
  const { qrConfig } = useQRDetails(props, t);

  const [toast, setToast] = useState(null);

  const isChallanGeneration = location.pathname.includes("Challan_Generation");
  const isPetService = location.pathname.includes("pet-services");
  const isRentLease = location.pathname.includes("rl-services");
  const paymentAmountOptions = [
    { code: "FULL_AMOUNT", label: t("CS_PAYMENT_FULL_AMOUNT") },
    { code: "CUSTOM_AMOUNT", label: t("CS_PAYMENT_CUSTOM_AMOUNT") },
  ];
  const [selectedPaymentAmountType, setSelectedPaymentAmountType] = useState(paymentAmountOptions[0]);



  useEffect(() => {
    if (paymentdetails?.Bill && paymentdetails.Bill.length === 0) {
      setToast({ key: "error", action: "CS_BILL_NOT_FOUND" });
    }
  }, [paymentdetails]);

  useEffect(() => {
    if (!fireNOCNotFound) return;
    setToast({ key: "error", action: "FIRENOC_APPLICATION_NOT_FOUND" });
    const timer = setTimeout(() => history.replace("/digit-ui/employee/firenoc/search/application"), 3000);
    return () => clearTimeout(timer);
  }, [fireNOCNotFound]);

  const defaultPaymentModes = [
    { code: "CASH", label: t("COMMON_MASTERS_PAYMENTMODE_CASH") },
    { code: "CHEQUE", label: t("COMMON_MASTERS_PAYMENTMODE_CHEQUE") },
    ...(!(isChallanGeneration || isPetService) ? [{ code: "CARD", label: t("COMMON_MASTERS_PAYMENTMODE_CREDIT/DEBIT CARD") }] : []),
    { code: "DD", label: "Demand Draft" },
    ...(isChallanGeneration || isPetService ? [{ code: "ONLINE", label: "Online" }] : []),
    ...(!(isChallanGeneration || isPetService) ? [{ code: "OFFLINE_NEFT", label: "NEFT" }] : []),
    ...(!(isChallanGeneration || isPetService) ? [{ code: "OFFLINE_RTGS", label: "RTGS" }] : []),
    ...(!(isChallanGeneration || isPetService) ? [{ code: "POSTAL_ORDER", label: "Postal Order" }] : []),
    ...(!(isChallanGeneration || isPetService) ? [{ code: "QR_CODE", label: "QR Code" }] : []),
    // ...(isRentLease ? [{ code: "Advance", label: "Advance" }] : []),
  ];

  const formConfigMap = {
    CHEQUE: chequeConfig,
    CARD: cardConfig,
    DD: ddConfig,
    OFFLINE_NEFT: neftConfig,
    OFFLINE_RTGS: rtgsConfig,
    POSTAL_ORDER: postalOrderConfig,
    QR_CODE: qrConfig,
  };

  useEffect(() => {
    props.setLink(t("PAYMENT_COLLECT_LABEL"));
  }, []);

  const getPaymentModes = () => defaultPaymentModes;
  const paidByMenu = [
    { code: "OWNER", name: t("COMMON_OWNER") },
    { code: "OTHER", name: t("COMMON_OTHER") },
  ];
  const [selectedPaymentMode, setPaymentMode] = useState(formState?.selectedPaymentMode || getPaymentModes()[0]);
  const [selectedPaidBy, setselectedPaidBy] = useState(formState?.paidBy || { code: "OWNER", name: t("COMMON_OWNER") });

  const onSubmit = async (data) => {
    if (data?.paymentMode?.code == "ONLINE") {
      history.push(`/digit-ui/employee/payment/challan/collect/${businessService}/${consumerCode}/${tenantId}?tenantId=${tenantId}`);
      return;
    }
    if (isFireNocPayment && !isFireNOCLoading && (!fireNOC?.fireNOCDetails || Object.keys(fireNOC.fireNOCDetails).length === 0)) {
      alert("No application details found");
      return;
    }

    bill.totalAmount = Math.round(bill.totalAmount);
    data.paidBy = data.paidBy.code;

    const isCustomPaymentAmount = data?.paymentAmountType?.code === "CUSTOM_AMOUNT";
    const customPaymentAmount = Number(data?.customPaymentAmount);
    const totalAmountPaid = isCustomPaymentAmount ? customPaymentAmount : data?.amount?.amount || bill.totalAmount;
    const isAdvancePayment = data?.paymentMode?.code === "Advance";

    if (isCustomPaymentAmount && (!Number.isFinite(customPaymentAmount) || customPaymentAmount <= 0)) {
      alert("Please enter a valid custom amount");
      return;
    }

    if (isAdvancePayment && totalAmountPaid <= bill.totalAmount) {
      alert(`Advance amount must be greater than ₹${bill.totalAmount}`);
      return;
    }

    if (
      BillDetailsFormConfig({ consumerCode, businessService }, t)[
        ModuleWorkflow ? (businessService === "SW" && ModuleWorkflow === "WS" ? businessService : ModuleWorkflow) : businessService
      ] &&
      !data?.amount?.paymentAllowed
    ) {
      let action =
        data?.amount?.error === "CS_CANT_PAY_BELOW_MIN_AMOUNT"
          ? t(data?.amount?.error) + "- " + data?.amount?.minAmountPayable
          : t(data?.amount?.error);

      setToast({
        key: "error",
        action,
      });
      return;
    }

    const { ManualRecieptDetails, paymentModeDetails, ...rest } = data;
    const { errorObj, ...details } = paymentModeDetails || {};

    // let setPaymentMode;

    // if (data.paymentMode.code == "Advance") {
    //   setPaymentMode = "CASH";
    // } else {
    //   setPaymentMode = data.paymentMode.code;
    // }

    let recieptRequest = {
      Payment: {
        mobileNumber: data.payerMobile,
        paymentDetails: [
          {
            businessService,
            billId: bill.id,
            totalDue: bill.totalAmount,
            totalAmountPaid,
          },
        ],
        tenantId: bill.tenantId,
        totalDue: bill.totalAmount,
        totalAmountPaid,
        paymentMode: data?.paymentMode?.code == "Advance" ? "CASH" : data?.paymentMode?.code,
        payerName: data.payerName,
        paidBy: data.paidBy,
      },
    };
    if (
      advanceBill !== null &&
      (applicationData?.applicationStatus === "PENDING_APPL_FEE_PAYMENT" ||
        applicationData?.applicationStatus === "PENDING_APPL_FEE_PAYMENT_CITIZEN") &&
      !applicationData.paymentPreference
    ) {
      (recieptRequest.Payment.paymentDetails[0].totalAmountPaid = advanceBill),
        (recieptRequest.Payment.totalAmountPaid = advanceBill),
        (recieptRequest.Payment.totalDue = bill.totalAmount);
    }

    if (data.ManualRecieptDetails.manualReceiptDate) {
      recieptRequest.Payment.paymentDetails[0].manualReceiptDate = new Date(ManualRecieptDetails.manualReceiptDate).getTime();
    }
    if (data.ManualRecieptDetails.manualReceiptNumber) {
      recieptRequest.Payment.paymentDetails[0].manualReceiptNumber = ManualRecieptDetails.manualReceiptNumber;
    }
    // recieptRequest.Payment.paymentMode = data?.paymentMode?.code;

    if (data.paymentModeDetails) {
      recieptRequest.Payment = { ...recieptRequest.Payment, ...details };
      delete recieptRequest.Payment.paymentModeDetails;
      if (data.paymentModeDetails.errorObj) {
        const errors = data.paymentModeDetails.errorObj;
        const messages = Object.keys(errors)
          .map((e) => t(errors[e]))
          .join();
        if (messages) {
          setToast({ key: "error", action: `${messages} ${t("ES_ERROR_REQUIRED")}` });
          setTimeout(() => setToast(null), 5000);
          return;
        }
      }
      if (data.errorMsg) setToast({ key: "error", action: t(errorMsg) });

      recieptRequest.Payment.instrumentDate = new Date(recieptRequest?.Payment?.instrumentDate).getTime();
      recieptRequest.Payment.transactionNumber = data.paymentModeDetails.transactionNumber;
    }

    if (data?.paymentModeDetails?.transactionNumber) {
      if (data.paymentModeDetails.transactionNumber !== data.paymentModeDetails.reTransanctionNumber && ["CARD"].includes(data.paymentMode.code)) {
        setToast({ key: "error", action: t("ERR_TRASACTION_NUMBERS_DONT_MATCH") });
        setTimeout(() => setToast(null), 5000);
        return;
      }
      delete recieptRequest.Payment.last4Digits;
      delete recieptRequest.Payment.reTransanctionNumber;
    }

    if (
      recieptRequest.Payment?.instrumentNumber?.length &&
      recieptRequest.Payment?.instrumentNumber?.length < 6 &&
      recieptRequest?.Payment?.paymentMode === "CHEQUE"
    ) {
      setToast({ key: "error", action: t("ERR_CHEQUE_NUMBER_LESS_THAN_6") });
      setTimeout(() => setToast(null), 5000);
      return;
    }

    try {
      const resposne = await Digit.PaymentService.createReciept(tenantId, recieptRequest);
      queryClient.invalidateQueries();
      history.push(
        IsDisconnectionFlow
          ? `${props.basePath}/success/${businessService}/${resposne?.Payments[0]?.paymentDetails[0]?.receiptNumber.replace(/\//g, "%2F")}/${
              resposne?.Payments[0]?.paymentDetails[0]?.bill?.consumerCode
            }?IsDisconnectionFlow=${IsDisconnectionFlow}`
          : `${props.basePath}/success/${businessService}/${resposne?.Payments[0]?.paymentDetails[0]?.receiptNumber.replace(/\//g, "%2F")}/${
              resposne?.Payments[0]?.paymentDetails[0]?.bill?.consumerCode
            }?IsDisconnectionFlow=${IsDisconnectionFlow}`
      );
    } catch (error) {
      setToast({ key: "error", action: error?.response?.data?.Errors?.map((e) => t(e.code)) })?.join(" , ");
      setTimeout(() => setToast(null), 5000);
      return;
    }
  };

  useEffect(() => {
    document?.getElementById("paymentInfo")?.scrollIntoView({ behavior: "smooth" });
    document?.querySelector("#paymentInfo + .label-field-pair input")?.focus();
  }, [selectedPaymentMode]);

  let config = [
    {
      head: !ModuleWorkflow && businessService !== "TL" ? t("COMMON_PAYMENT_HEAD") : "",
      body: [
        {
          label: t("PAY_TOTAL_AMOUNT"),
          populators: <CardSectionHeader style={{ marginBottom: 0, textAlign: "right" }}> {`₹ ${bill?.totalAmount}`} </CardSectionHeader>,
        },
      ],
    },
    {
      head: t("PAYMENT_PAID_BY_HEAD"),
      body: [
        {
          label: t("PAYMENT_PAID_BY_LABEL"),
          isMandatory: true,
          type: "custom",
          populators: {
            name: "paidBy",
            customProps: { t, isMendatory: true, option: paidByMenu, optionKey: "name" },
            component: (props, customProps) => (
              <Dropdown
                {...customProps}
                selected={props.value}
                select={(d) => {
                  if (d.name == paidByMenu[0].name) {
                    props.setValue("payerName", bill?.payerName);
                    // SM-1953: commenting to resolve showing mobile number when selecting the owner option
                    // props.setValue("payerMobile", bill?.mobileNumber);
                  } else {
                    props.setValue("payerName", "");
                    props.setValue("payerMobile", "");
                  }
                  props.onChange(d);
                  setselectedPaidBy(d);
                }}
              />
            ),
            defaultValue: formState?.paidBy || paidByMenu[0],
          },
        },
        {
          label: t("PAYMENT_PAYER_NAME_LABEL"),
          isMandatory: true,
          disable: selectedPaidBy?.code === "OWNER" && (bill?.payerName || formState?.payerName) ? true : false,
          type: "text",
          populators: {
            name: "payerName",
            validation: {
              required: true,
              pattern: /^[A-Za-z]/,
            },
            error: t("PAYMENT_INVALID_NAME"),
            defaultValue: bill?.payerName || formState?.payerName || "",
            className: "payment-form-text-input-correction",
          },
        },
        {
          label: t("PAYMENT_PAYER_MOB_LABEL"),
          isMandatory: true,
          type: "text",
          populators: {
            name: "payerMobile",
            validation: {
              required: true,
              pattern: /^[6-9]\d{9}$/,
            },
            error: t("CORE_COMMON_APPLICANT_MOBILE_NUMBER_INVALID"),
            defaultValue: bill?.mobileNumber || formState?.mobileNumber || "",
            className: "payment-form-text-input-correction",
          },
        },
      ],
    },
    ...(isRentLease
      ? [
          {
            head: "Amount to be paid",
            body: [
              {
                label: "Amount to be paid",
                type: "custom",
                populators: {
                  name: "paymentAmountType",
                  customProps: {
                    options: paymentAmountOptions,
                    optionsKey: "label",
                    style: { display: "flex", flexWrap: "wrap", gap: "40px" },
                    innerStyles: { display: "flex", justifyContent: "center", alignItems: "center" },
                  },
                  defaultValue: paymentAmountOptions[0],
                  component: (props, customProps) => (
                    <RadioButtons
                      style={{ display: "flex" }}
                      selectedOption={props.value || selectedPaymentAmountType}
                      onSelect={(option) => {
                        props.onChange(option);
                        setSelectedPaymentAmountType(option);
                      }}
                      {...customProps}
                    />
                  ),
                },
              },
              ...(selectedPaymentAmountType?.code === "CUSTOM_AMOUNT"
                ? [
                    {
                      label: t("CS_COMMON_PAYMENT_AMOUNT"),
                      isMandatory: true,
                      type: "number",
                      populators: {
                        name: "customPaymentAmount",
                        componentInFront: "₹",
                        placeholder: t("CS_COMMON_PAYMENT_AMOUNT"),
                        min: "1",
                        step: "1",
                        validation: {
                          required: true,
                          min: 1,
                        },
                        error: "ES_ERROR_REQUIRED",
                      },
                    },
                  ]
                : []),
            ],
          },
        ]
      : []),
    {
      head: t("PAYMENT_MODE_HEAD"),
      body: [
        {
          label: t("PAYMENT_MODE_LABEL"),
          type: "custom",
          populators: {
            name: "paymentMode",
            customProps: {
              options: getPaymentModes(),
              optionsKey: "label",
              style: { display: "flex", flexWrap: "wrap", gap: "15px" },
              innerStyles: { display: "flex", justifyContent: "center", alignItems: "center" },
            },
            defaultValue: formState?.paymentMode || getPaymentModes()[0],
            component: (props, customProps) => (
              <RadioButtons
                selectedOption={props.value}
                onSelect={(d) => {
                  props.onChange(d);
                }}
                {...customProps}
              />
            ),
          },
        },
      ],
    },
  ];

  const getDefaultValues = () => ({
    payerName: bill?.payerName || formState?.payerName || "",
  });



  const getFormConfig = () => {
    const isGCService = businessService?.startsWith("GC");

    if (
      BillDetailsFormConfig({ consumerCode, businessService }, t)[
        ModuleWorkflow ? (businessService === "SW" && ModuleWorkflow === "WS" ? businessService : ModuleWorkflow) : businessService
      ] ||
      ModuleWorkflow ||
      businessService === "TL" ||
      (businessService.includes("ONE_TIME_FEE") && !bill?.totalAmount)
    ) {
      config.splice(0, 1);
    }
    let conf = config.concat(formConfigMap[formState?.paymentMode?.code] || []);
    // ✅ Only add cashConfig when NOT ONLINE
    if (formState?.paymentMode?.code !== "ONLINE") {
      conf = conf.concat(cashConfig);
    }
    // conf = conf?.concat(cashConfig);
    return BillDetailsFormConfig({ consumerCode, businessService }, t)[
      ModuleWorkflow ? (businessService === "SW" && ModuleWorkflow === "WS" ? businessService : ModuleWorkflow) : businessService
    ]
      ? BillDetailsFormConfig({ consumerCode, businessService }, t)[
          ModuleWorkflow ? (businessService === "SW" && ModuleWorkflow === "WS" ? businessService : ModuleWorkflow) : businessService
        ].concat(conf)
      : conf;
  };
  const checkFSM = window.location.href.includes("FSM");
  const translateWithFallback = (key, fallback) => (t(key) !== key ? t(key) : fallback);
  const getPayerInitials = (fullName) => {
    const parts = (fullName || "").trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) return "PY";
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  };

  if (isLoading || (isFireNocPayment && isFireNOCLoading)) {
    return <Loader />;
  }

  return (
    <React.Fragment>
      <div className="employee-payment-collect-themed">
      <Header styles={{ marginLeft: "0px" }}>{checkFSM ? t("PAYMENT_COLLECT_LABEL") : t("PAYMENT_COLLECT")}</Header>

      {/* Summary: payer + amount due */}
      <div className="digit-details-hero">
        <div className="digit-details-hero-left">
          <div className="digit-details-avatar">{getPayerInitials(bill?.payerName)}</div>
          <div className="digit-details-hero-meta">
            <div className="digit-details-name-row">
              <h2 className="digit-details-name">{bill?.payerName || t("CS_NA")}</h2>
              <span className="digit-details-status-pill employee-payment-collect-pending-pill">
                <span className="digit-details-status-dot" />
                {translateWithFallback("PAYMENT_PENDING", "Payment Pending")}
              </span>
            </div>
            <div className="digit-details-sub-row">
              <span className="digit-details-id-chip">
                {translateWithFallback("PAYMENT_COMMON_CONSUMER_CODE", "Consumer Code")}: {bill?.consumerCode || consumerCode}
              </span>
              {bill?.billNumber && (
                <span>
                  {translateWithFallback("PAYMENT_BILL_NUMBER", "Bill Number")}: {bill.billNumber}
                </span>
              )}
              {bill?.mobileNumber && (
                <span>
                  {t("CORE_COMMON_PROFILE_MOBILE_NUMBER")}: +91 {bill.mobileNumber}
                </span>
              )}
              {businessService && <span>{t(businessService)}</span>}
            </div>
          </div>
        </div>
        <div className="digit-details-hero-actions">
          <div className="employee-payment-collect-amount">
            <span className="digit-details-kv-label">{translateWithFallback("PAYMENT_CS_TOTAL_AMOUNT_DUE", "Total Amount Due")}</span>
            <strong className="employee-payment-collect-amount-value">
              ₹ {(Number(bill?.totalAmount) || 0).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
            </strong>
          </div>
        </div>
      </div>

      <FormComposer
        cardStyle={{ paddingBottom: "100px" }}
        className="card employee-payment-collect-form"
        label={t("PAYMENT_COLLECT_LABEL")}
        config={getFormConfig()}
        onSubmit={onSubmit}
        formState={formState}
        defaultValues={getDefaultValues()}
        isDisabled={IsDisconnectionFlow ? false : businessService === "SW" || "WS" ? false : bill?.totalAmount ? !bill.totalAmount > 0 : true}
        // isDisabled={BillDetailsFormConfig({ consumerCode }, t)[businessService] ? !}
        onFormValueChange={(setValue, formValue) => {
          if (!isEqual(formValue.paymentMode, selectedPaymentMode)) {
            setFormState(formValue);
            setPaymentMode(formState.paymentMode);
          }
        }}
      ></FormComposer>
      </div>
      {toast && (
        <Toast
          error={toast.key === "error"}
          label={t(toast.key === "success" ? `ES_${businessService.split(".")[0].toLowerCase()}_${toast.action}_UPDATE_SUCCESS` : toast.action)}
          onClose={() => setToast(null)}
          style={{ maxWidth: "670px" }}
          isDleteBtn={true}
        />
      )}
    </React.Fragment>
  );
};
