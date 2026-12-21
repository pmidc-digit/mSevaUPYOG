import React, { useState, useEffect } from "react";
import { useParams, useLocation, useHistory } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { DocumentSVG, Header, Loader, SubmitBar, ActionBar, MultiLink, Menu, Toast } from "@mseva/digit-ui-react-components";
import { getNOCAcknowledgementData } from "../utils/getNOCAcknowledgementData";
import getNOCSanctionLetter from "../utils/getNOCSanctionLetter"
import NOCModal from "./NOCModal";
import NewApplicationTimeline from "../../../templates/ApplicationDetails/components/NewApplicationTimeline";

const formatDate = (epoch) => {
  if (!epoch) return "-";
  const d = new Date(epoch);
  if (isNaN(d.getTime())) return "-";
  return `${String(d.getDate()).padStart(2, "0")}/${String(d.getMonth() + 1).padStart(2, "0")}/${d.getFullYear()}`;
};

const getInitials = (name) => {
  const parts = typeof name === "string" ? name.trim().split(/\s+/).filter(Boolean) : [];
  if (parts.length === 0) return "FN";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const translateWithFallback = (t, key, fallback) => {
  const value = t(key);
  return value && value !== key ? value : fallback;
};

const StatusPill = ({ status }) => {
  const modifierMap = {
    APPROVED: "digit-details-status-pill--active",
    REJECTED: "digit-details-status-pill--inactive",
    CANCELLED: "digit-details-status-pill--inactive",
  };
  const modifier = modifierMap[status];
  // In-progress statuses have no shared modifier class, so they get a neutral amber tone.
  const style = modifier ? undefined : { background: "#fef3c7", color: "#92400e", border: "1px solid #fde68a" };
  return (
    <span className={`digit-details-status-pill ${modifier || ""}`} style={style}>
      <span className="digit-details-status-dot" />
      {status || "-"}
    </span>
  );
};

const DetailItem = ({ label, value, full }) => (
  <div className={`digit-details-kv-item ${full ? "digit-details-kv-item--full" : ""}`}>
    <span className="digit-details-kv-label">{label}</span>
    <span className="digit-details-kv-value">{value || "-"}</span>
  </div>
);

const DetailCard = ({ title, count, children }) => (
  <div className="digit-details-card">
    <div className="digit-details-card-header">
      <h3 className="digit-details-card-title">{title}</h3>
      {count ? <span className="digit-details-count-badge">{count}</span> : null}
    </div>
    {children}
  </div>
);

const DocumentCards = ({ documents, t }) => {
  const workflowDocs = documents.map((doc) => ({
    documentType: doc?.documentType || "",
    filestoreId: doc?.filestoreId || "",
    documentUid: doc?.documentUid || "",
    documentAttachment: doc?.documentAttachment || "",
    order: doc?.order || null,
  }));
  const { data: urlsList, isLoading } = Digit.Hooks.noc.useNOCDocumentSearch({ value: { workflowDocs } }, { enabled: documents.length > 0 });

  if (isLoading) return <Loader />;

  // Documents without an order go last
  const sortedDocs = [...workflowDocs].sort((a, b) => (a.order || Number.MAX_SAFE_INTEGER) - (b.order || Number.MAX_SAFE_INTEGER));

  return (
    <div className="digit-details-docs">
      {sortedDocs.map((doc, index) => {
        const url = urlsList?.pdfFiles?.[doc.documentUid];
        const linkProps = url ? { href: url, target: "_blank", rel: "noopener noreferrer" } : { style: { cursor: "default" } };
        return (
          <a key={doc.documentUid || index} className="digit-details-doc-card" {...linkProps}>
            <DocumentSVG width={64} height={76} />
            <p className="digit-details-doc-name">{doc.documentType ? t(doc.documentType.replaceAll(".", "_")) : t("CS_NA")}</p>
            {!url && <span className="digit-details-kv-label">{t("CS_NA")}</span>}
          </a>
        );
      })}
    </div>
  );
};

const FireNOCApplicationOverview = () => {
  const { appNo, id } = useParams();
  const applicationNo = appNo || id;
  const location = useLocation();
  const history = useHistory();
  const { t } = useTranslation();

  const customT = (key) => {
    const translations = {
      WF_EMPLOYEE_NOC_REFER: t("WF_EMPLOYEE_NOC_REFER") !== "WF_EMPLOYEE_NOC_REFER" ? t("WF_EMPLOYEE_NOC_REFER") : "Refer",
      WF_EMPLOYEE_NOC_SENDBACKTOCITIZEN: t("WF_EMPLOYEE_NOC_SENDBACKTOCITIZEN") !== "WF_EMPLOYEE_NOC_SENDBACKTOCITIZEN" ? t("WF_EMPLOYEE_NOC_SENDBACKTOCITIZEN") : "Send Back to Citizen",
      WF_EMPLOYEE_NOC_REJECT: t("WF_EMPLOYEE_NOC_REJECT") !== "WF_EMPLOYEE_NOC_REJECT" ? t("WF_EMPLOYEE_NOC_REJECT") : "Reject",
      WF_EMPLOYEE_NOC_FORWARD: t("WF_EMPLOYEE_NOC_FORWARD") !== "WF_EMPLOYEE_NOC_FORWARD" ? t("WF_EMPLOYEE_NOC_FORWARD") : "Forward",
      WF_EMPLOYEE_NOC_APPROVE: t("WF_EMPLOYEE_NOC_APPROVE") !== "WF_EMPLOYEE_NOC_APPROVE" ? t("WF_EMPLOYEE_NOC_APPROVE") : "Approve",
    };
    if (translations[key]) return translations[key];
    return t(key);
  };

  const queryParams = new URLSearchParams(location.search);
  const tenantId = queryParams.get("tenantId") || Digit.ULBService.getCurrentTenantId() || Digit.ULBService.getStateId();

  const { isLoading, data: fireNOC } = Digit.Hooks.firenoc.useFIRENOCApplicationDetails({
    tenantId,
    applicationNumber: applicationNo,
  });

  const appStatus = fireNOC?.fireNOCDetails?.status || fireNOC?.status || fireNOC?.applicationStatus || "";
  const isPendingPayment = appStatus === "PENDINGPAYMENT";

  // No receipt exists until the fee is paid, so the amount due comes from the bill.
  const { data: billData, isLoading: isBillLoading } = Digit.Hooks.useFetchBillsForBuissnessService(
    { tenantId: fireNOC?.tenantId || tenantId, businessService: "FIRENOC", consumerCode: applicationNo },
    { enabled: isPendingPayment && !!applicationNo, staleTime: 0 }
  );
  const bill = billData?.Bill?.[0];
  const billTaxHeads = bill?.billDetails?.flatMap((detail) => detail?.billAccountDetails || []) || [];

  const { data: storeData } = Digit.Hooks.useStore.getInitData();
  const { tenants } = storeData || {};

  const [payment, setPayment] = useState(null);
  const [workflow, setWorkflow] = useState([]);
  const [showOptions, setShowOptions] = useState(false);

  const [displayMenu, setDisplayMenu] = useState(false);
  const [selectedAction, setSelectedAction] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const [showToast, setShowToast] = useState(null);
  const [getEmployees, setEmployees] = useState([]);
  const [getWorkflowService, setWorkflowService] = useState([]);
  const [loading, setLoading] = useState(false);
  const stateId = Digit.ULBService.getStateId();
  const { data: tenantMdms } = Digit.Hooks.useCustomMDMS(stateId, "tenant", [{ name: "tenants" }], { retry: false }  );
  const localityTenantId = fireNOC?.fireNOCDetails?.propertyDetails?.address?.city;
  const { data: fetchedLocalities = [] } = Digit.Hooks.useBoundaryLocalities(
    localityTenantId,
    "revenue",
    { enabled: !!localityTenantId },
    t
  );


  const menuRef = React.useRef();

  const isEmployee = window.location.href.includes("/employee/");
  const user = Digit.UserService.getUser();
  const userRoles = user?.info?.roles?.map((e) => e.code);

  /* const { isLoading: iswfLoading, data: wfdata } = Digit.Hooks.useWorkflowDetails(
    {
      tenantId: tenantId,
      id: applicationNo,
      moduleCode: fireNOC?.fireNOCDetails?.additionalDetails?.businessService || "FIRENOC",
    },
    {
      enabled: !!fireNOC,
    }
  ); */

  const workflowDetails = Digit.Hooks.useWorkflowDetails(
    {
      tenantId: fireNOC?.fireNOCDetails?.tenantId || tenantId,
      id: applicationNo,
      moduleCode: fireNOC?.fireNOCDetails?.additionalDetails?.businessService || "FIRENOC",
      role: isEmployee ? "EMPLOYEE" : "CITIZEN",
    },
    {
      enabled: !!fireNOC,
    }
  );

  const { isLoading: iswfLoading, data: wfdata } = workflowDetails;

  const actions =
    wfdata?.actionState?.nextActions?.filter((e) => {
      return userRoles?.some((role) => e.roles?.includes(role)) || !e.roles;
    }) ||
    wfdata?.nextActions?.filter((e) => {
      return userRoles?.some((role) => e.roles?.includes(role)) || !e.roles;
    });



  useEffect(() => {
    if (!tenantId) return;
    (async () => {
      try {
        const wf = await Digit.WorkflowService.init(tenantId, "FIRENOC");
        setWorkflowService(wf?.BusinessServices?.[0]?.states);
      } catch (e) { }
    })();
  }, [tenantId]);

  const onActionSelect = (action) => {


    if (action?.action === "EDIT") {
      const basePath = isEmployee ? "/digit-ui/employee/firenoc" : "/digit-ui/citizen/firenoc";
      history.push(`${basePath}/edit-application/${applicationNo}?tenantId=${tenantId}`);
      return;
    }
    if (action?.action === "PAY") {
      const redirectPath = isEmployee
        ? `/digit-ui/employee/payment/collect/FIRENOC/${applicationNo}/${tenantId}?tenantId=${tenantId}`
        : `/digit-ui/citizen/payment/collect/FIRENOC/${applicationNo}?tenantId=${tenantId}`;
      history.push(redirectPath);
      return;
    }
    if (action?.action === "APPLY" || action?.action === "APPROVE") {

      const payload = {
        FireNOCs: [{
          ...fireNOC,
          fireNOCDetails: {
            ...fireNOC?.fireNOCDetails,
            action: action.action
          }
        }]
      };
      submitAction(payload);
      setDisplayMenu(false);
      return;
    }

    const filterNexState = action?.state?.actions?.filter((item) => item.action === action?.action) || [];
    const nextStateUuid = filterNexState?.[0]?.nextState;
    const filterRoles = nextStateUuid ? getWorkflowService?.filter((item) => item?.uuid === nextStateUuid) : [];
    setEmployees(filterRoles?.[0]?.actions || []);

    setSelectedAction(action);
    setShowModal(true);
  };

  const submitAction = async (data) => {
    try {
      await Digit.FIRENOCService.update({ tenantId, details: data });
      setShowToast({ key: "true", message: "WF_ACTION_SUCCESS" });
      setTimeout(() => {
        window.location.reload();
      }, 1000);
    } catch (error) {
      setShowToast({ key: "true", error: true, message: error?.Errors?.[0]?.message || error?.message || "Workflow update failed" });
    }
  };

  useEffect(() => {
    if (!applicationNo || !tenantId) return;
    const authToken = Digit.UserService.getUser()?.access_token || "";
    fetch(
      `/collection-services/payments/FIRENOC/_search?tenantId=${encodeURIComponent(tenantId)}&consumerCodes=${encodeURIComponent(applicationNo)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json;charset=UTF-8" },
        body: JSON.stringify({
          RequestInfo: {
            apiId: "Rainmaker",
            ver: ".01",
            action: "",
            did: "1",
            key: "",
            msgId: `${Date.now()}|en_IN`,
            requesterId: "",
            authToken,
          },
        }),
      }
    )
      .then((r) => r.json())
      .then((data) => setPayment(data?.Payments?.[0] || null))
      .catch(() => { });
  }, [applicationNo, tenantId]);

  useEffect(() => {
    if (!applicationNo || !tenantId) return;
    const authToken = Digit.UserService.getUser()?.access_token || "";
    fetch(
      `/egov-workflow-v2/egov-wf/process/_search?businessIds=${encodeURIComponent(applicationNo)}&history=true&tenantId=${encodeURIComponent(tenantId)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json;charset=UTF-8" },
        body: JSON.stringify({
          RequestInfo: { apiId: "Mihy", ver: ".01", action: "", did: "1", key: "", msgId: `${Date.now()}|en_IN`, requesterId: "", authToken },
        }),
      }
    )
      .then((r) => r.json())
      .then((data) => setWorkflow([...(data?.ProcessInstances || [])].reverse()))
      .catch(() => { });
  }, [applicationNo, tenantId]);

  if (isLoading || loading) return <Loader />;
  if (!fireNOC)
    return (
      <div className="digit-details-page">
        <div className="digit-details-card" style={{ textAlign: "center", color: "#64748b" }}>
          {t("COMMON_NO_DATA_FOUND")}
        </div>
      </div>
    );

  const details = fireNOC.fireNOCDetails;
  const owners = details?.applicantDetails?.owners || [];
  const buildings = details?.buildings || [];
  const address = details?.propertyDetails?.address;
  const selectedLocality = fetchedLocalities.find(
    ({ code }) => code === address?.locality?.code
  )?.name || address?.locality?.name || address?.locality?.code || "";
  const remainingDocs = (fireNOC?.documents || details?.applicantDetails?.additionalDetail?.ownerAuditionalDetail?.documents || [])
    ?.filter(
      (doc) =>
        doc?.documentType !== "OWNER.SITEPHOTOGRAPHONE" &&
        doc?.documentType !== "OWNER.SITEPHOTOGRAPHTWO"
    )
    ?.map((doc) => ({
      ...doc,
      documentUid: doc?.documentUid || doc?.fileStoreId || doc?.filestoreId || doc?.uuid || "",
      documentAttachment: doc?.documentAttachment || doc?.fileStoreId || doc?.filestoreId || doc?.uuid || "",
    }));

  const paymentDetail = payment?.paymentDetails?.[0];
  const isEditable =
    appStatus === "CITIZENACTIONREQUIRED" ||
    appStatus === "SENDBACKTOCITIZEN" ||
    appStatus === "CITIZEN_ACTION_REQUIRED" ||
    appStatus === "INITIATED"  ||
    wfdata?.nextActions?.some(action => action.action === "EDIT" || action.action === "RESUBMIT") ||
    wfdata?.actionState?.nextActions?.some(action => action.action === "EDIT" || action.action === "RESUBMIT");

    const isResumable = appStatus === "INITIATED";


  const getRecieptSearch = async ({ tenantId, payments, pdfkey, EmpData = null, ...params }) => {
    try {
      setLoading(true);
      const nocSanctionData = await getNOCSanctionLetter({application: fireNOC, t, EmpData , selectedLocality: selectedLocality});
      let filestoreID = null;
        try {
          const response = await Digit.PaymentService.generatePdf(
            tenantId,
            { Payments: [{ ...payments, Noc: nocSanctionData.Noc , tenantId }] },
            pdfkey
          );
          filestoreID = response?.filestoreIds[0];
        } finally {
          setLoading(false);
        }

      const fileStore = await Digit.PaymentService.printReciept(tenantId, {
        fileStoreIds: filestoreID,
      });
      window.open(fileStore[filestoreID], "_blank")
    } finally {
      setLoading(false);
    }
  };

  const getSanctionLetter = async ({ tenantId, payments, pdfkey, EmpData, ...params }) => {
    try {
      setLoading(true);


      const tenantCode = address?.city; 

      const matchedCity = tenantMdms?.tenant?.tenants?.find((city) => city?.code === tenantCode);


      const nocSanctionData = await getNOCSanctionLetter({
        application: fireNOC,
        t,
        EmpData,
        matchedCity,
        selectedLocality,
      });

      const prevGetLang = Digit.StoreData.getCurrentLanguage;

      Digit.StoreData.getCurrentLanguage = () => "pn_IN";

      let response = null;
      try {
        response = await Digit.PaymentService.generatePdf(tenantId, { Payments: [{ ...payments, Noc: nocSanctionData.Noc }] }, pdfkey);
      } finally {
        Digit.StoreData.getCurrentLanguage = prevGetLang;
        setLoading(false);
      }

      const fileStore = await Digit.PaymentService.printReciept(tenantId, {
        fileStoreIds: response?.filestoreIds[0],
      });
      window.open(fileStore[response?.filestoreIds[0]], "_blank")
    } finally {
      setLoading(false);
    }
  };

  const dowloadOptions =
  payment &&
  details?.status !== "CANCELLED" &&
  details?.status !== "PENDINGPAYMENT"
    ? [
        // Show receipt for APPROVED and all other active statuses
        {
          label: t("CS_COMMON_PAYMENT_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: paymentDetail?.tenantId,
              payments: payment,
              pdfkey: "firenocreceipt",
            }),
        },

        // Show NOC Certificate only when APPROVED
        ...(details?.status === "APPROVED"
          ? [
              {
                label: t("NOC_CERTIFICATE"),
                onClick: () =>
                  getSanctionLetter({
                    tenantId: paymentDetail?.tenantId,
                    payments: payment,
                    pdfkey: "firenoc-sanctionletter",
                  }),
              },
            ]
          : []),

        {
          label: t("NOC_APPLICATION_FORM"),
          onClick: () => getRecieptSearch({ tenantId: paymentDetail?.tenantId || tenantId, payments: payment, pdfkey: "firenoc-application" }),
        },
      ]
    : [
        {
          label: t("NOC_APPLICATION_FORM"),
          onClick: () => getRecieptSearch({ tenantId: paymentDetail?.tenantId || tenantId, payments: payment, pdfkey: "firenoc-application" }),
        },
      ];

  return (
    <div className="employee-main-application-details">
      <div className="cardHeaderWithOptions">
        <Header>{t("NOC_APPLICATION_DETAILS")}</Header>
        <MultiLink
          className="multilinkWrapper"
          onHeadClick={() => setShowOptions(!showOptions)}
          displayOptions={showOptions}
          options={dowloadOptions}
        />
      </div>
      <div className="digit-details-page">
        {/* Hero Summary Card */}
        <div className="digit-details-hero">
          <div className="digit-details-hero-left">
            <div className="digit-details-avatar">{getInitials(owners[0]?.name)}</div>
            <div className="digit-details-hero-meta">
              <div className="digit-details-name-row">
                <h2 className="digit-details-name">{owners[0]?.name || "-"}</h2>
                <StatusPill status={appStatus} />
              </div>
              <div className="digit-details-sub-row">
                <span className="digit-details-id-chip">
                  {t("NOC_APPLICATION_NUMBER")}: {details?.applicationNumber || "-"}
                </span>
                {owners[0]?.mobileNumber && (
                  <span>
                    {t("NOC_MOBILE_NUMBER")}: +91 {owners[0].mobileNumber}
                  </span>
                )}
                {details?.fireNOCType && <span>{details.fireNOCType}</span>}
              </div>
            </div>
          </div>

          {(isEditable || isPendingPayment) && (
            <div className="digit-details-hero-actions">
              {isEditable && (
                <button type="button" className="digit-details-btn digit-details-btn--primary" onClick={() => onActionSelect({ action: "EDIT" })}>
                  {translateWithFallback(t, "COMMON_EDIT", "Edit")}
                </button>
              )}
              {isPendingPayment && !payment && bill && (
                <div style={{ display: "flex", flexDirection: "column", lineHeight: 1.2 }}>
                  <span className="digit-details-kv-label">{translateWithFallback(t, "PAYMENT_CS_TOTAL_AMOUNT_DUE", "Total Amount Due")}</span>
                  <strong style={{ fontSize: "1.5rem", fontWeight: 700, color: "#0f172a" }}>
                    ₹ {(bill.totalAmount ?? 0).toLocaleString("en-IN")}
                  </strong>
                </div>
              )}
              {isPendingPayment && (
                <button type="button" className="digit-details-btn digit-details-btn--success" onClick={() => onActionSelect({ action: "PAY" })}>
                  {t("NOC_PAY_NOW")}
                </button>
              )}
            </div>
          )}
        </div>

        {/* Application Summary & Site Details */}
        <div className="digit-details-grid-two">
          <DetailCard title={t("NOC_APPLICATION_SUMMARY")}>
            <div className="digit-details-kv-grid">
              <DetailItem label={t("NOC_APPLICATION_NUMBER")} value={details?.applicationNumber} />
              <DetailItem label={t("NOC_FIRENOC_NUMBER")} value={fireNOC.fireNOCNumber} />
              <DetailItem label={t("NOC_APPLICATION_STATUS")} value={appStatus} />
              <DetailItem label={t("NOC_FIRENOC_TYPE")} value={details?.fireNOCType} />
              <DetailItem label={t("NOC_FIRESTATION_ID")} value={details?.firestationId} />
              <DetailItem label={t("NOC_APPLICATION_DATE")} value={formatDate(details?.applicationDate)} />
              {details?.additionalDetail?.validityYears && (
                <DetailItem label={t("NOC_VALID_TILL")} value={`${details.additionalDetail.validityYears} Year(s)`} />
              )}
            </div>
          </DetailCard>

          <DetailCard title={t("NOC_SITE_DETAILS")}>
            <div className="digit-details-kv-grid">
              <DetailItem label={t("NOC_CITY")} value={address?.city || address?.tenantId} />
              <DetailItem label={t("NOC_AREA_TYPE")} value={address?.areaType} />
              <DetailItem label={t("NOC_LOCALITY")} value={selectedLocality} full />
            </div>
          </DetailCard>
        </div>

        {/* Applicant Details */}
        <DetailCard title={t("NOC_APPLICANT_DETAILS")} count={owners.length}>
          <div className="digit-details-kv-grid" style={{ marginBottom: "14px" }}>
            <DetailItem label={t("PT_OWNERSHIP_TYPE")} value={details?.applicantDetails?.ownerShipType?.replace("INDIVIDUAL.", "")} full />
          </div>
          <div className={`digit-details-subcards ${owners.length === 1 ? "digit-details-subcards--single" : ""}`}>
            {owners.map((owner, index) => (
              <div key={index} className="digit-details-subcard">
                {owners.length > 1 && (
                  <div className="digit-details-subcard-top">
                    <span className="digit-details-subcard-index">
                      {t("NOC_OWNER")} #{index + 1}
                    </span>
                  </div>
                )}
                <div className="digit-details-kv-grid digit-details-kv-grid--three">
                  <DetailItem label={t("NOC_OWNER_NAME")} value={owner?.name} />
                  <DetailItem label={t("NOC_MOBILE_NUMBER")} value={owner?.mobileNumber} />
                  <DetailItem label={t("NOC_GENDER")} value={owner?.gender} />
                  <DetailItem label={t("NOC_FATHER_HUSBAND_NAME")} value={owner?.fatherOrHusbandName} />
                  <DetailItem label={t("NOC_RELATIONSHIP")} value={owner?.relationship} />
                  <DetailItem label={t("NOC_EMAIL_ID")} value={owner?.emailId} />
                  <DetailItem label={t("NOC_CORRESPONDENCE_ADDRESS")} value={owner?.correspondenceAddress} full />
                </div>
              </div>
            ))}
          </div>
        </DetailCard>

        {/* Building Details */}
        {buildings.length > 0 && (
          <DetailCard title={t("NOC_BUILDING_DETAILS")} count={buildings.length}>
            <div className={`digit-details-subcards ${buildings.length === 1 ? "digit-details-subcards--single" : ""}`}>
              {buildings.map((b, index) => {
                const uomMap = {};
                b?.uoms?.filter((u) => u.active).forEach((u) => {
                  uomMap[u.code] = u.value;
                });

                return (
                  <div key={b.id || index} className="digit-details-subcard">
                    {buildings.length > 1 && (
                      <div className="digit-details-subcard-top">
                        <span className="digit-details-subcard-index">
                          {t("NOC_BUILDING")} #{index + 1}
                        </span>
                      </div>
                    )}
                    <div className={`digit-details-kv-grid ${buildings.length === 1 ? "digit-details-kv-grid--four" : ""}`}>
                      <DetailItem label={t("NOC_BUILDING_NAME")} value={b.name} />
                      <DetailItem label={t("NOC_USAGE_TYPE")} value={b.usageType} />
                      <DetailItem label={t("NOC_USAGE_SUB_TYPE")} value={b.usageSubType} />
                      {uomMap["NO_OF_FLOORS"] !== undefined && <DetailItem label={t("NOC_NO_OF_FLOORS")} value={String(uomMap["NO_OF_FLOORS"])} />}
                      {uomMap["NO_OF_BASEMENTS"] !== undefined && (
                        <DetailItem label={t("NOC_NO_OF_BASEMENTS")} value={String(uomMap["NO_OF_BASEMENTS"])} />
                      )}
                      {uomMap["BUILTUP_AREA"] !== undefined && (
                        <DetailItem label={t("NOC_GROUND_FLOOR_BUILTUP_AREA")} value={`${uomMap["BUILTUP_AREA"]} sq.m`} />
                      )}
                      {uomMap["HEIGHT_OF_BUILDING"] !== undefined && (
                        <DetailItem label={t("NOC_HEIGHT_OF_BUILDING")} value={`${uomMap["HEIGHT_OF_BUILDING"]} m`} />
                      )}
                      {b.landArea ? <DetailItem label={t("NOC_PLOT_AREA")} value={`${b.landArea} sq.m`} /> : null}
                      {b.totalCoveredArea ? <DetailItem label={t("NOC_COVERED_AREA")} value={`${b.totalCoveredArea} sq.m`} /> : null}
                      {b.parkingArea ? <DetailItem label={t("NOC_PARKING_AREA")} value={`${b.parkingArea} sq.m`} /> : null}
                      {b.leftSurrounding && <DetailItem label={t("NOC_LEFT_SURROUNDING")} value={b.leftSurrounding} />}
                      {b.rightSurrounding && <DetailItem label={t("NOC_RIGHT_SURROUNDING")} value={b.rightSurrounding} />}
                      {b.frontSurrounding && <DetailItem label={t("NOC_FRONT_SURROUNDING")} value={b.frontSurrounding} />}
                      {b.backSurrounding && <DetailItem label={t("NOC_BACK_SURROUNDING")} value={b.backSurrounding} />}
                    </div>
                  </div>
                );
              })}
            </div>
          </DetailCard>
        )}

        {/* Payment Details */}
        {payment && (
          <DetailCard title={t("NOC_PAYMENT_DETAILS")}>
            <div className="digit-details-kv-grid digit-details-kv-grid--four">
              <DetailItem label={t("PAYMENT_AMOUNT_PAID")} value={`₹ ${payment.totalAmountPaid?.toLocaleString("en-IN") || "-"}`} />
              <DetailItem label={t("PAYMENT_MODE")} value={payment.paymentMode} />
              <DetailItem label={t("PAYMENT_RECEIPT_NUMBER")} value={paymentDetail?.receiptNumber} />
              <DetailItem label={t("PAYMENT_TRANSACTION_DATE")} value={formatDate(payment.transactionDate)} />
            </div>
          </DetailCard>
        )}

        {/* Outstanding bill, shown until the fee is paid */}
        {isPendingPayment && !payment && (isBillLoading || bill) && (
          <DetailCard title={t("NOC_PAYMENT_DETAILS")}>
            {isBillLoading ? (
              <Loader />
            ) : (
              <div className="digit-details-kv-grid digit-details-kv-grid--four">
                {billTaxHeads.map((head, index) => (
                  <DetailItem key={head.id || index} label={t(head.taxHeadCode)} value={`₹ ${(head.amount ?? 0).toLocaleString("en-IN")}`} />
                ))}
                <DetailItem
                  label={translateWithFallback(t, "PAYMENT_CS_TOTAL_AMOUNT_DUE", "Total Amount Due")}
                  value={`₹ ${(bill.totalAmount ?? 0).toLocaleString("en-IN")}`}
                />
              </div>
            )}
          </DetailCard>
        )}

        {/* Documents */}
        {remainingDocs?.length > 0 && (
          <DetailCard title={t("NOC_DOCUMENTS")} count={remainingDocs.length}>
            <DocumentCards documents={remainingDocs} t={t} />
          </DetailCard>
        )}

        {/* Application Timeline */}
        <NewApplicationTimeline workflowDetails={workflowDetails} tenantId={fireNOC?.fireNOCDetails?.tenantId || tenantId} t={t} />
        {/* {workflow.length > 0 && (
          <Card style={{ marginTop: "16px" }}>
            <CardSectionHeader>{t("NOC_APPLICATION_TIMELINE")}</CardSectionHeader>
            <div style={{ paddingTop: "8px" }}>
             { console.log("workflow",workflow) }
              {workflow.map((step, idx) => {
                const stStatus = step.state?.applicationStatus;
                const dotColor =
                  stStatus === "APPROVED" ? "#00703c" :
                    stStatus === "REJECTED" || stStatus === "CANCELLED" ? "#d4351c" : "#1858b8";
                return (
                  <div key={step.id || idx} style={{ display: "flex", alignItems: "flex-start" }}>
                    <div style={{ display: "flex", flexDirection: "column", alignItems: "center", marginRight: "16px" }}>
                      <div style={{ width: "12px", height: "12px", borderRadius: "50%", background: dotColor, flexShrink: 0 }} />
                      {idx < workflow.length - 1 && (
                        <div style={{ width: "2px", background: "#b0bec5", flexGrow: 1, minHeight: "24px", marginTop: "2px" }} />
                      )}
                    </div>
                    <div style={{ flex: 1, paddingBottom: idx === workflow.length - 1 ? 0 : "20px" }}>
                      <div style={{ fontWeight: "600", fontSize: "14px", color: "#0b0c0c" }}>
                        {t(`WF_${stStatus || step.action}`) !== `WF_${stStatus || step.action}` ? t(`WF_${stStatus || step.action}`) : (stStatus || step.action || "-")}
                      </div>
                      {step.action && (
                        <div style={{ fontSize: "12px", color: "#505A5F", marginTop: "2px" }}>
                          {t("NOC_WF_ACTION")}: <strong>{step.action}</strong>
                        </div>
                      )}
                      {step.assigner?.name && (
                        <div style={{ fontSize: "12px", color: "#505A5F" }}>
                          {t("NOC_WF_BY")}: {step.assigner.name}
                        </div>
                      )}
                      {step.auditDetails?.createdTime && (
                        <div style={{ fontSize: "12px", color: "#888", marginTop: "2px" }}>
                          {formatDate(step.auditDetails.createdTime)}
                        </div>
                      )}
                      {step.comment && (
                        <div style={{ fontSize: "12px", color: "#505A5F", fontStyle: "italic", marginTop: "2px" }}>
                          "{step.comment}"
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </Card>
        )} */}
      </div>
      {isPendingPayment && (
        <ActionBar>
          <SubmitBar
            label={t("NOC_PAY_NOW")}
            onSubmit={() => {
              const redirectPath = isEmployee
                ? `/digit-ui/employee/payment/collect/FIRENOC/${applicationNo}/${tenantId}?tenantId=${tenantId}`
                : `/digit-ui/citizen/payment/collect/FIRENOC/${applicationNo}?tenantId=${tenantId}`;
              history.push(redirectPath);
            }}
          />
        </ActionBar>
      )}
      {isResumable && (
        <ActionBar>
          <SubmitBar
            label={t("TL_RESUME_APPLICATION")}
            onSubmit={() => {
              const basePath = "/digit-ui/citizen/firenoc";
              history.push(`${basePath}/edit-application/${applicationNo}?tenantId=${tenantId}`);
            }}
          />
        </ActionBar>
      )}

      {(() => {
        // Only inject EDIT manually as a nav shortcut.
        const hasEditInWorkflow = (actions || []).some((a) => a.action === "EDIT");
        const editItem = isEditable && !hasEditInWorkflow ? [{ action: "EDIT", _isNavAction: true }] : [];
        // Filter EDIT from workflow actions only if we injected it manually (avoid duplicate)
        let filteredActions = (actions || []).filter((a) => a.action !== "EDIT");
        // If the application is in INITIATED stage, only show the APPLY action
        if (appStatus === "INITIATED") {
          filteredActions = filteredActions.filter((a) => a.action === "APPLY");
        }
        const menuActions = [...editItem, ...filteredActions]?.filter((action) => action?.action != "ADHOC");
        if (menuActions.length === 0) return null;
        return (
          <ActionBar>
            {displayMenu ? (
              <Menu
                localeKeyPrefix={`WF_EMPLOYEE_NOC`}
                options={menuActions}
                optionKey={"action"}
                t={(key) => {
                  if (key === "WF_EMPLOYEE_NOC_EDIT") return t("COMMON_EDIT") !== "COMMON_EDIT" ? t("COMMON_EDIT") : "Edit";
                  if (key === "WF_EMPLOYEE_NOC_RESUBMIT") return t("NOC_RESUBMIT") !== "NOC_RESUBMIT" ? t("NOC_RESUBMIT") : "Resubmit";
                  return customT(key);
                }}
                onSelect={onActionSelect}
              />
            ) : null}
            <SubmitBar ref={menuRef} label={t("WF_TAKE_ACTION")} onSubmit={() => setDisplayMenu(!displayMenu)} />
          </ActionBar>
        );
      })()}

      {showModal ? (
        <NOCModal
          t={t}
          action={selectedAction}
          tenantId={tenantId}
          state={tenantId?.split(".")[0]}
          getEmployees={getEmployees}
          id={applicationNo}
          applicationDetails={{ Noc: [fireNOC] }}
          applicationData={[fireNOC]}
          closeModal={() => setShowModal(false)}
          submitAction={submitAction}
          actionData={wfdata?.timeline}
          workflowDetails={wfdata}
          showToast={showToast}
          setShowToast={setShowToast}
          closeToast={() => setShowToast(null)}
          businessService={details?.additionalDetails?.businessService || "FIRENOC"}
          moduleCode="FIRENOC"
          isEmployee={isEmployee}
        />
      ) : null}

      {showToast && (
        <Toast error={showToast?.error} warning={showToast?.warning} label={t(showToast?.message)} isDleteBtn={true} onClose={() => setShowToast(null)} />
      )}
    </div>
  );
};

export default FireNOCApplicationOverview;
