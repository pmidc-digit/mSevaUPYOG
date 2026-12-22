import React, { useEffect, useState } from "react";
import {
  Header,
  Card,
  RadioButtons,
  SubmitBar,
  BackButton,
  CardLabel,
  CardLabelDesc,
  CardSectionHeader,
  InfoBanner,
  Loader,
  Toast,
  CardText,
  LabelFieldPair,
  Dropdown,
  TextInput,
  MobileNumber,
} from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { useForm, Controller } from "react-hook-form";
import { useParams, useHistory, useLocation, Redirect } from "react-router-dom";
import { stringReplaceAll } from "../bills/routes/bill-details/utils";
import $ from "jquery";
import { makePayment } from "./payGov";
import _ from "lodash";
import {
  MERCHENT_KEY,
  ORDER_ID,
  POPUP_DIPSPLAY_IMAGE,
  POPUP_DIPSPLAY_NAME,
  RAZORPAY_CALLBACK_URL_KEYS,
  RAZORPAY_LOADSCRIPT_URL,
  RAZORPAY_CURRENCY,
  RAZORPAY_THEME_COLOR,
  TRANSACTION_CONSUMERCODE,
  TRANSACTION_TXNID,
  TRANSACTION_AMMOUNT,
  TRANSACTION_BUSINESSSERVICE,
  TRANSACTION_CALLBACKURL,
  TRANSACTION_REDIRECTURL,
  TRANSACTION_USER_EMAIL,
  TRANSACTION_USER_MOBILE,
  TRANSACTION_USERNAME,
} from "../../../constants/razorpayConstants";
import { gatewayType } from "../../../constants/gatewayTypeConstants";

const createGatewayCallbackUrl = (originalCallbackUrl, gateway) => {
  const callbackBase = process.env.REACT_APP_GATEWAY_CALLBACK_BASE_URL || window.location.origin;

  const callbackUrl = new URL(`/customization/open/punjab-pt/${gateway.toLowerCase()}/confirm`, callbackBase);

  callbackUrl.searchParams.set("original_callback", originalCallbackUrl);

  return callbackUrl.toString();
};

const getPaymentGatewayConfig = (mdmsData, businessService) => {
  const gateways = mdmsData?.PAYMENT?.PaymentGateway || [];

  return gateways?.find(({ active, businessService: services }) => active === true && services?.includes(businessService));
};

export const SelectPaymentType = (props) => {
  const { state = {} } = useLocation();
  const userInfo = Digit.UserService.getUser();
  const [showToast, setShowToast] = useState(null);
  const [showOwnerToast, setShowOwnerToast] = useState(null);
  const { tenantId: __tenantId, authorization, workflow: wrkflow, consumerCode: connectionNo } = Digit.Hooks.useQueryParams();
  const paymentAmount = state?.paymentAmount;
  const { t } = useTranslation();
  const history = useHistory();
  const { pathname, search } = useLocation();
  // const menu = ["RAZORPAY"];
  let { consumerCode, businessService } = useParams();
  const tenantId = state?.tenantId || __tenantId || Digit.ULBService.getCurrentTenantId();
  const propertyId = state?.propertyId;
  const stateTenant = Digit.ULBService.getStateId();
  const { control, handleSubmit, setValue } = useForm();
  // const moduleName = tenantId?.split(".")?.[1];
  const moduleName = "testing"; //need to change this back to testing -> tenantId?.split(".")?.[1];
  // const { data: menu2, isLoading } = Digit.Hooks.useCommonMDMS("pb", "testing", "PaymentGateway");
  // const { data: menuList } = Digit.Hooks.useCustomMDMS(tenantId, moduleName, [{ name: "PaymentGateway" }]);
  const [isPaymentLoading, setPaymentLoading] = useState(false);

  // For FireNOC, verify the application exists before fetching the bill
  const isFireNoc = businessService === "FIRENOC";
  const {
    data: fireNocApplication,
    isLoading: fireNocLoading,
    isFetched: fireNocFetched,
    isError: fireNocError,
  } = Digit.Hooks.firenoc.useFIRENOCApplicationDetails({
    tenantId,
    applicationNumber: isFireNoc ? consumerCode : null,
  });
  const fireNocNotFound = isFireNoc && (fireNocError || (fireNocFetched && !fireNocApplication));
  const canFetchBill = !isFireNoc || !!fireNocApplication;

  const { data: paymentdetails, isLoading: paymentLoading } = Digit.Hooks.useFetchPayment(
    { tenantId: tenantId, consumerCode: wrkflow === "WNS" ? connectionNo : consumerCode, businessService },
    { enabled: canFetchBill }
  );
  
  const hasPaymentDetails = paymentdetails?.Bill?.length > 0;
  
  const { data: menuList, isLoading } = Digit.Hooks.useCustomMDMS(
    paymentdetails?.Bill?.[0]?.tenantId || tenantId,
    "PAYMENT",
    [{ name: "PaymentGateway", "filter": `$.*.[?(@.businessService contains '${businessService}')]` }],
    { enabled: hasPaymentDetails }
  ); // will change back to pb.testing -> tenantId
  //
  
  if (window.location.href.includes("ISWSCON") || wrkflow === "WNS") consumerCode = decodeURIComponent(consumerCode);
  if (wrkflow === "WNS") consumerCode = stringReplaceAll(consumerCode, "+", "/");
  useEffect(() => {
    if (paymentdetails && (!paymentdetails?.Bill || paymentdetails.Bill.length === 0)) {
      setShowToast({ key: true, label: "CS_BILL_NOT_FOUND" });
    }
  }, [paymentdetails]);
  useEffect(() => {
    if (!fireNocNotFound) return;
    setShowToast({ key: true, label: "FIRENOC_APPLICATION_NOT_FOUND" });
    const timer = setTimeout(() => history.replace("/digit-ui/citizen/firenoc/myApplications"), 3000);
    return () => clearTimeout(timer);
  }, [fireNocNotFound]);
  useEffect(() => {
    localStorage.setItem("BillPaymentEnabled", "true");
  }, []);
  const { name, mobileNumber } = state;

  const billDetails = paymentdetails?.Bill?.[0] || {};

  const userOptions = ["OWNER", "OTHER"];

  const onSubmit = async (d) => {
    if (!d?.name || d?.name.trim() === "") {
      setShowOwnerToast({ key: true, label: t("PAYMENT_NAME_MANDATORY_MESSAGE") });
      return;
    }

    const mobileRegex = /^[6-9]\d{9}$/;
    if (!d?.mobileNumber || d?.mobileNumber.trim() === "") {
      setShowOwnerToast({ key: true, label: t("PAYMENT_MOBILE_NUMBER_MANDATORY_MESSAGE") });
      return;
    } else if (!mobileRegex.test(d.mobileNumber)) {
      setShowOwnerToast({ key: true, label: t("ERR_INVALID_MOBILE") });
      return;
    }

    setPaymentLoading(true);

    // const baseURL = process.env.REACT_APP_BASE_URL;
    const baseURL = document.location.origin;

    const originalCallbackUrl =
      paymentAmount === 0 || billDetails.totalAmount === 0
        ? window.location.href.includes("mcollect") || wrkflow === "WNS"
          ? `${baseURL}/digit-ui/citizen/payment/zero/${businessService}/${wrkflow === "WNS" ? consumerCode : consumerCode}/${tenantId}?workflow=${
              wrkflow === "WNS" ? wrkflow : "mcollect"
            }`
          : `${baseURL}/digit-ui/citizen/payment/zero/${businessService}/${
              wrkflow === "WNS" ? encodeURIComponent(consumerCode) : consumerCode
            }/${tenantId}?propertyId=${consumerCode}`
        : window.location.href.includes("mcollect") || wrkflow === "WNS"
        ? `${baseURL}/digit-ui/citizen/payment/success/${businessService}/${wrkflow === "WNS" ? consumerCode : consumerCode}/${tenantId}?workflow=${
            wrkflow === "WNS" ? wrkflow : "mcollect"
          }`
        : `${baseURL}/digit-ui/citizen/payment/success/${businessService}/${
            wrkflow === "WNS" ? encodeURIComponent(consumerCode) : consumerCode
          }/${tenantId}?propertyId=${consumerCode}`;

    const paymentGatewayConfig = getPaymentGatewayConfig(menuList, businessService);

    if (!paymentGatewayConfig) {
      setPaymentLoading(false);
      setShowToast({
        key: true,
        label: "CS_PAYMENT_UNKNOWN_ERROR_ON_SERVER",
      });
      return;
    }

    const paymentConfig = {
      gateway: paymentGatewayConfig.gateway,
      callbackUrl: createGatewayCallbackUrl(originalCallbackUrl, paymentGatewayConfig?.gateway),
    };

    const filterData = {
      Transaction: {
        tenantId: billDetails?.tenantId,
        txnAmount: paymentAmount || billDetails.totalAmount,
        module: businessService,
        businessService: businessService,
        billId: billDetails.id,
        consumerCode: consumerCode,
        productInfo: "Common Payment",
        gateway: paymentConfig?.gateway,
        taxAndPayments: [
          {
            taxAmount: paymentAmount || billDetails.totalAmount,
            billId: billDetails.id,
            amountPaid: paymentAmount || billDetails.totalAmount,
            businessService: businessService,
          },
        ],
        user: {
          name: d?.name,
          mobileNumber: d?.mobileNumber,
          tenantId: billDetails?.tenantId,
          // emailId: "sriranjan.srivastava@owc.com"
        },
        // success
        // callbackUrl: window.location.href.includes("mcollect") || wrkflow === "WNS"
        //   ? `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/success/${businessService}/${wrkflow === "WNS"? consumerCode:consumerCode}/${tenantId}?workflow=${wrkflow === "WNS"? wrkflow : "mcollect"}`
        //   : `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/success/${businessService}/${wrkflow === "WNS"? encodeURIComponent(consumerCode):consumerCode}/${tenantId}?propertyId=${consumerCode}`,
        // callbackUrl: (paymentAmount === 0 || billDetails.totalAmount === 0) ?
        // window.location.href.includes("mcollect") || wrkflow === "WNS"
        //   ? `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/zero/${businessService}/${wrkflow === "WNS"? consumerCode:consumerCode}/${tenantId}?workflow=${wrkflow === "WNS"? wrkflow : "mcollect"}`
        //   : `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/zero/${businessService}/${wrkflow === "WNS"? encodeURIComponent(consumerCode):consumerCode}/${tenantId}?propertyId=${consumerCode}`:
        // window.location.href.includes("mcollect") || wrkflow === "WNS"
        //   ? `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/success/${businessService}/${wrkflow === "WNS"? consumerCode:consumerCode}/${tenantId}?workflow=${wrkflow === "WNS"? wrkflow : "mcollect"}`
        //   : `${window.location.protocol}//${window.location.host}/digit-ui/citizen/payment/success/${businessService}/${wrkflow === "WNS"? encodeURIComponent(consumerCode):consumerCode}/${tenantId}?propertyId=${consumerCode}`,
        callbackUrl: paymentConfig.callbackUrl,
        additionalDetails: {
          isWhatsapp: false,
          paidBy: d?.paidBy, // Need To change
        },
      },
    };

    try {
      const data = await Digit.PaymentService.createCitizenReciept(billDetails?.tenantId, filterData);
      const redirectUrl = _.get(data, TRANSACTION_REDIRECTURL) || "";
      if (paymentAmount === 0 || billDetails.totalAmount === 0) {
        setPaymentLoading(false);
        if (data?.ResponseInfo?.status === "SUCCESSFUL") {
          window.location.href = data?.Transaction?.callbackUrl;
        } else {
          window.location.href = "/digit-ui/citizen/payment/failure";
        }
        return;
      }

      // const redirectUrl = data?.Transaction?.redirectUrl;
      // if (d?.paymentType == "AXIS") {
      // window.location = redirectUrl;
      // }
      // else if (d?.paymentType == "NTTDATA") {
      //   let redirect= redirectUrl.split("returnURL=")
      //   let url=redirect[0].split("?")[1].split("&")
      //   const options = {
      //     "atomTokenId": url[0].split("=")[1],
      //     "merchId": url[1].split("=")[1],
      //     "custEmail": "sriranjan.srivastava@owc.com",
      //     "custMobile": url[3].split("=")[1],
      //     "returnUrl": redirect[1]
      //   }
      //   let atom = new AtomPaynetz(options, 'uat');
      // }
      // else {
      //   // new payment gatewayfor UPYOG pay
      //   try {
      //     const gatewayParam = redirectUrl
      //       ?.split("?")
      //       ?.slice(1)
      //       ?.join("?")
      //       ?.split("&")
      //       ?.reduce((curr, acc) => {
      //         var d = acc.split("=");
      //         curr[d[0]] = d[1];
      //         return curr;
      //       }, {});
      //     var newForm = $("<form>", {
      //       action: gatewayParam.txURL,
      //       method: "POST",
      //       target: "_top",
      //     });
      //     const orderForNDSLPaymentSite = [
      //       "checksum",
      //       "messageType",
      //       "merchantId",
      //       "serviceId",
      //       "orderId",
      //       "customerId",
      //       "transactionAmount",
      //       "currencyCode",
      //       "requestDateTime",
      //       "successUrl",
      //       "failUrl",
      //       "additionalField1",
      //       "additionalField2",
      //       "additionalField3",
      //       "additionalField4",
      //       "additionalField5",
      //     ];

      //     // override default date for UPYOG Custom pay
      //     gatewayParam["requestDateTime"] = gatewayParam["requestDateTime"]?.split(new Date().getFullYear()).join(`${new Date().getFullYear()} `);

      //     gatewayParam["successUrl"]= redirectUrl?.split("successUrl=")?.[1]?.split("eg_pg_txnid=")?.[0]+'eg_pg_txnid=' +gatewayParam?.orderId;
      //     gatewayParam["failUrl"]= redirectUrl?.split("failUrl=")?.[1]?.split("eg_pg_txnid=")?.[0]+'eg_pg_txnid=' +gatewayParam?.orderId;
      //     // gatewayParam["successUrl"]= data?.Transaction?.callbackUrl;
      //     // gatewayParam["failUrl"]= data?.Transaction?.callbackUrl;

      //     // var formdata = new FormData();

      //     for (var key of orderForNDSLPaymentSite) {

      //       // formdata.append(key,gatewayParam[key]);

      //       newForm.append(
      //         $("<input>", {
      //           name: key,
      //           value: gatewayParam[key],
      //           // type: "hidden",
      //         })
      //       );
      //     }
      //     $(document.body).append(newForm);
      //     newForm.submit();

      //     makePayment(gatewayParam.txURL,newForm);

      //   } catch (e) {

      //     //window.location = redirectionUrl;
      //   }
      // }
      // window.location = redirectUrl;
      const selectedGateway = data?.Transaction?.gateway || paymentConfig.gateway;

      if (
        selectedGateway === gatewayType.RAZORPAY ||
        selectedGateway === gatewayType.OBPASRAZORPAY ||
        selectedGateway?.toUpperCase()?.includes("RAZORPAY")
      ) {
        displayRazorpay(data);
      } else if (redirectUrl?.includes("ccavenue") || redirectUrl?.includes("ccavanue")) {
        //redirection to non razorpay payment gateway url provided by transaction api response
        const link = document.createElement("a");
        link.href = redirectUrl;
        link.target = "_self";
        link.rel = "noreferrer";

        document.body.appendChild(link);
        link.click();
        link.remove();
      } else if (redirectUrl) {
        //redirection to non razorpay payment gateway url provided by transaction api response
        window.location.href = redirectUrl;
      } else {
        //Do Nothing
        setPaymentLoading(false);
        setShowToast({ key: true, label: t("CS_PAYMENT_UNKNOWN_ERROR_ON_SERVER") });
      }
    } catch (error) {
      let messageToShow = "CS_PAYMENT_UNKNOWN_ERROR_ON_SERVER";
      if (error.response?.data?.Errors?.[0]) {
        const { code, message } = error.response?.data?.Errors?.[0];
        messageToShow = code;
      }
      setPaymentLoading(false);
      setShowToast({ key: true, label: t(messageToShow) });
    }
  };

  async function displayRazorpay(getOrderData) {
    const res = await loadScript(RAZORPAY_LOADSCRIPT_URL);

    if (!res) {
      alert("Razorpay SDK failed to load. Are you online?");
      return;
    }

    function getQueryVariable(variable) {
      const query = _.get(getOrderData, TRANSACTION_REDIRECTURL);
      var vars = query.split("&");
      for (var i = 0; i < vars.length; i++) {
        var pair = vars[i].split("=");
        if (pair[0] == variable) {
          return pair[1];
        }
      }
      return false;
    }
    const options = {
      key: getQueryVariable(MERCHENT_KEY),
      // Amount is in currency subunits (paise); round to avoid float errors like 123.45 * 100 = 12344.999...
      amount: Math.round(Number(_.get(getOrderData, TRANSACTION_AMMOUNT)) * 100),
      currency: RAZORPAY_CURRENCY,
      name: POPUP_DIPSPLAY_NAME,
      description: _.get(getOrderData, TRANSACTION_BUSINESSSERVICE) + " Charge Collection",
      image: POPUP_DIPSPLAY_IMAGE,
      order_id: getQueryVariable(ORDER_ID),
      handler: async function (response) {
        const data = {
          razorpayPaymentId: response.razorpay_payment_id,
          razorpayOrderId: response.razorpay_order_id,
          razorpaySignature: response.razorpay_signature,
        };

        window.location =
          _.get(getOrderData, TRANSACTION_CALLBACKURL) +
          RAZORPAY_CALLBACK_URL_KEYS.PAYMENT_ID +
          data.razorpayPaymentId +
          RAZORPAY_CALLBACK_URL_KEYS.ORDER_ID +
          data.razorpayOrderId +
          RAZORPAY_CALLBACK_URL_KEYS.SIGNATURE +
          data.razorpaySignature;
      },
      prefill: {
        name: _.get(getOrderData, TRANSACTION_USERNAME),
        email: _.get(getOrderData, TRANSACTION_USER_EMAIL),
        contact: _.get(getOrderData, TRANSACTION_USER_MOBILE),
      },
      notes: {
        businessService: _.get(getOrderData, TRANSACTION_BUSINESSSERVICE),
        consumerCode: _.get(getOrderData, TRANSACTION_CONSUMERCODE),
        txnId: _.get(getOrderData, TRANSACTION_TXNID),
      },
      theme: {
        color: RAZORPAY_THEME_COLOR,
      },
      modal: {
        ondismiss: function () {
          setPaymentLoading(false);
        },
      },
    };

    const paymentObject = new window.Razorpay(options);
    setPaymentLoading(false);
    paymentObject.open();
  }

  function loadScript(src) {
    return new Promise((resolve) => {
      const script = document.createElement("script");
      script.src = src;
      script.onload = () => {
        resolve(true);
      };
      script.onerror = () => {
        resolve(false);
      };
      document.body.appendChild(script);
    });
  }

  if (authorization === "true" && !userInfo.access_token) {
    localStorage.clear();
    sessionStorage.clear();
    window.location.href = `/digit-ui/citizen/select-language?from=${encodeURIComponent(pathname + search)}`;
  }

  if (paymentLoading || isPaymentLoading || isLoading || (isFireNoc && fireNocLoading)) {
    window.scrollTo({
      top: 0,
      behavior: "smooth", // for smooth scrolling
    });
    return <Loader />;
  }

  return (
    <React.Fragment>
      <div className="payment-container">
        <div className="payment-form-wrapper">
          {/* Page Title */}

          {/* Breadcrumb */}

          {/* Amount Section */}
          <div className="payment-amount-section">
            <label className="payment-amount-label">{t("PAYMENT_CS_TOTAL_AMOUNT_DUE")}</label>
            <div className="payment-amount-value">
              ₹ {paymentAmount !== undefined ? Number(paymentAmount).toFixed(2) : Number(billDetails?.totalAmount || 0).toFixed(2)}
            </div>
          </div>

          <form onSubmit={handleSubmit(onSubmit)}>
            {/* Payment Method Card */}
            <div className="payment-card">
              <div className="payment-card-title">
                <div className="payment-card-title-icon">1</div>
                {t("PAYMENT_CS_SELECT_METHOD")}
              </div>
              {menuList?.PAYMENT?.PaymentGateway?.length && (
                <div className="payment-methods">
                  <Controller
                    name="paymentType"
                    defaultValue={menuList?.PAYMENT?.PaymentGateway?.[0]?.gateway}
                    control={control}
                    render={(props) => (
                      <>
                        {menuList?.PAYMENT?.PaymentGateway?.map((item) => (
                          <label key={item?.gateway} className={`payment-method-option ${props.value === item?.gateway ? "selected" : ""}`}>
                            <input
                              type="radio"
                              name="paymentType"
                              value={item?.gateway}
                              checked={props.value === item?.gateway}
                              onChange={() => props.onChange(item?.gateway)}
                            />
                            <div className="payment-method-content">
                              <div className="payment-method-name">{item?.gateway}</div>
                              <div className="payment-method-desc">Secure payment gateway</div>
                            </div>
                          </label>
                        ))}
                      </>
                    )}
                  />
                </div>
              )}
            </div>

            {/* Payer Details Card */}
            <div className="payment-card">
              <div className="payment-card-title">
                <div className="payment-card-title-icon">2</div>
                {t("PAYMENT_CS_PAYER_DETAILS")}
              </div>

              <div className="payment-form-group">
                <label className="payment-form-label">
                  {t("PAYMENT_CS_PAID_BY")} <span className="payment-required">*</span>
                </label>
                <Controller
                  name={"paidBy"}
                  defaultValue={userOptions[0]}
                  control={control}
                  render={(props) => (
                    <select
                      className="payment-form-select"
                      value={props.value}
                      onChange={(e) => {
                        const val = e.target.value;
                        props.onChange(val);
                        if (val === "OWNER") {
                          setValue("name", name || billDetails?.payerName || "");
                          setValue("mobileNumber", mobileNumber || billDetails?.mobileNumber || "");
                        } else if (val === "OTHER") {
                          setValue("name", "");
                          setValue("mobileNumber", "");
                        }
                      }}
                    >
                      {userOptions.map((option) => (
                        <option key={option} value={option}>
                          {option}
                        </option>
                      ))}
                    </select>
                  )}
                />
              </div>

              <div className="payment-form-group">
                <label className="payment-form-label">
                  {t("PAYMENT_CS_PAYER_NAME")} <span className="payment-required">*</span>
                </label>
                <Controller
                  control={control}
                  name={"name"}
                  defaultValue={name || billDetails?.payerName || ""}
                  render={(props) => (
                    <input
                      type="text"
                      className="payment-form-input"
                      value={props.value}
                      onChange={(e) => {
                        props.onChange(e.target.value);
                      }}
                      placeholder="Enter your full name"
                      required
                    />
                  )}
                />
              </div>

              <div className="payment-form-group">
                <label className="payment-form-label">
                  {t("PAYMENT_CS_PAYER_NUMBER")} <span className="payment-required">*</span>
                </label>
                <div className="payment-mobile-input-wrapper">
                  <div className="payment-country-code">+91</div>
                  <Controller
                    control={control}
                    name={"mobileNumber"}
                    defaultValue={mobileNumber || billDetails?.mobileNumber || ""}
                    render={(props) => (
                      <input
                        type="tel"
                        className="payment-form-input"
                        value={props.value}
                        onChange={(e) => {
                          props.onChange(e.target.value);
                        }}
                        placeholder="98765 43210"
                        inputMode="numeric"
                        required
                      />
                    )}
                  />
                </div>
              </div>
            </div>

            {/* Info Banner */}
            <div className="payment-info-banner">
              <strong>Secure Payment:</strong> Your payment information is encrypted and secured with industry-standard protocols.
            </div>

            {/* Submit Button Group */}
            {!showToast && (
              <div className="payment-button-group">
                <button type="button" className="payment-cancel-btn">
                  Cancel
                </button>
                <button type="submit" className="payment-submit-btn">
                  {t("PAYMENT_CS_BUTTON_LABEL")}
                </button>
              </div>
            )}
          </form>
        </div>
      </div>

      {/* Toasts */}
      {showToast && (
        <Toast
          error={showToast.key}
          label={t(showToast.label)}
          onClose={() => {
            setShowToast(null);
          }}
          isDleteBtn={true}
        />
      )}
      {showOwnerToast && (
        <Toast
          isDleteBtn={true}
          error={showOwnerToast.key}
          label={t(showOwnerToast.label)}
          onClose={() => {
            setShowOwnerToast(null);
          }}
        />
      )}
    </React.Fragment>
  );
};
