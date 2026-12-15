import {
  BreakLine,
  Card,
  CardSectionHeader,
  CardSubHeader,
  CheckPoint,
  ConnectingCheckPoints,
  Loader,
  Row,
  Toast,
  StatusTable,
  LinkButton,
  ActionBar,
  SubmitBar,
  Table,
  Modal,
  Dropdown,
  DocumentSVG,
  WrapUnMaskComponent,
} from "@mseva/digit-ui-react-components";
import { values } from "lodash";
import React, { Fragment, useEffect, useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, useHistory } from "react-router-dom";
import BPADocuments from "./BPADocuments";
import InspectionReport from "./InspectionReport";
import NOCDocuments from "./NOCDocuments";
import PermissionCheck from "./PermissionCheck";
import PropertyDocuments from "./PropertyDocuments";
import PropertyEstimates from "./PropertyEstimates";
import PropertyFloors from "./PropertyFloors";
import PropertyOwners from "./PropertyOwners";
import ScruntinyDetails from "./ScruntinyDetails";
import SubOccupancyTable from "./SubOccupancyTable";
import TLCaption from "./TLCaption";
import TLTradeAccessories from "./TLTradeAccessories";
import TLTradeUnits from "./TLTradeUnits";
import WSAdditonalDetails from "./WSAdditonalDetails";
import WSFeeEstimation from "./WSFeeEstimation";
// import WSInfoLabel from "../../../ws/src/pageComponents/WSInfoLabel";
import DocumentsPreview from "./DocumentsPreview";
import InfoDetails from "./InfoDetails";
import ViewBreakup from "./ViewBreakup";
import ArrearSummary from "../../../common/src/payments/citizen/bills/routes/bill-details/arrear-summary";
import AssessmentHistory from "./AssessmentHistory";
import { getOrderDocuments } from "../../../obps/src/utils";
import DcbTable from "./DcbTable";
import ApplicationHistory from "./ApplicationHistory";
import PaymentHistory from "./PaymentHistory";
import ApplicationTimeline from "./ApplicationTimeline";
import NewApplicationTimeline from "./NewApplicationTimeline";

const CloseIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF">
    <path d="M0 0h24v24H0V0z" fill="none" />
    <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
  </svg>
);

const CloseBtn = (props) => (
  <div className="icon-bg-secondary" onClick={props.onClick}>
    <CloseIcon />
  </div>
);
const PTActionButton = ({ label, color, hoverColor, icon, onClick }) => {
  const [hovered, setHovered] = React.useState(false);
  return (
    <button
      onClick={onClick}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      style={{
        display: "inline-flex",
        alignItems: "center",
        gap: "8px",
        padding: "10px 20px",
        border: "none",
        borderRadius: "8px",
        background: hovered ? hoverColor : color,
        color: "#ffffff",
        fontSize: "14px",
        fontWeight: "600",
        cursor: "pointer",
        transition: "background 0.2s ease, box-shadow 0.2s ease, transform 0.15s ease",
        whiteSpace: "nowrap",
        boxShadow: hovered ? `0 6px 16px ${color}55` : `0 2px 6px ${color}33`,
        transform: hovered ? "translateY(-2px)" : "translateY(0)",
        letterSpacing: "0.01em",
      }}
    >
      {icon}
      {label}
    </button>
  );
};
function ApplicationDetailsContent({
  applicationDetails,
  demandData,
  workflowDetails,
  isDataLoading,
  applicationData,
  totalDemandTax,

  businessService,
  timelineStatusPrefix,
  id,
  showTimeLine = true,
  statusAttribute = "status",
  paymentsList,
  oldValue,
  isInfoLabel = false,
  propertyId,
  moduleCode,
  showHistory = true,
}) {
  const { t } = useTranslation();
  const history = useHistory();
  const tenantId = Digit.ULBService.getCurrentTenantId();
  const [showToast, setShowToast] = useState(null);
  const [payments, setPayments] = useState([]);
  const [showAccessModal, setShowAccessModal] = useState(false);
  const [selectedFinancialYear, setSelectedFinancialYear] = useState(null);
  const [financialYears, setFinancialYears] = useState([]);
  const isCitizen = window.location.href.includes("citizen");
  const { isLoading: financialYearsLoading, data: financialYearsData } = Digit.Hooks.useCustomMDMS(Digit.ULBService.getStateId(), "egf-master", [
    { name: "FinancialYear", filter: "[?(@.module == 'PT')]" },
  ]);
  const currentPropertyId = applicationDetails?.applicationData?.propertyId || propertyId;
  const isPTLocation = window.location.href.includes("/pt/");
  const { data: propertySearchData, revalidate: revalidatePropertySearch } = Digit.Hooks.pt.usePropertySearch(
    {
      tenantId,
      filters: { propertyIds: currentPropertyId },
    },
    {
      enabled: Boolean(isPTLocation && currentPropertyId),
    }
  );

  // refetch property search on page load (and whenever the property id becomes available)
  useEffect(() => {
    if (isPTLocation && currentPropertyId) revalidatePropertySearch();
  }, [currentPropertyId]);

  useEffect(() => {
    if (financialYearsData?.["egf-master"]?.["FinancialYear"]) {
      const sorted = [...financialYearsData["egf-master"]["FinancialYear"]].sort(
        (a, b) => b.startingDate - a.startingDate
      );
      setFinancialYears(sorted);
    }
  }, [financialYearsData]);
  let isEditApplication = window.location.href.includes("editApplication") && window.location.href.includes("bpa");
  const ownersSequences = applicationDetails?.applicationData?.owners;

  function routeTo(jumpTo) {
    window.open(jumpTo, "_blank");
  }

  const documentsColumns = [
    {
      Header: t("BPA_DOCUMENT_DETAILS_LABEL"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "url",
      Cell: ({ value }) =>
        value ? <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => routeTo(value)} /> : t("CS_NA"),
    },
  ];


  // ISSUE 9 FIX: Fetch payment history for WS applications
  useEffect(() => {
    const fetchPaymentHistory = async () => {
      if (window.location.href.includes("employee/ws") && applicationData?.connectionNo) {
        try {
          // Determine businessService from serviceType (handle both SEWERAGE and SEWARAGE typo)
          const businessService = applicationData?.serviceType === "SEWERAGE" || applicationData?.serviceType === "SEWARAGE" ? "SW" : "WS";

          const requestParams = {
            tenantId: applicationData?.tenantId || tenantId,
            filters: {
              consumerCodes: applicationData?.connectionNo,
              consumerCode: applicationData?.connectionNo,
            },
            BusinessService: businessService,
          };

          const paymentData = await Digit.WSService.paymentsearch(requestParams);
          if (Array.isArray(paymentData) && paymentData.length > 0) {
            setPayments(paymentData);
          } else if (paymentData?.Payments && paymentData.Payments.length > 0) {
            setPayments(paymentData.Payments);
          }
        } catch (error) {

        }
      }
    };
    fetchPaymentHistory();
  }, [applicationData?.connectionNo, applicationData?.serviceType, tenantId]);

  function OpenImage(imageSource, index, thumbnailsToShow) {
    window.open(thumbnailsToShow?.fullImage?.[0], "_blank");
  }

  const [fetchBillData, updatefetchBillData] = useState({});
  const [assessmentDetails, setAssessmentDetails] = useState();
  const [filtered, setFiltered] = useState([]);
  const setBillData = async (tenantId, propertyIds, updatefetchBillData, updateCanFetchBillData) => {
    const assessmentData = await Digit.PTService.assessmentSearch({ tenantId, filters: { propertyIds } });
    let billData = {};
    if (assessmentData?.Assessments?.length > 0) {
      const activeRecords = assessmentData.Assessments.filter((a) => a.status === "ACTIVE");

      // Helper to normalize timestamp to date only (midnight)
      function normalizeDate(timestamp) {
        const date = new Date(timestamp);
        date.setHours(0, 0, 0, 0);
        return date.getTime();
      }

      const latestMap = new Map();

      activeRecords.forEach((record) => {
        const normalizedDate = normalizeDate(record.assessmentDate);
        const key = `${normalizedDate}_${record.financialYear}`;
        const existing = latestMap.get(key);

        if (!existing || record.createdDate > existing.createdDate) {
          latestMap.set(key, record);
        }
      });

      // Step 3: Convert grouped object to array
      const filteredAssessment = Array.from(latestMap.values());
      setFiltered(filteredAssessment);

      setAssessmentDetails(assessmentData?.Assessments);
      billData = await Digit.PaymentService.fetchBill(tenantId, {
        businessService: "PT",
        consumerCode: propertyIds,
      });
    }
    updatefetchBillData(billData);
    updateCanFetchBillData({
      loading: false,
      loaded: true,
      canLoad: true,
    });
  };
  const [billData, updateCanFetchBillData] = useState({
    loading: false,
    loaded: false,
    canLoad: false,
  });

  if (applicationData?.status == "ACTIVE" && !billData.loading && !billData.loaded && !billData.canLoad) {
    updateCanFetchBillData({
      loading: false,
      loaded: false,
      canLoad: true,
    });
  }
  if (billData?.canLoad && !billData.loading && !billData.loaded) {
    updateCanFetchBillData({
      loading: true,
      loaded: false,
      canLoad: true,
    });
    setBillData(applicationData?.tenantId || tenantId, applicationData?.propertyId, updatefetchBillData, updateCanFetchBillData);
  }
  const convertEpochToDateDMY = (dateEpoch) => {
    if (dateEpoch == null || dateEpoch == undefined || dateEpoch == "") {
      return "NA";
    }
    const dateFromApi = new Date(dateEpoch);
    let month = dateFromApi.getMonth() + 1;
    let day = dateFromApi.getDate();
    let year = dateFromApi.getFullYear();
    month = (month > 9 ? "" : "0") + month;
    day = (day > 9 ? "" : "0") + day;
    return `${day}/${month}/${year}`;
  };
  const getTimelineCaptions = (checkpoint, index = 0, timeline) => {
    // Issue 18 Fix: Add null checks for timeline data to prevent undefined errors
    if (!checkpoint) return null;

    if (checkpoint.state === "OPEN" || (checkpoint.status === "INITIATED" && !window.location.href.includes("/obps/"))) {
      const caption = {
        date: convertEpochToDateDMY(applicationData?.auditDetails?.createdTime),
        source: applicationData?.channel || "",
      };
      return <TLCaption data={caption} />;
    } else if (window.location.href.includes("/obps/") || window.location.href.includes("/noc/") || window.location.href.includes("/ws/")) {
      // const privacy = {
      //   uuid: checkpoint?.assignes?.[0]?.uuid,
      //   fieldName: "mobileNumber",
      //   model: "User",
      //   showValue: false,
      //   loadData: {
      //     serviceName: "/egov-workflow-v2/egov-wf/process/_search",
      //     requestBody: {},
      //     requestParam: { tenantId: applicationDetails?.tenantId, businessIds: applicationDetails?.applicationNo, history: true },
      //     jsonPath: "ProcessInstances[0].assignes[0].mobileNumber",
      //     isArray: false,
      //     d: (res) => {
      //       let resultstring = "";
      //       resultstring = `+91 ${_.get(res, `ProcessInstances[${index}].assignes[0].mobileNumber`)}`;
      //       return resultstring;
      //     },
      //   },
      // };
      // Issue 18 Fix: Safe access to timeline array with proper bounds checking

      const privacy = {
        // <CHANGE> Use checkpoint.assigner.uuid instead of checkpoint.assignes[0].uuid
        uuid: checkpoint?.assigner?.uuid || checkpoint?.assignes?.[0]?.uuid,
        fieldName: "mobileNumber",
        model: "User",
        showValue: false,
        loadData: {
          serviceName: "/egov-workflow-v2/egov-wf/process/_search",
          requestBody: {},
          requestParam: { tenantId: applicationDetails?.tenantId, businessIds: applicationDetails?.applicationNo, history: true },
          jsonPath: "ProcessInstances[0].assignes[0].mobileNumber",
          isArray: false,
          d: (res) => {
            let resultstring = "";
            // <CHANGE> Try both assigner and assignes paths
            resultstring = `+91 ${_.get(res, `ProcessInstances[${index}].assigner.mobileNumber`) || _.get(res, `ProcessInstances[${index}].assignes[0].mobileNumber`)
              }`;
            return resultstring;
          },
        },
      };

      const previousCheckpoint = timeline && Array.isArray(timeline) && index > 0 && index - 1 < timeline.length ? timeline[index - 1] : null;

      const caption = {
        date: checkpoint?.auditDetails?.lastModified,
        // <CHANGE> Use checkpoint.assigner instead of checkpoint.assignes[0]
        name: checkpoint?.assigner?.name || checkpoint?.assignes?.[0]?.name || "N/A",
        mobileNumber:
          applicationData?.processInstance?.assignes?.[0]?.uuid === checkpoint?.assigner?.uuid &&
            applicationData?.processInstance?.assignes?.[0]?.mobileNumber
            ? applicationData?.processInstance?.assignes?.[0]?.mobileNumber
            : checkpoint?.assigner?.mobileNumber || checkpoint?.assignes?.[0]?.mobileNumber || "N/A",
        comment: checkpoint?.comment ? t(checkpoint.comment) : "",
        wfComment: previousCheckpoint ? previousCheckpoint.wfComment || [] : [],
        thumbnailsToShow: checkpoint?.thumbnailsToShow || [],
      };

      return <TLCaption data={caption} OpenImage={OpenImage} privacy={privacy} />;
    } else {
      const caption = {
        date: convertEpochToDateDMY(applicationData?.auditDetails?.lastModifiedTime),
        name: checkpoint?.assignes?.[0]?.name || "N/A",
        wfComment: checkpoint?.wfComment || [],
        mobileNumber: checkpoint?.assignes?.[0]?.mobileNumber || "N/A",
      };

      return <TLCaption data={caption} />;
    }
  };

  const getTranslatedValues = (dataValue, isNotTranslated) => {
    if (dataValue) {
      return !isNotTranslated ? t(dataValue) : dataValue;
    } else {
      return t("NA");
    }
  };

  const checkLocation =
    window.location.href.includes("employee/tl") || window.location.href.includes("employee/obps") || window.location.href.includes("employee/noc");
  const isNocLocation = window.location.href.includes("employee/noc");
  const isBPALocation = window.location.href.includes("employee/obps");
  const isWS = window.location.href.includes("employee/ws");

  const getRowStyles = () => {
    if (window.location.href.includes("employee/obps") || window.location.href.includes("employee/noc")) {
      return { justifyContent: "space-between", fontSize: "16px", lineHeight: "19px", color: "#0B0C0C" };
    } else if (checkLocation) {
      return { justifyContent: "space-between", fontSize: "16px", lineHeight: "19px", color: "#0B0C0C" };
    } else {
      return {};
    }
  };

  const getTableStyles = () => {
    if (window.location.href.includes("employee/obps") || window.location.href.includes("employee/noc")) {
      return { position: "relative", marginTop: "19px" };
    } else if (checkLocation) {
      return { position: "relative", marginTop: "19px" };
    } else {
      return {};
    }
  };
  const tableStyles = {
    table: {
      border: "2px solid black",
      width: "100%",
      fontFamily: "sans-serif",
    },
    td: {
      padding: "10px",
      border: "1px solid black",
      textAlign: "center",
    },
    th: {
      padding: "10px",
      border: "1px solid black",
      textAlign: "center",
    },
  };

  const getMainDivStyles = () => {
    if (
      window.location.href.includes("employee/obps") ||
      window.location.href.includes("employee/noc") ||
      window.location.href.includes("employee/ws")
    ) {
      return {};
    } else if (checkLocation) {
      return {};
    } else {
      return {};
    }
  };

  const getTextValue = (value) => {
    if (value?.skip) return value.value;
    else if (value?.isUnit) return value?.value ? `${getTranslatedValues(value?.value, value?.isNotTranslated)} ${t(value?.isUnit)}` : t("N/A");
    else return value?.value ? getTranslatedValues(value?.value, value?.isNotTranslated) : t("N/A");
  };

  const getClickInfoDetails = () => {
    if (window.location.href.includes("disconnection") || window.location.href.includes("application")) {
      // return "WS_DISCONNECTION_CLICK_ON_INFO_LABEL";
    } else {
      // return "WS_CLICK_ON_INFO_LABEL";
    }
  };

  const [showAllTimeline, setShowAllTimeline] = useState(false);
  const getClickInfoDetails1 = () => {
    if (window.location.href.includes("disconnection") || window.location.href.includes("application")) {
      // return "WS_DISCONNECTION_CLICK_ON_INFO1_LABEL";
    } else {
      return "";
    }
  };
  const toggleTimeline = () => {
    setShowAllTimeline((prev) => !prev);
  };
  const totalDemandInterest = demandData?.reduce((sum, item) => sum + item.demandInterest, 0);
  const totalDemandPenality = demandData?.reduce((sum, item) => sum + item.demandPenality, 0);
  const totalCollectionTax = demandData?.reduce((sum, item) => sum + item.collectionTax, 0);
  const totalCollectionInterest = demandData?.reduce((sum, item) => sum + item.collectionInterest, 0);
  const totalCollectionPenality = demandData?.reduce((sum, item) => sum + item.collectionPenality, 0);
  const totalBalanceTax = demandData?.reduce((sum, item) => sum + item.balanceTax, 0);
  const totalBalanceInterest = demandData?.reduce((sum, item) => sum + item.balanceInterest, 0);
  const totalBalancePenality = demandData?.reduce((sum, item) => sum + item.balancePenality, 0);

  const closeToast = () => {
    setShowToast(null);
  };

  // (Redirect handled centrally in ApplicationDetails template on mutation success)

  // const PROPERTY_UPDATE_URL = "https://mseva-uat.lgpunjab.gov.in/property-services/property/_update?tenantId=pb.testing&propertyIds=PT-1012-2017548";
  const updatePropertyStatus = async (propertyData, status, propertyIds) => {
    const confirm = window.confirm(`Are you sure you want to make this property ${status}?`);
    if (!confirm) return;

    const payload = {
      ...propertyData,
      status: status,
      isactive: status === "ACTIVE",
      isinactive: status === "INACTIVE",
      creationReason: "STATUS",
      additionalDetails: {
        ...(propertyData.additionalDetails || {}),
        propertytobestatus: status,   // "ACTIVE" or "INACTIVE" based on what's being triggered
      },
      workflow: {
        ...propertyData.workflow,
        businessService: "PT.CREATE",
        action: "OPEN",
        moduleName: "PT",
      },
    };
    try {
      //debugger
      const response = await Digit.PTService.update({ Property: { ...payload } }, tenantId, propertyIds);
      if (response && response.Properties && response.Properties.length > 0) {
        // refetch the property search so propertyStatus / propertyDocumentValues pick up the new status
        //await revalidatePropertySearch();
        //console.log("propertySearchDataafter1",propertySearchData)
        if (status === "INACTIVE") {
          alert("Application is in workflow first approve the application");
        } else {
          alert(`Property marked as ${status} successfully!`);
        }
        window.location.href = window.location.pathname + "?_t=" + new Date().getTime();
      } else {
        alert("Failed to update property status.");
      }
    } catch (err) {

      alert(`Something went wrong while making the property ${status}.`);
    }
  };
  //console.log("propertySearchDatabefore",propertySearchData)
  const applicationData_pt = applicationDetails?.applicationData;
  const propertyIds = currentPropertyId || "";
  const propertyStatus = propertySearchData?.Properties?.[0]?.status || applicationDetails?.applicationData?.status;
const propertyDocumentValues =
  propertySearchData?.Properties?.[0]?.documents ||
  applicationDetails?.applicationData?.documents ||
  [];

  const propertyDocuments = propertyDocumentValues.length
    ? [
      {
        title: "PT_PROPERTY_DOCUMENTS",
        values: propertyDocumentValues.map((doc) => ({
          ...doc,
          title: doc.documentType,
        })),
      },
    ]
    : [];
  const PropertyInActive = () => {
    if (window.location.href.includes("employee")) {
      if (propertyStatus !== "ACTIVE") {
        alert("This operation is not allowed as Property is not active.");
        return;
      }

      updatePropertyStatus(applicationData_pt, "INACTIVE", propertyIds);
    } else {
      alert("You are not authorized to change the property status.");
    }
  };

  const PropertyActive = () => {
    //debugger
    //console.log("propertySearchDataafter2",propertySearchData)
    if (window.location.href.includes("employee")) {
      if (propertyStatus === "INWORKFLOW") {
        alert("This operation is not allowed as Property is in INWORKFLOW.");
        return;
      }

      if (propertyStatus === "INACTIVE") {
        updatePropertyStatus(applicationData_pt, "ACTIVE", propertyIds);
      } else if (propertyStatus === "ACTIVE") {
        alert("Property is already active.");
      }
    } else {
      alert("You are not authorized to change the property status.");
    }
  };
  // const PropertyInActive = () => updatePropertyStatus(applicationData_pt, "INACTIVE", propertyIds);
  // const PropertyActive = () => updatePropertyStatus(applicationData_pt, "ACTIVE", propertyIds);

  const EditProperty = () => {
    const pID = applicationDetails?.applicationData?.propertyId;
    if (pID) {
      if (window.location.href.includes("employee")) {
        if (applicationDetails?.applicationData?.status === "INACTIVE") {
          alert("Property is inactive, cannot edit.");
          return;
        } else if (applicationDetails?.applicationData?.status === "INWORKFLOW") {
          alert("Property is in workflow, cannot edit.");
          return;
        } else if (applicationDetails?.applicationData?.status === "ACTIVE") {
          history.push({ pathname: `/digit-ui/employee/pt/edit-application/${pID}` });
        }
      } else {
        if (applicationDetails?.applicationData?.status === "INACTIVE") {
          alert("Property is inactive, cannot edit.");
          return;
        } else if (applicationDetails?.applicationData?.status === "INWORKFLOW") {
          alert("Property is in workflow, cannot edit.");
          return;
        } else if (applicationDetails?.applicationData?.status === "ACTIVE") {
          history.push({ pathname: `/digit-ui/citizen/pt/property/edit-application/${pID}` });
        }
      }
    }
    // alert("edit property");
  };
  const AccessProperty = () => {
    if (["INACTIVE", "INWORKFLOW"].includes(propertyStatus?.toUpperCase())) {
      alert("This operation is not allowed as Property is in INWORKFLOW or Inactive.");
      return;
    }

    setSelectedFinancialYear(null);
    setShowAccessModal(true);
  };

  const handleAccessPropertySubmit = () => {
    if (!selectedFinancialYear) return;
    const pID = applicationDetails?.applicationData?.propertyId || propertyId;
    setShowAccessModal(false);
    const isEmployee = window.location.href.includes("employee");
    const pathname = isEmployee
      ? `/digit-ui/employee/pt/assessment-details/${pID}`
      : `/digit-ui/citizen/pt/property/assessment-details/${pID}`;
    history.replace({
      pathname,
      state: {
        Assessment: {
          financialYear: selectedFinancialYear?.name || selectedFinancialYear?.code,
          propertyId: pID,
          tenantId: applicationData?.tenantId || tenantId,
          source: applicationData?.source,
          channel: applicationData?.channel,
          assessmentDate: Date.now(),
        },
      },
    });
  };

  useEffect(() => {
    const isWSModule =
      moduleCode === "WS" || moduleCode === "SW" || window.location.href.includes("employee/ws") || window.location.href.includes("/ws/");

    if (isWSModule) {
      return;
    }

    // Handle TL payment history separately using applicationNumber
    if (moduleCode === "TL") {
      const appNo = applicationData?.applicationNumber;
      if (!appNo) return;
      Digit.PaymentService.recieptSearch(applicationData?.tenantId || tenantId, "TL", { consumerCodes: appNo })
        .then((response) => {

          if (response?.Payments?.length > 0) {
            setPayments(response.Payments);
          }
        })
        .catch((error) => {

        });
      return;
    }

    // Only proceed for PT and BPREG modules
    if (!currentPropertyId && !propertyId) {
      return;
    }

    try {
      const consumerCodesList = [currentPropertyId, propertyId].filter((value, index, self) => value && self.indexOf(value) === index);
      let filters = {
        consumerCodes: consumerCodesList.join(","),
      };
      const auth = true;

      const actualQueryTenantId = applicationData?.tenantId || tenantId;

      if (moduleCode === "BPAREG") {
        Digit.OBPSService.paymentsearch({ tenantId: actualQueryTenantId, filters: filters, auth: auth }).then((response) => {
          setPayments(response?.Payments);
        });
      } else if (moduleCode === "PT") {
        Digit.PTService.paymentsearch({ tenantId: actualQueryTenantId, filters: filters, auth: auth, isCitizen: isCitizen }).then((response) => {
          setPayments(response?.Payments);
        });
      }
    } catch (error) {

    }
  }, [moduleCode, propertyId, tenantId, applicationData?.applicationNumber, applicationData?.tenantId]);

  /* ------------------------------------------------------------------ */
  /*  Render — same layout & css classes as hrms/EmployeeDetails.js      */
  /* ------------------------------------------------------------------ */
  const appData = applicationDetails?.applicationData || applicationData || {};
  const sections = applicationDetails?.applicationDetails || [];
  const timeline = workflowDetails?.data?.timeline || [];
  const isEmployee = window.location.href.includes("employee");

  const heroName =
    appData?.owners?.find((o) => o?.status !== "INACTIVE")?.name ||
    appData?.owners?.[0]?.name ||
    (sections?.[0]?.title ? t(sections[0].title) : "NA");
  const heroId = appData?.propertyId || appData?.acknowldgementNumber || appData?.applicationNumber || id;
  const heroStatus = (isPTLocation ? propertyStatus : null) || appData?.status;
  const heroCreatedOn = appData?.auditDetails?.createdTime;

  const POSITIVE_STATUSES = ["ACTIVE", "APPROVED", "ISSUED", "PAID", "COMPLETED"];
  const NEGATIVE_STATUSES = ["INACTIVE", "REJECTED", "CANCELLED", "EXPIRED", "DEACTIVATED", "BLOCKED"];
  const statusUpper = String(heroStatus || "").toUpperCase();
  const statusPillClass = POSITIVE_STATUSES.includes(statusUpper)
    ? "digit-details-status-pill--active"
    : NEGATIVE_STATUSES.includes(statusUpper)
    ? "digit-details-status-pill--inactive"
    : "";

  const getInitials = (name) => {
    if (!name || typeof name !== "string") return "PT";
    const parts = name.trim().split(/\s+/).filter(Boolean);
    if (parts.length === 0) return "PT";
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  };

  const translateWithFallback = (key, fallback) => {
    const value = t(key);
    return value && value !== key ? value : fallback;
  };

  const renderKvValue = (value) => {
    if (value?.map === true && value?.value !== "N/A") {
      return <img src={t(value.value)} alt="" style={{ maxWidth: "100%" }} />;
    }
    if (value?.isLink === true) {
      return (
        <Link to={value?.to}>
          <span className="link" style={{ color: "#a82227" }}>
            {value?.value}
          </span>
        </Link>
      );
    }
    const text = window.location.href.includes("modify") ? value?.oldValue || value?.value || "" : getTextValue(value);
    if (value?.privacy) {
      return (
        <span style={{ display: "inline-flex", alignItems: "center", gap: "6px" }}>
          {text}
          <WrapUnMaskComponent value={text} iseyevisible={String(text || "").includes("*")} privacy={value.privacy} />
        </span>
      );
    }
    return text;
  };

  const renderTimelineCheckpoints = () => {
    if (timeline.length === 1) {
      return (
        <CheckPoint
          isCompleted={true}
          label={t(`${timelineStatusPrefix}${timeline[0]?.state}`)}
          customChild={getTimelineCaptions(timeline[0], 0, timeline)}
        />
      );
    }
    return (
      <ConnectingCheckPoints>
        {timeline.slice(0, showAllTimeline ? timeline.length : 2).map((checkpoint, index) => (
          <React.Fragment key={index}>
            <CheckPoint
              keyValue={index}
              isCompleted={index === 0}
              info={checkpoint.comment}
              label={t(`${timelineStatusPrefix}${checkpoint?.performedAction === "REOPEN" ? checkpoint?.performedAction : checkpoint?.[statusAttribute]}`)}
              customChild={getTimelineCaptions(checkpoint, index, timeline)}
            />
          </React.Fragment>
        ))}
      </ConnectingCheckPoints>
    );
  };

  return (
    <React.Fragment>
      <div className="digit-details-page">
        {/* Hero Summary Card */}
        <div className="digit-details-hero">
          <div className="digit-details-hero-left">
            <div className="digit-details-avatar">{getInitials(heroName)}</div>
            <div className="digit-details-hero-meta">
              <div className="digit-details-name-row">
                <h2 className="digit-details-name">{heroName}</h2>
                {heroStatus && (
                  <span className={`digit-details-status-pill ${statusPillClass}`}>
                    <span className="digit-details-status-dot" />
                    {t(heroStatus)}
                  </span>
                )}
              </div>
              <div className="digit-details-sub-row">
                {heroId && (
                  <span className="digit-details-id-chip">
                    {translateWithFallback("PT_PROPERTY_ID", "Property ID")}: {heroId}
                  </span>
                )}
                {appData?.acknowldgementNumber && appData?.acknowldgementNumber !== heroId && (
                  <span>
                    {translateWithFallback("PT_APPLICATION_NO", "Application No.")}: {appData.acknowldgementNumber}
                  </span>
                )}
                {heroCreatedOn && (
                  <span>
                    {translateWithFallback("CS_APPLICATION_DATE", "Created On")}: {convertEpochToDateDMY(heroCreatedOn)}
                  </span>
                )}
              </div>
            </div>
          </div>

          {isPTLocation && (
            <div className="digit-details-hero-actions">
              {isEmployee && (
                <React.Fragment>
                  <button type="button" className="digit-details-btn digit-details-btn--success" onClick={PropertyActive}>
                    {translateWithFallback("PT_MAKE_ACTIVE", "Make Active")}
                  </button>
                  <button type="button" className="digit-details-btn digit-details-btn--danger" onClick={PropertyInActive}>
                    {translateWithFallback("PT_MAKE_INACTIVE", "Make Inactive")}
                  </button>
                </React.Fragment>
              )}
              <button type="button" className="digit-details-btn digit-details-btn--primary" onClick={EditProperty}>
                {translateWithFallback("PT_EDIT_PROPERTY", "Edit Property")}
              </button>
              <button type="button" className="digit-details-btn digit-details-btn--primary" onClick={AccessProperty}>
                {translateWithFallback("PT_ASSESS_PROPERTY", "Assess Property")}
              </button>
            </div>
          )}
        </div>

        {/* Detail Sections */}
        {sections.map((detail, index) => {
          const values = detail?.title && !detail?.title.includes("NOC") ? detail?.values || [] : [];
          return (
            <div className="digit-details-card" key={index}>
              {detail?.title && (
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{t(detail.title)}</h3>
                  {detail?.Component ? <detail.Component /> : null}
                </div>
              )}

              {detail?.isTable && (
                <div className="digit-details-subcard" style={{ overflowX: "auto", marginBottom: "12px" }}>
                  <table style={{ tableLayout: "fixed", width: "100%", borderCollapse: "collapse" }}>
                    <thead>
                      <tr style={{ textAlign: "left" }}>
                        {detail?.headers?.map((header, hIdx) => (
                          <th key={hIdx} className="digit-details-kv-label" style={{ padding: "8px 8px 8px 0" }}>
                            {t(header)}
                          </th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {detail?.tableRows?.map((row, rIdx) => (
                        <tr
                          key={rIdx}
                          style={rIdx === detail.tableRows.length - 1 ? { borderTop: "1px solid #cbd9ee", fontWeight: 700 } : undefined}
                        >
                          {row.map((element, cIdx) => (
                            <td key={cIdx} className="digit-details-kv-value" style={{ padding: "8px 8px 8px 0", textAlign: "left" }}>
                              {t(element)}
                            </td>
                          ))}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}

              {values.length > 0 && (
                <div className="digit-details-kv-grid">
                  {values.map((value, vIdx) => (
                    <div className="digit-details-kv-item" key={`${value?.title}-${vIdx}`}>
                      <span className="digit-details-kv-label">{t(value?.title)}</span>
                      <span className="digit-details-kv-value">{renderKvValue(value)}</span>
                      {value?.caption && <span className="digit-details-kv-label">{value.caption}</span>}
                    </div>
                  ))}
                </div>
              )}

              {detail?.belowComponent && <detail.belowComponent />}
              {detail?.additionalDetails?.floors && <PropertyFloors floors={detail?.additionalDetails?.floors} />}
              {detail?.additionalDetails?.owners && <PropertyOwners owners={detail?.additionalDetails?.owners} />}
              {!isEditApplication && detail?.additionalDetails?.permissions && workflowDetails?.data?.nextActions?.length > 0 && (
                <PermissionCheck applicationData={appData} t={t} permissions={detail?.additionalDetails?.permissions} />
              )}

              {/* Documents with URL — same doc-card style as EmployeeDetails */}
              {detail?.additionalDetails?.documentsWithUrl?.[0]?.values?.length > 0 && (
                <div className="digit-details-docs">
                  {detail.additionalDetails.documentsWithUrl[0].values.map((doc, dIdx) => (
                    <a
                      key={dIdx}
                      className="digit-details-doc-card"
                      onClick={() => (doc?.url ? routeTo(doc.url) : null)}
                      style={!doc?.url ? { cursor: "default", opacity: 0.6 } : undefined}
                    >
                      <DocumentSVG width={64} height={76} />
                      <p className="digit-details-doc-name">{t(doc?.title) || t("CS_NA")}</p>
                    </a>
                  ))}
                </div>
              )}

              {detail?.additionalDetails?.taxHeadEstimatesCalculation && (
                <PropertyEstimates taxHeadEstimatesCalculation={detail?.additionalDetails?.taxHeadEstimatesCalculation} />
              )}
              {detail?.additionalDetails?.redirectUrl && (
                <div style={{ fontSize: "16px", lineHeight: "24px", padding: "10px 0px" }}>
                  <Link to={detail?.additionalDetails?.redirectUrl?.url}>
                    <span className="link" style={{ color: "#a82227" }}>
                      {detail?.additionalDetails?.redirectUrl?.title}
                    </span>
                  </Link>
                </div>
              )}
            </div>
          );
        })}

        {/* Assessment History */}
        {showHistory && assessmentDetails?.length > 0 && (
          <AssessmentHistory
            assessmentData={filtered}
            propertyId={currentPropertyId}
            tenantId={appData?.tenantId || tenantId}
            propertyStatus={propertyStatus}
            applicationData={applicationData}
          />
        )}

        {/* Payment History */}
        {showHistory && <PaymentHistory payments={payments} assessmentData={filtered} applicationData={applicationData} />}

        {/* Application History */}
        {showHistory && <ApplicationHistory applicationData={appData} />}

        {/* Property Documents */}
        {isPTLocation && propertyDocuments.length > 0 && <PropertyDocuments documents={propertyDocuments} />}

        {/* Timeline */}
        {showTimeLine && timeline.length > 0 && (
          <div className="digit-details-card" id="timeline">
            {(workflowDetails?.isLoading || isDataLoading) && <Loader />}
            {!workflowDetails?.isLoading && !isDataLoading && moduleCode === "PT" && (
              <NewApplicationTimeline workflowDetails={workflowDetails} t={t} />
            )}
            {!workflowDetails?.isLoading && !isDataLoading && moduleCode !== "PT" && (
              <React.Fragment>
                <div className="digit-details-card-header">
                  <h3 className="digit-details-card-title">{t("ES_APPLICATION_DETAILS_APPLICATION_TIMELINE")}</h3>
                  <span className="digit-details-count-badge">{timeline.length}</span>
                </div>
                {renderTimelineCheckpoints()}
                {timeline.length > 2 && (
                  <LinkButton label={showAllTimeline ? t("COLLAPSE") : t("VIEW_TIMELINE")} onClick={toggleTimeline} />
                )}
              </React.Fragment>
            )}
          </div>
        )}
      </div>

      {showAccessModal && (
        <Modal
          headerBarMain={<h1 className="heading-m">{t("PT_SELECT_FINANCIAL_YEAR")}</h1>}
          headerBarEnd={<CloseBtn onClick={() => setShowAccessModal(false)} />}
          actionCancelLabel={t("CORE_COMMON_CANCEL")}
          actionCancelOnSubmit={() => setShowAccessModal(false)}
          actionSaveLabel={t("PT_SELECT")}
          actionSaveOnSubmit={handleAccessPropertySubmit}
          isDisabled={!selectedFinancialYear}
        >
          {financialYearsLoading ? (
            <Loader />
          ) : (
            <div style={{ padding: "8px 0" }}>
              <Dropdown
                option={financialYears}
                optionKey="code"
                selected={selectedFinancialYear}
                select={setSelectedFinancialYear}
                placeholder={t("PT_SELECT_FINANCIAL_YEAR")}
              />
            </div>
          )}
        </Modal>
      )}
      {showToast && <Toast error={showToast.isError} label={t(showToast.label)} onClose={closeToast} isDleteBtn={"false"} />}
    </React.Fragment>
  );
}

export default ApplicationDetailsContent;
