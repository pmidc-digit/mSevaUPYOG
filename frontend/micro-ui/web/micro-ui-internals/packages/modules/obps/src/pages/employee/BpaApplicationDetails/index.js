import getApplicationStatusText from "../../../../../templates/ApplicationDetails/getApplicationStatusText";
import {
  ActionBar,
  BreakLine,
  Card,
  CardLabel,
  CardSectionHeader,
  CardSubHeader,
  CheckPoint,
  ConnectingCheckPoints,
  FormComposer,
  Header,
  LinkButton,
  Loader,
  MultiLink,
  PDFSvg,
  Row,
  StatusTable,
  SubmitBar,
  TextArea,
  TextInput,
  Toast,
  Table,
  CardHeader,
  Menu,
  Modal,
} from "@mseva/digit-ui-react-components";
import React, { useState, Fragment, useEffect, useMemo, useRef } from "react";
import { useParams, useHistory, useLocation } from "react-router-dom";
import { useTranslation } from "react-i18next";
// import { FormComposer, Header, Card, CardSectionHeader, PDFSvg, Loader, StatusTable, Row, ActionBar, SubmitBar, MultiLink, LinkButton, CardSubHeader, CardLabel, TextInput, TextArea, BreakLine } from "@mseva/digit-ui-react-components";
import ApplicationDetailsTemplate from "../../../../../templates/ApplicationDetails";
import { newConfig as newConfigFI } from "../../../config/InspectionReportConfig";
import get from "lodash/get";
import orderBy from "lodash/orderBy";
import {
  getBusinessServices,
  convertDateToEpoch,
  downloadPdf,
  printPdf,
  getBPAFormData,
  getOrderDocuments,
  getDocsFromFileUrls,
  scrutinyDetailsData,
  getApproveRejectComments,
  fetchUrl,
  decryptId,
  amountToWords,
  fetchOnlyUrl,
  fetchOnlyFileStore,
  formatDate,
  getBPAValidityDate,
} from "../../../utils";
import cloneDeep from "lodash/cloneDeep";
import ScruntinyDetails from "../../../../../templates/ApplicationDetails/components/ScruntinyDetails";
import BPADocuments from "../../../../../templates/ApplicationDetails/components/BPADocuments";
import SubOccupancyTable, {
  getFloorData,
  getSubOccupancyValues,
  tableHeader,
} from "../../../../../templates/ApplicationDetails/components/SubOccupancyTable";
import DocumentsPreview from "../../../../../templates/ApplicationDetails/components/DocumentsPreview";
import TLCaption from "../../../../../templates/ApplicationDetails/components/TLCaption";
import PropertyOwners from "../../../../../templates/ApplicationDetails/components/PropertyOwners";
import BPAActionModal from "../../../../../templates/ApplicationDetails/Modal/BPAActionModal";
import FeeEstimation from "../../../pageComponents/FeeEstimation";
import CitizenAndArchitectPhoto from "../../../pageComponents/CitizenAndArchitectPhoto";
import RichTextBox from "../components/RichTextBox";
import BPAApplicationTimeline from "../../citizen/BpaApplicationDetail/BPAApplicationTimeline";
import { SiteInspection } from "../../../pageComponents/SiteInspection";
import CustomLocationSearch from "../../../components/CustomLocationSearch";
import ApplicationTimeline from "../../../../../templates/ApplicationDetails/components/ApplicationTimeline";
import NewApplicationTimeline from "../../../../../templates/ApplicationDetails/components/NewApplicationTimeline";
import InspectionReport from "../../../pageComponents/InspectionReport";
import InspectionReportDisplay from "../../../pageComponents/InspectionReportDisplay";
import { LoaderNew } from "../../../components/LoaderNew";
import BPASitePhotographs from "../../../components/BPASitePhotographs";
import NocSitePhotographsBPA from "../../../components/NocSitePhotographsNew";
import BPADocumentChecklist from "../../../pageComponents/BPADocumentChecklist";
import PdfPreviewModal from "../../../components/PdfPreviewModal";
import getBPAAcknowledgement from "../../../../getBPAAcknowledgement";
import { useEmployeeZoneAccess } from "../../../../../core/src/hooks/useEmployeeZoneAccess";
import ZoneModal from "../../../components/ZoneModal";

const Close = () => (
  <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF">
    <path d="M0 0h24v24H0V0z" fill="none" />
    <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
  </svg>
);

const CloseBtn = (props) => {
  return (
    <div className="icon-bg-secondary" onClick={props.onClick}>
      <Close />
    </div>
  );
};

const RenderRow = ({ label, text, ...rest }) => {
  if (!text || text === "N/A" || text === "" || text === null || text === undefined || text === "0.00") return null;
  return <Row label={label} text={text} {...rest} />;
};

const BpaApplicationDetail = () => {
  const { bpaid, filestore } = useParams();
  const id = decryptId(bpaid);
  const { t } = useTranslation();
  const history = useHistory();
  const location = useLocation();
  const queryTenantId = new URLSearchParams(location?.search).get("tenantId");
  const fallbackTenantId = localStorage.getItem("Employee.tenant-id") || localStorage.getItem("tenant-id");
  const tenantId = queryTenantId || fallbackTenantId;
  const [showToast, setShowToast] = useState(null);
  const [canSubmit, setSubmitValve] = useState({});
  const defaultValues = {};
  const stateCode = Digit.ULBService.getStateId();
  // delete
  const [_formData, setFormData, _clear] = Digit.Hooks.useSessionStorage("store-data", null);
  const [mutationHappened, setMutationHappened, clear] = Digit.Hooks.useSessionStorage("EMPLOYEE_MUTATION_HAPPENED", false);
  const [successData, setsuccessData, clearSuccessData] = Digit.Hooks.useSessionStorage("EMPLOYEE_MUTATION_SUCCESS_DATA", {});
  const [error, setError] = useState(null);
  const stateId = Digit.ULBService.getStateId();
  const isMobile = window?.Digit?.Utils?.browser?.isMobile();
  const { isLoading: bpaDocsLoading, data: bpaDocs } = Digit.Hooks.obps.useMDMS(stateId, "BPA", ["DocTypeMapping"]);
  const [viewTimeline, setViewTimeline] = useState(false);
  let { data: newConfig } = Digit.Hooks.obps.SearchMdmsTypes.getFormConfig(tenantId, []);
  const [showAllTimeline, setShowAllTimeline] = useState(false);
  const [isFileLoading, setIsFileLoading] = useState(false);
  const [fileUrls, setFileUrls] = useState({});
  const [ownerFileUrls, setOwnerFileUrls] = useState({});
  const [isOwnerFileLoading, setIsOwnerFileLoading] = useState(false);

  let user = Digit.UserService.getUser();
  const menuRef = useRef();
  if (window.location.href.includes("/obps") || window.location.href.includes("/noc")) {
    const userInfos = sessionStorage.getItem("Digit.citizen.userRequestObject");
    const userInfo = userInfos ? JSON.parse(userInfos) : {};
    if (userInfo?.value) {
      user = userInfo.value;
    }
  }
  const { data = {}, isLoading, refetch } = Digit.Hooks.obps.useBPADetailsPage(tenantId, { applicationNo: id }, {
    enabled: !!id, // 👈 only runs when valid
    refetchOnWindowFocus: false,
  });
  const applicationTenantId = data?.applicationData?.tenantId || tenantId;

  const userRoles = user?.info?.roles
    ?.filter((role) => role?.tenantId === applicationTenantId)
    .map((role) => role.code);
  const isBpaReadOnly =
    userRoles?.some((r) =>
      (r || "")
        .replace(/[^a-zA-Z0-9]/g, "")
        .toUpperCase()
        .includes("READONLY")
    ) &&
    !userRoles?.some((r) =>
      (r || "")
        .replace(/[^a-zA-Z0-9]/g, "")
        .toUpperCase()
        .includes("CTP")
    );
  const [displayMenu, setDisplayMenu] = useState(false);
  const [selectedAction, setSelectedAction] = useState(null);
  const [showModal, setShowModal] = useState(false);
  const [showImageModal, setShowImageModal] = useState(false);
  const [imageUrl, setImageUrl] = useState(null);
  // let { id: applicationNumber } = useParams();
  const [isEnableLoader, setIsEnableLoader] = useState(false);
  const [checklistRemarks, setChecklistRemarks] = useState({});
  const [getLoader, setLoader] = useState(false);
  const cities = Digit.Hooks.useTenants();
  const loginCity = JSON.parse(sessionStorage.getItem("Digit.CITIZEN.COMMON.HOME.CITY"))?.value?.city?.name;
  let ulbType,
    districtCode,
    ulbCode,
    subjectLine = "";
  if (cities.data !== undefined) {
    const selectedTenantData = cities.data.find((item) => item?.city?.name === loginCity);
    ulbType = selectedTenantData?.city?.ulbGrade;
    ulbCode = selectedTenantData?.city?.code;
    districtCode = selectedTenantData?.city?.districtCode;

    subjectLine =
      ulbType === "Municipal Corporation"
        ? "Sanction u/s 262(1) of PMC Act,1976"
        : ulbType === "Improvement Trust"
        ? "Sanctioned under Punjab Town Improvement Act, 1922"
        : "Sanction u/s 193 of PM Act,1911";
  }
  const [showZoneModal, setShowZoneModal] = useState(false);

  const { isMdmsLoading, data: mdmsData } = Digit.Hooks.obps.useMDMS(stateId, "BPA", ["RiskTypeComputation"]);

  
  const { isZoneMismatch } = useEmployeeZoneAccess(
    user?.info?.tenantId || tenantId,
    tenantId,
    user?.info?.uuid,
    data?.applicationData?.additionalDetails?.zonenumber
  );

  const addressPincode = data?.applicationData?.landInfo?.address?.pincode;

  const isSelfCertification = data?.applicationData?.additionalDetails?.isSelfCertification || null;

  const loading = isLoading || getLoader;

  const { mutate: eSignCertificate, isLoading: eSignLoading, error: eSignError } = Digit.Hooks.tl.useESign();
  const [siteImages, setSiteImages] = useState(
    data?.applicationData?.additionalDetails?.siteImages
      ? {
          documents: data?.applicationData?.additionalDetails?.siteImages,
        }
      : {}
  );
  const [draftComment, setDraftComment] = useState(data?.applicationData?.additionalDetails?.draftComment || "");
  // const [geoLocations, setGeoLocations] = useState(data?.applicationData?.additionalDetails?.geoLocations || [])
  const { isLoadingg, data: blockReason } = Digit.Hooks.obps.useMDMS(stateId, "BPA", ["BlockReason"]);

  const [development, setDevelopment] = useState(() => {
    return data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_DEVELOPMENT_CHARGES || "";
  });

  const [fieldInspectionPending, setFieldInspectionPending] = useState(data?.applicationData?.additionalDetails?.fieldinspection_pending || []);

  const [otherCharges, setOtherCharges] = useState(() => {
    return data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_OTHER_CHARGES || "";
  });

  const [lessAdjusment, setLessAdjusment] = useState(() => {
    return data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_LESS_ADJUSMENT_PLOT || "";
  });

  const [otherChargesDisc, setOtherChargesDisc] = useState(() => {
    return data?.applicationData?.additionalDetails?.otherFeesDiscription || "";
  });

  const [labourCess, setLabourCess] = useState(() => data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_LABOUR_CESS || "");
  const [gaushalaFees, setGaushalaFees] = useState(
    () => data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_GAUSHALA_CHARGES_CESS || ""
  );
  const [malbafees, setMalbafees] = useState(() => data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_MALBA_CHARGES || "");
  const [waterCharges, setWaterCharges] = useState(() => data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_WATER_CHARGES || "");
  const [adjustedAmounts, setAdjustedAmounts] = useState(() => data?.applicationData?.additionalDetails?.adjustedAmounts || []);
  const appData = data;
  const [getLoading, setLoading] = useState(false);
  const [pdfUrl, setPdfUrl] = useState(null);
  const [showPdfModal, setShowPdfModal] = useState(false);

  let buildingCategorysection, usage, fileno;
  if (data) {
    buildingCategorysection = data?.applicationDetails?.find((section) => section.title === "BPA_BASIC_DETAILS_TITLE");
    usage = t(buildingCategorysection?.values?.find((val) => val.title === "BPA_BASIC_DETAILS_OCCUPANCY_LABEL")?.value);
    if (cities.data !== undefined) {
      fileno = `PB/${districtCode}/${ulbCode}/${+data?.applicationData?.approvalNo?.slice(-6) + 500000}`;
    }
  }

  const geoLocations = useMemo(() => {
    if (siteImages?.documents && siteImages?.documents.length > 0) {
      return siteImages?.documents?.map((img) => {
        return {
          latitude: img?.latitude || "",
          longitude: img?.longitude || "",
        };
      });
    }
  }, [siteImages]);

  let improvedDoc = [];
  data?.applicationData?.documents?.map((appDoc) => {
    improvedDoc.push({ ...appDoc, module: "OBPS" });
  });
  data?.applicationData?.nocDocuments?.map((nocDoc) => {
    improvedDoc.push({ ...nocDoc, module: "NOC" });
  });

  const { data: pdfDetails, isLoading: pdfLoading, error: searchError } = Digit.Hooks.useDocumentSearch(improvedDoc, {
    enabled: improvedDoc?.length > 0 ? true : false,
  });
  const application = data?.BPA?.[0] || {};
  let businessService = [];

  if (data?.applicationData?.businessService === "BPA_LOW") {
    businessService = ["BPA.LOW_RISK_PERMIT_FEE"];
  } else if (data?.applicationData?.businessService === "BPA") {
    businessService = ["BPA.NC_APP_FEE", "BPA.NC_SAN_FEE"];
  } else if (data?.applicationData?.businessService === "BPA_OC") {
    businessService = ["BPA.NC_OC_APP_FEE", "BPA.NC_OC_SAN_FEE"];
  }

  const { data: searchChecklistData, refetch: refetchChecklist } = Digit.Hooks.obps.useBPACheckListSearch({ applicationNo: id }, tenantId);

  React.useEffect(() => {
    window.scrollTo({
      top: 0,
      behavior: "smooth", // use "auto" for instant scroll
    });
    refetch();
    workflowDetails.revalidate();
  }, []);
  const currentZoneCode = data?.applicationData?.additionalDetails?.zonenumber;

  useEffect(() => {
    setAdjustedAmounts([]);
  }, [id]);

  useEffect(() => {
    if (!isLoading && data?.applicationData?.additionalDetails) {
      const charges = data.applicationData.additionalDetails.selfCertificationCharges || {};

      setDevelopment(charges.BPA_DEVELOPMENT_CHARGES || "");
      setOtherCharges(charges.BPA_OTHER_CHARGES || "");
      setLessAdjusment(charges.BPA_LESS_ADJUSMENT_PLOT || "");
      setOtherChargesDisc(data.applicationData.additionalDetails.otherFeesDiscription || "");
      setLabourCess(charges.BPA_LABOUR_CESS || "");
      setGaushalaFees(charges.BPA_GAUSHALA_CHARGES_CESS || "");
      setMalbafees(charges.BPA_MALBA_CHARGES || "");
      setWaterCharges(charges.BPA_WATER_CHARGES || "");
      const savedAdjusted = data.applicationData.additionalDetails.adjustedAmounts;
      setAdjustedAmounts((prev = []) => {
        if (Array.isArray(prev) && prev.some((row) => row?.userModified)) {
          return prev;
        }
        return Array.isArray(savedAdjusted) && savedAdjusted.length > 0
          ? savedAdjusted
          : Array.isArray(prev) && prev.length > 0
          ? prev
          : [];
      });
      setFieldInspectionPending(data.applicationData.additionalDetails.fieldinspection_pending || []);
      setDraftComment(data.applicationData.additionalDetails.draftComment || "");

      if (data?.applicationData?.additionalDetails?.siteImages?.length > 0) {
        setSiteImages(
          data?.applicationData?.additionalDetails?.siteImages
            ? {
                documents: data?.applicationData?.additionalDetails?.siteImages,
              }
            : {}
        );
        sessionStorage.setItem("Field_Inspection_siteImages", JSON.stringify(data?.applicationData?.additionalDetails?.siteImages));
      } else {
        sessionStorage.setItem("Field_Inspection_siteImages", "null");
      }
      // if(data?.applicationData?.additionalDetails?.geoLocations?.length > 0){
      //   setGeoLocations(data?.applicationData?.additionalDetails?.geoLocations)
      //   sessionStorage.setItem("Field_Inspection_geoLocations",JSON.stringify(data?.applicationData?.additionalDetails?.geoLocations))
      // }else{
      //   sessionStorage.setItem("Field_Inspection_geoLocations","null")
      // }
      if (data?.applicationData?.additionalDetails?.FieldReports) {
        sessionStorage.setItem("Field_Inspection_FieldReports", JSON.stringify(data?.applicationData?.additionalDetails?.FieldReports));
      } else {
        sessionStorage.setItem("Field_Inspection_FieldReports", "null");
      }
    }
  }, [isLoading, data]);

  useEffect(() => {
    if (!bpaDocsLoading && !isLoading) {
      let filtredBpaDocs = [];
      if (bpaDocs?.BPA?.DocTypeMapping) {
        filtredBpaDocs = bpaDocs?.BPA?.DocTypeMapping?.filter(
          (ob) =>
            ob.WFState == "INPROGRESS" &&
            ob.RiskType == data?.applicationData?.riskType &&
            ob.ServiceType == data?.applicationData?.additionalDetails?.serviceType &&
            ob.applicationType == data?.applicationData?.additionalDetails?.applicationType
        );
        let documents = data?.applicationDetails?.filter((ob) => ob.title === "BPA_DOCUMENT_DETAILS_LABEL")[0]?.additionalDetails?.obpsDocuments?.[0]
          ?.values;
        let RealignedDocument = [];
        filtredBpaDocs &&
          filtredBpaDocs?.[0]?.docTypes &&
          filtredBpaDocs?.[0]?.docTypes.map((ob) => {
            documents &&
              documents
                .filter((x) => ob.code === x.documentType.slice(0, x.documentType.lastIndexOf(".")))
                .map((doc) => {
                  RealignedDocument.push(doc);
                });
          });
        const newApplicationDetails =
          data.applicationDetails &&
          data.applicationDetails.map((obj) => {
            if (obj.title === "BPA_DOCUMENT_DETAILS_LABEL") {
              return { ...obj, additionalDetails: { obpsDocuments: [{ title: "", values: RealignedDocument }] } };
            }
            return obj;
          });
        data.applicationDetails = newApplicationDetails && newApplicationDetails.length > 0 ? [...newApplicationDetails] : data?.applicationDetails;
      }
    }
  }, [bpaDocs, data]);

  useEffect(() => {
    const fetchFileUrls = async () => {
      if (!data?.applicationData?.additionalDetails) return;

      const fileKeys = ["ecbcCertificateFile", "greenuploadedFile", "uploadedFile", "lessAdjustmentFeeFiles"];

      // Collect valid fileStoreIds
      const validFileStoreIds = fileKeys
        .map((key) => {
          if (key === "lessAdjustmentFeeFiles") return data?.applicationData?.additionalDetails?.[key]?.[0]?.fileStoreId || null;
          return data?.applicationData?.additionalDetails?.[key];
        })
        .filter((id) => id && id !== "NA" && id !== "" && id !== null && id !== undefined);

      if (validFileStoreIds.length === 0) return;

      try {
        setIsFileLoading(true);

        // Call Digit service
        const result = await Digit.UploadServices.Filefetch(validFileStoreIds, stateId);
        if (result?.data?.fileStoreIds) {
          const urls = {};
          fileKeys.forEach((key) => {
            const fileId = data?.applicationData?.additionalDetails?.[key];
            if (fileId && result.data?.[fileId]) {
              urls[key] = result.data?.[fileId];
            }
          });

          // Store URLs in state (example: object with keys)
          setFileUrls(urls);
        }
        const result_new = await Digit.UploadServices.Filefetch([data?.applicationData?.additionalDetails?.uploadedFile], tenantId);
        if (result_new?.data?.fileStoreIds) {
          setFileUrls((prev) => ({
            ...prev,
            uploadedFile: result_new.data?.[data?.applicationData?.additionalDetails?.uploadedFile],
          }));
        }
      } catch (error) {
      } finally {
        setIsFileLoading(false);
      }
    };

    fetchFileUrls();
  }, [data?.applicationData?.additionalDetails]);

  useEffect(() => {
    const fetchOwnerFileUrls = async () => {
      const owners =
        data?.applicationData?.additionalDetails?.owners?.length > 0
          ? data?.applicationData?.additionalDetails?.owners
          : data?.applicationData?.landInfo?.owners || [];
      if (owners.length === 0) return;

      // Collect valid fileStoreIds from each owner
      const fileIdsMap = []; // keeps mapping of ownerIndex + propertyName to fileStoreId
      const validFileStoreIds = [];

      owners.forEach((owner, index) => {
        const docFile = owner?.additionalDetails?.documentFile;
        const photoFile = owner?.additionalDetails?.ownerPhoto;

        if (docFile && docFile !== "NA") {
          validFileStoreIds.push(docFile);
          fileIdsMap.push({ index, key: "documentFile", fileId: docFile });
        }
        if (photoFile && photoFile !== "NA") {
          validFileStoreIds.push(photoFile);
          fileIdsMap.push({ index, key: "ownerPhoto", fileId: photoFile });
        }
      });

      if (validFileStoreIds.length === 0) return;

      try {
        setIsOwnerFileLoading(true);

        // Fetch URLs
        const result = await Digit.UploadServices.Filefetch(validFileStoreIds, stateId);
        if (result?.data) {
          const urls = {};

          fileIdsMap.forEach(({ index, key, fileId }) => {
            if (result.data[fileId]) {
              if (!urls[index]) urls[index] = {};
              urls[index][key] = result.data[fileId];
            }
          });

          // Example final structure:
          // {
          //   0: { documentFile: "url1", ownerPhoto: "url2" },
          //   1: { documentFile: "url3" }
          // }
          setOwnerFileUrls(urls);
        }
      } catch (error) {
      } finally {
        setIsOwnerFileLoading(false);
      }
    };

    fetchOwnerFileUrls();
  }, [data?.applicationData?.additionalDetails?.owners, data?.applicationData?.landInfo?.owners]);

  const onChangeReport = (key, value) => {
    if (value?.length > 0) setFieldInspectionPending(value);
  };

  async function getRecieptSearch({ tenantId, payments, ...params }) {
    let response = null;

    const fee = payments?.totalAmountPaid;

    const adjustedAmounts = data?.applicationData?.additionalDetails?.adjustedAmounts;
    const totalAdjustedAmount = adjustedAmounts?.reduce((sum, item) => sum + (item?.adjustedAmount || 0), 0);
    const totalULBAmount = adjustedAmounts?.reduce((s, i) => s + (i?.amount || 0), 0);

    data.additionalDetails = {
      ...data?.applicationData?.additionalDetails,
      adjustedAmounts,
      totalAdjustedAmount,
      totalULBAmount,
    };

    const amountinwords = amountToWords(fee);

    if (payments?.fileStoreId) {
      response = { filestoreIds: [payments?.fileStoreId] };
    } else if (payments?.paymentDetails?.[0]?.businessService === "BPA.NC_SAN_FEE") {
      const fileNo = fileno;
      response = await Digit.PaymentService.generatePdf(
        stateCode,
        { Payments: [{ ...payments, usage, amountinwords, fileNo, BPA: [data] }] },
        "bpa-receiptsecond"
      );
    } else if (payments?.paymentDetails?.[0]?.businessService === "BPA.NC_APP_FEE") {
      response = await Digit.PaymentService.generatePdf(
        stateCode,
        { Payments: [{ ...payments, usage, amountinwords, BPA: [data] }] },
        "bpa-obps-receipt"
      );
    } else {
      response = await Digit.PaymentService.generatePdf(stateCode, { Payments: [{ ...payments, usage, amountinwords, BPA: [data] }] }, "bpa-receipt"); //to do: bpa-obps-receipt
    }

    const fileStore = await Digit.PaymentService.printReciept(stateCode, { fileStoreIds: response.filestoreIds[0] });
    window.open(fileStore[response?.filestoreIds[0]], "_blank");
  }

  async function getPermitOccupancyOrderSearch({ tenantId }, order, mode = "download") {
    const prevGetLang = Digit.StoreData.getCurrentLanguage;
    let fileStoreId = data?.applicationData?.additionalDetails?.sanctionLetterFilestoreId;

    try {
      if (!fileStoreId) {
        const validityBaseDate =
          data?.applicationData?.approvalDate !== 0 && data?.applicationData?.approvalDate ? data.applicationData.approvalDate : Date.now();
        const approvalDatePlusThree = getBPAValidityDate(data?.applicationData, data?.edcrDetails, validityBaseDate);

        let currentDate = new Date();
        data.applicationData.additionalDetails.runDate = convertDateToEpoch(
          currentDate.getFullYear() + "-" + (currentDate.getMonth() + 1) + "-" + currentDate.getDate()
        );
        const designation = ulbType === "Municipal Corporation" ? "Municipal Commissioner" : "Executive Officer";
        const requestData = {
          ...data?.applicationData,
          edcrDetail: [{ ...data?.edcrDetails }],
          subjectLine,
          fileno,
          newValidityDate: approvalDatePlusThree,
          designation,
          approverComment: comments,
        };
        if (requestData?.additionalDetails?.owners) {
          requestData.additionalDetails = {
            ...requestData.additionalDetails,
            owners: requestData.additionalDetails.owners.map((owner) => ({
              ...owner,
              permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
            })),
          };
        }
        if (requestData?.landInfo?.owners) {
          requestData.landInfo = {
            ...requestData.landInfo,
            owners: requestData.landInfo.owners.map((owner) => ({
              ...owner,
              permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
            })),
          };
        }

        Digit.StoreData.getCurrentLanguage = () => "pn_IN";
        const state = Digit.ULBService.getStateId();
        let count = 0;

        for (let i = 0; i < workflowDetails?.data?.processInstances?.length; i++) {
          if (
            (workflowDetails?.data?.processInstances[i]?.action === "POST_PAYMENT_APPLY" ||
              workflowDetails?.data?.processInstances[i]?.action === "PAY") &&
            workflowDetails?.data?.processInstances?.[i]?.state?.applicationStatus === "APPROVAL_INPROGRESS" &&
            count == 0
          ) {
            requestData.additionalDetails.submissionDate = workflowDetails?.data?.processInstances[i]?.auditDetails?.createdTime;
            count = 1;
          }
        }

        if (requestData?.additionalDetails?.approvedColony == "NO") {
          requestData.additionalDetails.permitData =
            "The plot has been officially regularized under No." +
            requestData?.additionalDetails?.NocNumber +
            "  dated " +
            requestData?.additionalDetails?.nocObject?.approvedOn +
            " , registered in the name of " +
            requestData?.additionalDetails?.nocObject?.applicantOwnerOrFirmName +
            " . This regularization falls within the jurisdiction of " +
            state +
            ".Any form of misrepresentation of the NoC is strictly prohibited. Such misrepresentation renders the building plan null and void, and it will be regarded as an act of impersonation. Criminal proceedings will be initiated against the owner and concerned architect / engineer/ building designer / supervisor involved in such actions";
        } else if (requestData?.additionalDetails?.approvedColony == "YES") {
          requestData.additionalDetails.permitData =
            "The building plan falls under approved colony " + requestData?.additionalDetails?.nameofApprovedcolony;
        } else {
          requestData.additionalDetails.permitData = "The building plan falls under Lal Lakir";
        }

        const response = await Digit.PaymentService.generatePdf(tenantId, { Bpa: [requestData] }, order);
        fileStoreId = response?.filestoreIds?.[0];
      }
    } catch (error) {
    } finally {
      Digit.StoreData.getCurrentLanguage = prevGetLang;
    }

    if (fileStoreId) {
      const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: fileStoreId });
      window.open(fileStore[fileStoreId], "_blank");
    }
  }

  let applicationDocs = [],
    nocAppDocs = [];
  if (pdfDetails?.pdfFiles?.length > 0) {
    pdfDetails?.pdfFiles?.map((pdfAppDoc) => {
      if (pdfAppDoc?.module == "OBPS") applicationDocs.push(pdfAppDoc);
      if (pdfAppDoc?.module == "NOC") nocAppDocs.push(pdfAppDoc);
    });
  }

  function routeTo(jumpTo) {
    // window.open(jumpTo, "_blank");
    if (!isMobile) {
      window.open(jumpTo, "_blank");
    } else {
      setShowImageModal(true);
      setImageUrl(jumpTo);
    }
  }

  const sitePhotos = getOrderDocuments(applicationDocs)
    ?.filter((doc) => doc?.title === "SITEPHOTOGRAPH_ONE" || doc?.title === "SITEPHOTOGRAPH_TWO")
    ?.sort((a, b) => a?.values?.[0]?.order - b?.values?.[0]?.order);
  const remainingDoc = applicationDocs
    ?.filter((doc) => doc?.title != "SITEPHOTOGRAPH_ONE" && doc?.title != "SITEPHOTOGRAPH_TWO")
    ?.filter((doc) => doc?.fileStoreId);
  const documentsData = (getOrderDocuments(remainingDoc?.filter((doc) => doc?.fileStoreId)?.sort((a, b) => a?.order - b?.order)) || []).map(
    (doc, index) => ({
      id: index,
      title: doc.title ? index + 1 + ". " + t(doc.title) : t("CS_NA"), // ✅ no extra BPA_
      fileUrl: doc.values?.[0]?.fileURL || null,
      fileStoreId: doc?.fileStoreId || null,
    })
  );

  const documentsColumnsOwner = [
    {
      Header: t("BPA_OWNER_DETAILS_LABEL"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "fileUrl",
      Cell: ({ value }) =>
        value ? <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => routeTo(value)} /> : t("CS_NA"),
    },
  ];
  const documentsColumns = [
    {
      Header: t("BPA_DOCUMENT_DETAILS_LABEL"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "fileUrl",
      Cell: ({ value }) =>
        value ? <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => routeTo(value)} /> : t("CS_NA"),
    },
  ];
  const documentsColumnsECBC = [
    {
      Header: t("BPA_ECBC_DETAILS_LABEL"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "fileUrl",
      Cell: ({ value }) =>
        value ? <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => routeTo(value)} /> : t("CS_NA"),
    },
  ];

  const documentsColumnsEDCR = [
    {
      Header: t("BPA_DOCUMENT_DETAILS_LABEL"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "value",
      Cell: ({ value, row }) => {
        return value ? (
          <LinkButton
            style={{ float: "right", display: "inline" }}
            label={t("View")}
            onClick={() => (row?.original?.title === "BPA_APPLICATION_UPLOAD_DIAGRAM_LABEL" ? window.open(value) : fetchUrl(value, tenantId))}
          />
        ) : (
          t("CS_NA")
        );
      },
    },
  ];

  const oldEDCRDocumentsColumns = [
    {
      Header: t("BPA_EDCR_NO_LABEL"),
      accessor: "edcrNumber",
      Cell: ({ value }) => value || t("CS_NA"),
    },
    {
      Header: t(""),
      accessor: "planReport",
      Cell: ({ value }) =>
        value ? <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => fetchUrl(value, tenantId)} /> : t("CS_NA"),
    },
  ];
  // const ecbcDocumentsData = useMemo(() => {
  //   return (getDocsFromFileUrls(fileUrls) || []).map((doc, index) => ({
  //     id: index,
  //     title: doc.title ? t(doc.title) : t("CS_NA"), // ✅ no extra BPA_
  //     fileUrl: doc.fileURL || null, // adjusted since `doc` already has fileURL
  //   }));
  // }, [fileUrls, t]);
  const ecbcDocumentsData = useMemo(() => {
    const docs = getDocsFromFileUrls(fileUrls) || [];

    // if (docs.length === 0) {
    //   return [
    //     {
    //       id: 0,
    //       title: t("CS_NA"),
    //       fileUrl: null,
    //     },
    //   ];
    // }

    return docs.map((doc, index) => ({
      id: index,
      title: doc.title ? t(doc.title) : t("CS_NA"),
      fileUrl: doc.fileURL || null,
    }));
  }, [fileUrls, t]);
  const ownerDocumentsData = useMemo(() => {
    // ownerFileUrls: { 0: { documentFile: 'url', ownerPhoto: 'url' }, 1: { ... } }
    if (!ownerFileUrls || typeof ownerFileUrls !== "object") return [];

    const ownersCount = Object.keys(ownerFileUrls).length;

    // Flatten into { "0_documentFile": "url", "1_ownerPhoto": "url", ... }
    const flatFileUrls = Object.entries(ownerFileUrls).reduce((acc, [ownerIdx, files]) => {
      if (files && typeof files === "object") {
        Object.entries(files).forEach(([prop, url]) => {
          if (url && url !== "NA" && url !== "" && url !== null && url !== undefined) {
            acc[`${ownerIdx}_${prop}`] = url;
          }
        });
      }
      return acc;
    }, {});

    const docs = getDocsFromFileUrls(flatFileUrls) || [];

    return docs.map((doc, index) => {
      // doc.id will be like "0_documentFile"
      const [ownerIdx, ...propParts] = String(doc.id).split("_");
      const prop = propParts.join("_"); // "documentFile" or "ownerPhoto"
      const baseTitle = prop ? prop.toUpperCase() : (doc.title || "").toUpperCase();

      // Append index if more than 1 owner (ownerIdx is 0-based so +1)
      const title = ownersCount > 1 ? `${t(baseTitle)} ${parseInt(ownerIdx, 10) + 1}` : t(baseTitle);

      return {
        id: index,
        title,
        fileUrl: doc.fileURL || null,
      };
    });
  }, [ownerFileUrls, t]);
  async function getRevocationPDFSearch({ tenantId, ...params }) {
    let requestData = { ...data?.applicationData };
    let response = await Digit.PaymentService.generatePdf(tenantId, { Bpa: [requestData] }, "bpa-revocation");
    const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: response.filestoreIds[0] });
    window.open(fileStore[response?.filestoreIds[0]], "_blank");
  }

  const [showOptions, setShowOptions] = useState(false);

  const handleViewTimeline = () => {
    setViewTimeline(true);
    const timelineSection = document.getElementById("timeline");
    if (timelineSection) {
      timelineSection.scrollIntoView({ behavior: "smooth" });
    }
  };
  const handleViewInspecction = () => {
    setViewTimeline(true);
    const timelineSection = document.getElementById("fieldInspection");
    if (timelineSection) {
      timelineSection.scrollIntoView({ behavior: "smooth" });
    }
  };
  const {
    isLoading: updatingApplication,
    isError: updateApplicationError,
    data: updateResponse,
    error: updateError,
    mutate,
  } = Digit.Hooks.obps.useApplicationActions(tenantId);

  const nocMutation = Digit.Hooks.obps.useObpsAPI(tenantId, true);
  let risType = "";
  sessionStorage.setItem("bpaApplicationDetails", true);

  function checkHead(head) {
    if (head === "ES_NEW_APPLICATION_LOCATION_DETAILS") {
      return "TL_CHECK_ADDRESS";
    } else if (head === "ES_NEW_APPLICATION_OWNERSHIP_DETAILS") {
      return "TL_OWNERSHIP_DETAILS_HEADER";
    } else {
      return head;
    }
  }

  const closeToast = () => {
    setShowToast(null);
    setError(null);
  };

  useEffect(() => {
    setMutationHappened(false);
    clearSuccessData();
  }, []);

  const onFormValueChange = (setValue, formData, formState) => {
    setSubmitValve(formData?.FieldReports?.[0]);
  };

  let configs = newConfig?.InspectionReportConfig ? newConfig?.InspectionReportConfig : newConfigFI;

  let workflowDetails = Digit.Hooks.useWorkflowDetails({
    tenantId: tenantId,
    id: id,
    moduleCode: "BPA",
    config: {
      enabled: !!id, // 👈 prevents API call if invalid
    },
  });

  if (workflowDetails && workflowDetails.data && !workflowDetails.isLoading) {
    workflowDetails.data.initialActionState = workflowDetails?.data?.initialActionState || { ...workflowDetails?.data?.actionState } || {};
    workflowDetails.data.actionState = { ...workflowDetails.data };
  }
  if (mdmsData?.BPA?.RiskTypeComputation && data?.edcrDetails) {
    risType = Digit.Utils.obps.calculateRiskType(
      mdmsData?.BPA?.RiskTypeComputation,
      data?.edcrDetails?.planDetail?.plot?.area,
      data?.edcrDetails?.planDetail?.blocks
    );
    data?.applicationDetails?.map((detail) => {
      if (detail?.isInsert) {
        detail.values?.forEach((value) => {
          if (value?.isInsert) value.value = `WF_BPA_${risType}`;
        });
      }
    });
  }

  const comments = useMemo(() => {
    if (workflowDetails?.data && !workflowDetails?.isLoading) {
      return getApproveRejectComments(workflowDetails);
    }
    return null;
  }, [workflowDetails?.data, workflowDetails?.isLoading]);

  const userInfo = Digit.UserService.getUser();
  const rolearray = userInfo?.info?.roles.filter((item) => {
    if ((item.code == "CEMP" && item.tenantId === tenantId) || item.code == "CITIZEN") return true;
  });

  if (workflowDetails?.data?.processInstances?.length > 0) {
    let filteredActions = [];
    filteredActions = get(workflowDetails?.data?.processInstances[0], "nextActions", [])?.filter((item) => item.action != "ADHOC");
    let actions = orderBy(filteredActions, ["action"], ["desc"]);
    if ((!actions || actions?.length == 0) && workflowDetails?.data?.actionState) workflowDetails.data.actionState.nextActions = [];
  }

  if (workflowDetails?.data?.nextActions?.length > 0) {
    workflowDetails.data.nextActions = workflowDetails?.data?.nextActions?.filter((actn) => actn.action !== "INITIATE");
    workflowDetails.data.nextActions = workflowDetails?.data?.nextActions?.filter((actn) => actn.action !== "ADHOC");
  }

  if (rolearray) {
    workflowDetails?.data?.nextActions?.forEach((action) => {
      if (action?.action === "PAY") {
        action.redirectionUrll = {
          pathname: `${getBusinessServices(data?.applicationData?.businessService, data?.applicationData?.status)}/${
            data?.applicationData?.applicationNo
          }/${tenantId}?tenantId=${tenantId}`,
          state: tenantId,
        };
      }
    });
  }

  async function getDrawingDownload({ tenantId }, fileStoreId) {
    if (!fileStoreId) {
      return;
    } else {
      const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: fileStoreId });
      window.open(fileStore[fileStoreId], "_blank");
    }
  }

  const dowloadOptions = [];

  const handleDownloadPdf = async () => {
    try {
      setLoader(true);
      const tenantInfo = cities.data.find((city) => city.code === data.applicationData.tenantId);
      const ulbName = tenantInfo?.ulbName || tenantInfo?.name;
      const acknowledgementData = await getBPAAcknowledgement(
        data?.applicationData,
        data,
        tenantInfo,
        t,
        ulbType,
        ulbName,
        data?.edcrDetails,
        data?.collectionBillDetails
      );
      const colHeaders = tableHeader?.map((h) => t(h.name));
      const preComputedBlocks = (data?.edcrDetails?.planDetail?.blocks || []).map((block, i) => ({
        subOccupancy: getSubOccupancyValues(i, data?.applicationData, t, block),
        floors: getFloorData(block, t), // returns [{Floor, Level, Occupancy, BuildupArea, Deduction, FloorArea}] + totals row
      }));
      acknowledgementData.details = acknowledgementData?.details.map((d) =>
        d?.isSubOccupancyTable ? { ...d, additionalDetails: { ...d.additionalDetails, preComputedBlocks, colHeaders } } : d
      );
      Digit.Utils.pdf.generateFormattedNOC(acknowledgementData);
    } catch (error) {
      setShowToast({
        error: true,
        label: error?.response?.data?.Errors?.[0]?.message
          ? error?.response?.data?.Errors?.[0]?.message
          : error?.message || "Failed to download application form. Please try again.",
      });
      setTimeout(closeToast, 5000);
    } finally {
      setLoader(false);
    }
  };

  if (data?.applicationData && cities?.data?.length > 0) {
    dowloadOptions.push({
      order: 0,
      label: t("Application Form"),
      onClick: () => handleDownloadPdf(),
    });
  }

  if (data?.collectionBillDetails?.length > 0) {
    const bpaPayments = cloneDeep(data?.collectionBillDetails);
    bpaPayments.forEach((pay) => {
      if (pay?.paymentDetails[0]?.businessService === "BPA.NC_OC_APP_FEE") {
        dowloadOptions.push({
          order: 1,
          label: t("BPA_APP_FEE_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: data?.applicationData?.tenantId,
              payments: pay,
              consumerCodes: data?.applicationData?.applicationNo,
            }),
        });
      }

      if (pay?.paymentDetails[0]?.businessService === "BPA.NC_OC_SAN_FEE") {
        dowloadOptions.push({
          order: 2,
          label: t("BPA_OC_DEV_PEN_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: data?.applicationData?.tenantId,
              payments: pay,
              consumerCodes: data?.applicationData?.applicationNo,
            }),
        });
      }

      if (pay?.paymentDetails[0]?.businessService === "BPA.LOW_RISK_PERMIT_FEE") {
        dowloadOptions.push({
          order: 1,
          label: t("BPA_FEE_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: data?.applicationData?.tenantId,
              payments: pay,
              consumerCodes: data?.applicationData?.applicationNo,
            }),
        });
      }

      if (pay?.paymentDetails[0]?.businessService === "BPA.NC_APP_FEE") {
        dowloadOptions.push({
          order: 1,
          label: t("BPA_APP_FEE_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: data?.applicationData?.tenantId,
              payments: pay,
              consumerCodes: data?.applicationData?.applicationNo,
            }),
        });
      }

      if (pay?.paymentDetails[0]?.businessService === "BPA.NC_SAN_FEE") {
        dowloadOptions.push({
          order: 2,
          label: t("BPA_SAN_FEE_RECEIPT"),
          onClick: () =>
            getRecieptSearch({
              tenantId: data?.applicationData?.tenantId,
              payments: pay,
              consumerCodes: data?.applicationData?.applicationNo,
            }),
        });
      }
    });
  }

  if (
    data &&
    data?.applicationData?.businessService === "BPA_LOW" &&
    data?.collectionBillDetails?.length > 0 &&
    data?.applicationData?.additionalDetails?.isSanctionLetterGenerated
  ) {
    !data?.applicationData?.status.includes("REVOCATION") &&
      dowloadOptions.push(
        {
          order: 3,
          label: t("BPA_PERMIT_ORDER"),
          onClick: () => getPermitOccupancyOrderSearch({ tenantId: data?.applicationData?.tenantId }, "buildingpermit"),
        },
        {
          order: 4,
          label: t("BPA_APPLICATION_UPLOAD_DIAGRAM_LABEL"),
          onClick: () => getDrawingDownload({ tenantId }, data?.applicationData?.additionalDetails?.drawingFilestoreId),
        }
      );
    data?.applicationData?.status.includes("REVOCATION") &&
      dowloadOptions.push({
        order: 3,
        label: t("BPA_REVOCATION_PDF_LABEL"),
        onClick: () => getRevocationPDFSearch({ tenantId: data?.applicationData?.tenantId }),
      });
  } else if (data && data?.collectionBillDetails?.length > 0) {
    if (!data?.applicationData?.additionalDetails?.isSelfCertification && Digit?.Utils?.obps?.isAppStatus(data?.applicationData?.status, "APPROVED")) {
      dowloadOptions.push(
        {
          order: 3,
          label: t("BPA_PERMIT_ORDER"),
          onClick: () => getPermitOccupancyOrderSearchFilestoreNew({ tenantId: data?.applicationData?.tenantId }, "buildingpermit-normal"),
        },
        {
          order: 4,
          label: t("BPA_APPLICATION_UPLOAD_DIAGRAM_LABEL"),
          onClick: () => getDrawingDownload({ tenantId }, data?.applicationData?.additionalDetails?.drawingFilestoreId),
        }
      );
    } else if (Digit?.Utils?.obps?.isAppStatus(data?.applicationData?.status, "APPROVED")) {
      dowloadOptions.push({
        order: 3,
        label: t("BPA_OC_CERTIFICATE"),
        onClick: () => getPermitOccupancyOrderSearch({ tenantId: data?.applicationData?.tenantId }, "buildingpermit"),
      });
    }
  }

  if (data?.comparisionReport) {
    dowloadOptions.push({
      order: 4,
      label: t("BPA_COMPARISON_REPORT_LABEL"),
      onClick: () => window.open(data?.comparisionReport?.comparisonReport, "_blank"),
    });
  }

  dowloadOptions.sort((a, b) => a.order - b.order);

  if (workflowDetails?.data?.nextActions?.length > 0) {
    workflowDetails.data.nextActions = workflowDetails?.data?.nextActions?.filter((actn) => actn.action !== "SKIP_PAYMENT");
  }

  if (workflowDetails?.data?.nextActions?.length > 0) {
    workflowDetails.data.nextActions = workflowDetails?.data?.nextActions?.filter((actn) => actn.action !== "SKIP_PAYMENT");
  }

  const results = data?.applicationDetails?.filter((element) => {
    if (Object.keys(element).length !== 0) {
      return true;
    }
    return false;
  });

  data.applicationDetails = results;

  const toggleTimeline = () => {
    setShowAllTimeline((prev) => !prev);
  };

  const getMainDivStyles = () => {
    if (
      window.location.href.includes("employee/obps") ||
      window.location.href.includes("employee/noc") ||
      window.location.href.includes("employee/ws")
    ) {
      return { lineHeight: "19px", maxWidth: "950px", minWidth: "280px" };
    } else if (true) {
      return { lineHeight: "19px", maxWidth: "600px", minWidth: "280px" };
    } else {
      return {};
    }
  };

  const getTableStyles = () => {
    if (window.location.href.includes("employee/obps") || window.location.href.includes("employee/noc")) {
      return { position: "relative", marginTop: "19px" };
    } else if (true) {
      return { position: "relative", marginTop: "19px" };
    } else {
      return {};
    }
  };

  const getTextValue = (value) => {
    if (value?.skip) return value.value;
    else if (value?.isUnit) return value?.value ? `${getTranslatedValues(value?.value, value?.isNotTranslated, value?.title)} ${t(value?.isUnit)}` : t("N/A");
    else return value?.value ? getTranslatedValues(value?.value, value?.isNotTranslated, value?.title) : t("N/A");
  };

  const getTranslatedValues = (dataValue, isNotTranslated, title) => {
    if (dataValue) {
      const text = !isNotTranslated ? t(dataValue) : dataValue;
      return title === "APPLICATION_STATUS" ? getApplicationStatusText(text, workflowDetails) : text;
    } else {
      return t("NA");
    }
  };

  const getRowStyles = () => {
    if (window.location.href.includes("employee/obps") || window.location.href.includes("employee/noc")) {
      return { justifyContent: "space-between", fontSize: "16px", lineHeight: "19px", color: "#0B0C0C" };
    } else if (checkLocation) {
      return { justifyContent: "space-between", fontSize: "16px", lineHeight: "19px", color: "#0B0C0C" };
    } else {
      return {};
    }
  };

  function setOtherChargesVal(value) {
    if (/^[0-9]*$/.test(value)) {
      setOtherCharges(value);
      sessionStorage.setItem("otherCharges", value);
    } else {
      setShowToast({ error: true, label: t("Please enter numbers") });
    }
  }

  function setDevelopmentVal(value) {
    if (/^\d{0,10}$/.test(value)) {
      setDevelopment(value);
      sessionStorage.setItem("development", value);
    } else {
      setShowToast({ error: true, label: t("Please enter numbers") });
    }
  }

  function setLessAdjusmentVal(value) {
    if (/^[0-9]*$/.test(value)) {
      if (
        parseInt(value) >
        (parseInt(development) ? parseInt(development) : 0) +
          (parseInt(otherCharges) ? parseInt(otherCharges) : 0) +
          parseInt(malbafees) +
          parseInt(labourCess) +
          parseInt(waterCharges) +
          parseInt(gaushalaFees)
      ) {
        setShowToast({ error: true, label: t("Less adjustment fees cannot be grater than Total of other P2 fees") });
      } else {
        setLessAdjusment(value);
        sessionStorage.setItem("lessAdjusment", value);
      }
    } else {
      setShowToast({ error: true, label: t("Please enter numbers") });
    }
  }

  function setOtherChargesDis(value) {
    setOtherChargesDisc(value);
    // sessionStorage.setItem("otherChargesDisc", value);
  }
  function OpenImage(imageSource, index, thumbnailsToShow) {
    window.open(thumbnailsToShow?.fullImage?.[0], "_blank");
  }

  const getTimelineCaptions = (checkpoint, index = 0, timeline) => {
    const privacy = {
      uuid: checkpoint?.assignes?.[0]?.uuid,
      fieldName: "mobileNumber",
      model: "User",
      showValue: false,
      loadData: {
        serviceName: "/egov-workflow-v2/egov-wf/process/_search",
        requestBody: {},
        requestParam: { tenantId: data?.tenantId, businessIds: data?.applicationNo, history: true },
        jsonPath: "ProcessInstances[0].assignes[0].mobileNumber",
        isArray: false,
        d: (res) => {
          let resultstring = "";
          resultstring = `+91 ${_.get(res, `ProcessInstances[${index}].assignes[0].mobileNumber`)}`;
          return resultstring;
        },
      },
    };
    const previousCheckpoint = timeline?.[index - 1];
    const caption = {
      date: checkpoint?.auditDetails?.lastModified + " " + checkpoint?.auditDetails?.timing,
      name: checkpoint?.assignes?.[0]?.name,
      // mobileNumber: applicationData?.processInstance?.assignes?.[0]?.uuid === checkpoint?.assignes?.[0]?.uuid && applicationData?.processInstance?.assignes?.[0]?.mobileNumber
      //     ? applicationData?.processInstance?.assignes?.[0]?.mobileNumber
      //     : checkpoint?.assignes?.[0]?.mobileNumber,
      comment: t(checkpoint?.comment),
      wfComment: checkpoint?.wfComment,
      // wfComment: previousCheckpoint ? previousCheckpoint?.wfComment : [],
      thumbnailsToShow: checkpoint?.thumbnailsToShow,
    };

    return <TLCaption data={caption} OpenImage={OpenImage} privacy={privacy} />;
  };

  const closeModal = () => {
    setSelectedAction(null);
    setShowModal(false);
  };

  const closeImageModal = () => {
    setShowImageModal(false);
    setImageUrl(null);
  };

  async function getPermitOccupancyOrderSearchFilestore({ tenantId }, order, mode = "download") {
    const prevGetLang = Digit.StoreData.getCurrentLanguage;
    try {
      const nowIST = new Date().toLocaleString("en-GB", { timeZone: "Asia/Kolkata", hour12: false }).replace(",", "") + " IST";
      const rawOwnersList =
        data?.applicationData?.additionalDetails?.owners?.length > 0
          ? data?.applicationData?.additionalDetails?.owners
          : data?.applicationData?.landInfo?.owners;
      const ownersList = rawOwnersList?.map((item) => item.name);
      const firmName = data?.applicationData?.additionalDetails?.applicationDetails?.owners?.[0]?.firmName;
      const isFirm = data?.applicationData?.additionalDetails?.applicationDetails?.owners?.[0]?.ownerType?.code === "Firm";
      const combinedOwnersName = [...(isFirm && firmName?.trim() ? [firmName.trim()] : []), ...((isFirm ? ownersList?.slice(1) : ownersList) || [])]
        ?.filter((v, i, arr) => v && arr.indexOf(v) === i)
        .join(", ");
      Digit.StoreData.getCurrentLanguage = () => "pn_IN";

      const approvalDatePlusThree = getBPAValidityDate(data?.applicationData, data?.edcrDetails);

      const designation = ulbType === "Municipal Corporation" ? "Municipal Commissioner" : "Executive Officer";
      const requestData = {
        ...data?.applicationData,
        edcrDetail: [{ ...data?.edcrDetails }],
        subjectLine,
        fileno,
        nowIST,
        newValidityDate: approvalDatePlusThree,
        designation,
        combinedOwnersName,
        approverComment: comments,
      };
      if (requestData?.additionalDetails?.owners) {
        requestData.additionalDetails = {
          ...requestData.additionalDetails,
          owners: requestData.additionalDetails.owners.map((owner) => ({
            ...owner,
            permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
          })),
        };
      }
      if (requestData?.landInfo?.owners) {
        requestData.landInfo = {
          ...requestData.landInfo,
          owners: requestData.landInfo.owners.map((owner) => ({
            ...owner,
            permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
          })),
        };
      }
      let count = 0;
      for (let i = 0; i < workflowDetails?.data?.processInstances?.length; i++) {
        if (
          (workflowDetails?.data?.processInstances[i]?.action === "POST_PAYMENT_APPLY" ||
            workflowDetails?.data?.processInstances[i]?.action === "PAY") &&
          workflowDetails?.data?.processInstances?.[i]?.state?.applicationStatus === "APPROVAL_INPROGRESS" &&
          count == 0
        ) {
          requestData.additionalDetails.submissionDate = workflowDetails?.data?.processInstances[i]?.auditDetails?.createdTime;
          count = 1;
        }
      }
      if (data?.applicationData?.additionalDetails?.stakeholderAddress && requestData && requestData?.additionalDetails) {
        requestData.additionalDetails.stakeholderAddress = data?.applicationData?.additionalDetails?.stakeholderAddress;
      }
      // if (requestData && requestData?.additionalDetails?.signature?.signURL) {
      //   const result = await getBase64Img(requestData?.additionalDetails?.signature?.signURL, stateId);
      //   requestData.additionalDetails.signature = { ...requestData.additionalDetails.signature, base64Signature: result };
      // }

      if (requestData?.additionalDetails?.approvedColony == "NO") {
        requestData.additionalDetails.permitData =
          "The plot has been officially regularized under No. " +
          requestData?.additionalDetails?.NocNumber +
          "  dated " +
          requestData?.additionalDetails?.nocObject?.approvedOn +
          " , registered in the name of " +
          requestData?.additionalDetails?.nocObject?.applicantOwnerOrFirmName +
          ". This regularization falls within the jurisdiction of " +
          requestData?.additionalDetails?.UlbName +
          ".Any form of misrepresentation of the NoC is strictly prohibited. Such misrepresentation renders the building plan null and void, and it will be regarded as an act of impersonation. Criminal proceedings will be initiated against the owner and concerned architect / engineer/ building designer / supervisor involved in such actions";
      } else if (requestData?.additionalDetails?.approvedColony == "YES") {
        requestData.additionalDetails.permitData =
          "The building plan falls under approved colony " + requestData?.additionalDetails?.nameofApprovedcolony;
      } else if (requestData?.additionalDetails?.approvedColony == "Colony Prior to 1995 (colony name)") {
        requestData.additionalDetails.permitData =
          "The building plan falls under Colonies prior to 1995  " + requestData?.additionalDetails?.nameofApprovedcolony;
      } else if (requestData?.additionalDetails?.approvedColony == "Stand Alone Projects") {
        requestData.additionalDetails.permitData = "The building plan falls under Stand-Alone Project.";
      } else {
        requestData.additionalDetails.permitData = "The building plan falls under Lal Lakir";
      }

      requestData["approvalDate"] = Date.now();
      const response = await Digit.PaymentService.generatePdf(tenantId, { Bpa: [requestData] }, order);
      // const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: response.filestoreIds[0] })

      return response.filestoreIds[0];
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: `Failed to create sanction letter. Please try again. Error: ${error}`,
      });
    } finally {
      Digit.StoreData.getCurrentLanguage = prevGetLang;
    }
  }

  async function getPermitOccupancyOrderSearchFilestoreNew({ tenantId }, order, mode = "download") {
    const prevGetLang = Digit.StoreData.getCurrentLanguage;
    try {
      setIsEnableLoader(true);
      const nowIST = new Date().toLocaleString("en-GB", { timeZone: "Asia/Kolkata", hour12: false }).replace(",", "") + " IST";
      const rawOwnersList =
        data?.applicationData?.additionalDetails?.owners?.length > 0
          ? data?.applicationData?.additionalDetails?.owners
          : data?.applicationData?.landInfo?.owners;
      const ownersList = rawOwnersList?.map((item) => item.name);
      const firmName = data?.applicationData?.additionalDetails?.applicationDetails?.owners?.[0]?.firmName;
      const isFirm = data?.applicationData?.additionalDetails?.applicationDetails?.owners?.[0]?.ownerType?.code === "Firm";
      const combinedOwnersName = [...(isFirm && firmName?.trim() ? [firmName.trim()] : []), ...((isFirm ? ownersList?.slice(1) : ownersList) || [])]
        ?.filter((v, i, arr) => v && arr.indexOf(v) === i)
        .join(", ");

      const approvalDatePlusThree = getBPAValidityDate(data?.applicationData, data?.edcrDetails);
      let fileStoreId = data?.applicationData?.additionalDetails?.sanctionLetterFilestoreId;

      if (!fileStoreId) {
        const designation = ulbType === "Municipal Corporation" ? "Municipal Commissioner" : "Executive Officer";
        const requestData = {
          ...data?.applicationData,
          edcrDetail: [{ ...data?.edcrDetails }],
          subjectLine,
          fileno,
          nowIST,
          newValidityDate: approvalDatePlusThree,
          designation,
          combinedOwnersName,
          approverComment: comments,
        };
        if (requestData?.additionalDetails?.owners) {
          requestData.additionalDetails = {
            ...requestData.additionalDetails,
            owners: requestData.additionalDetails.owners.map((owner) => ({
              ...owner,
              permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
            })),
          };
        }
        if (requestData?.landInfo?.owners) {
          requestData.landInfo = {
            ...requestData.landInfo,
            owners: requestData.landInfo.owners.map((owner) => ({
              ...owner,
              permanentPinCode: owner?.permanentPinCode || addressPincode || " ",
            })),
          };
        }
        let count = 0;
        for (let i = 0; i < workflowDetails?.data?.processInstances?.length; i++) {
          if (
            (workflowDetails?.data?.processInstances[i]?.action === "POST_PAYMENT_APPLY" ||
              workflowDetails?.data?.processInstances[i]?.action === "PAY") &&
            workflowDetails?.data?.processInstances?.[i]?.state?.applicationStatus === "APPROVAL_INPROGRESS" &&
            count == 0
          ) {
            requestData.additionalDetails.submissionDate = workflowDetails?.data?.processInstances[i]?.auditDetails?.createdTime;
            count = 1;
          }
        }
        if (data?.applicationData?.additionalDetails?.stakeholderAddress && requestData && requestData?.additionalDetails) {
          requestData.additionalDetails.stakeholderAddress = data?.applicationData?.additionalDetails?.stakeholderAddress;
        }
        //  if (requestData && requestData?.additionalDetails?.signature?.signURL) {
        //    const result = await getBase64Img(requestData?.additionalDetails?.signature?.signURL, state);
        //    requestData.additionalDetails.signature = { ...requestData.additionalDetails.signature, base64Signature: result };
        //  }

        if (requestData?.additionalDetails?.approvedColony == "NO") {
          requestData.additionalDetails.permitData =
            "The plot has been officially regularized under No. " +
            requestData?.additionalDetails?.NocNumber +
            "  dated " +
            requestData?.additionalDetails?.nocObject?.approvedOn +
            " , registered in the name of " +
            requestData?.additionalDetails?.nocObject?.applicantOwnerOrFirmName +
            ". This regularization falls within the jurisdiction of " +
            requestData?.additionalDetails?.UlbName +
            ".Any form of misrepresentation of the NoC is strictly prohibited. Such misrepresentation renders the building plan null and void, and it will be regarded as an act of impersonation. Criminal proceedings will be initiated against the owner and concerned architect / engineer/ building designer / supervisor involved in such actions";
        } else if (requestData?.additionalDetails?.approvedColony == "YES") {
          requestData.additionalDetails.permitData =
            "The building plan falls under approved colony " + requestData?.additionalDetails?.nameofApprovedcolony;
        } else if (requestData?.additionalDetails?.approvedColony == "Colony Prior to 1995 (colony name)") {
          requestData.additionalDetails.permitData =
            "The building plan falls under Colonies prior to 1995  " + requestData?.additionalDetails?.nameofApprovedcolony;
        } else if (requestData?.additionalDetails?.approvedColony == "Stand Alone Projects") {
          requestData.additionalDetails.permitData = "The building plan falls under Stand-Alone Project.";
        } else {
          requestData.additionalDetails.permitData = "The building plan falls under Lal Lakir";
        }
        Digit.StoreData.getCurrentLanguage = () => "pn_IN";
        const response = await Digit.PaymentService.generatePdf(tenantId, { Bpa: [requestData] }, order);
        fileStoreId = response?.filestoreIds[0];
      }
      const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: fileStoreId });
      window.open(fileStore[fileStoreId], "_blank");
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: `Failed to create sanction letter. Please try again. Error: ${error}`,
      });
    } finally {
      Digit.StoreData.getCurrentLanguage = prevGetLang;
      setIsEnableLoader(false);
    }
  }

  async function openSanctionLetterPopup() {
    try {
      setLoader(true);

      const fileStoreId = await getPermitOccupancyOrderSearchFilestore({ tenantId }, "buildingpermit-normal");
      if (!fileStoreId) throw new Error("No filestoreId found for sanction letter");

      const fileStore = await Digit.PaymentService.printReciept(tenantId, { fileStoreIds: fileStoreId });
      const receiptUrl = fileStore?.[fileStoreId];
      if (!receiptUrl) throw new Error("Could not resolve filestore URL");
      const urlObj = new URL(receiptUrl);
      const downloadUrl = `${window.origin}${urlObj.pathname}${urlObj.search}`;

      setPdfUrl(downloadUrl);
      setShowPdfModal(true);
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: `Failed to open sanction letter. Please try again. Error: ${error}`,
      });
    } finally {
      setLoader(false);
    }
  }

  async function openDrawingPopup() {
    try {
      setLoader(true);

      const downloadUrl = await fetchOnlyUrl(data?.edcrDetails?.updatedDxfFile, tenantId);

      setPdfUrl(downloadUrl);
      setShowPdfModal(true);
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: "Failed to open drawing. Please try again.",
      });
    } finally {
      setLoader(false);
    }
  }

  function onActionSelect(action) {
    if (
      action?.action === "SEND_FOR_INSPECTION_REPORT" &&
      (!siteImages?.documents || siteImages?.documents?.length < 4 || siteImages?.documents?.some((img) => !img?.filestoreId))
    ) {
      closeModal();
      setShowToast({ error: true, label: t("Please_Add_Site_Images_With_Geo_Location") });
      return;
    }
    if (action) {
      if (action?.action == "ESIGN") {
        openSanctionLetterPopup();
      } else if (action?.action == "DRAWING_ESIGN") {
        openDrawingPopup();
      } else if (action?.action == "EDIT PAY 2" && window.location.href.includes("bpa")) {
        window.location.assign(window.location.href.split("bpa")[0] + "editApplication/bpa" + window.location.href.split("bpa")[1]);
      } else if (action?.action == "UPDATE_ZONE") {
        return setShowZoneModal(true);
      } else if (action?.redirectionUrll) {
        window.location.assign(`${window.location.origin}/digit-ui/employee/payment/collect/${action?.redirectionUrll?.pathname}`);
      } else if (action?.action === "EMPLOYEE_SAVE_AS_DRAFT") {
        employeeDraftSave({ BPA: data?.applicationData }, false, {});
        // return;
      } else if (!action?.redirectionUrl && action?.action != "EDIT PAY 2") {
        setShowModal(true);
      } else {
        history.push({
          pathname: action.redirectionUrl?.pathname,
          state: { ...action.redirectionUrl?.state },
        });
      }
    }
    setSelectedAction(action);
    setDisplayMenu(false);
  }

  const documentData = useMemo(
    () =>
      siteImages?.documents?.map((value, index) => ({
        title: value?.documentType,
        fileStoreId: value?.filestoreId,
      })),
    [siteImages]
  );

  function routeToImage(filestoreId) {
    getUrlForDocumentView(filestoreId);
  }

  const getUrlForDocumentView = async (filestoreId) => {
    if (filestoreId?.length === 0) return;
    setLoading(true);
    try {
      const result = await Digit.UploadServices.Filefetch([filestoreId], stateId);
      setLoading(false);
      if (result?.data) {
        const fileUrl = result.data[filestoreId];
        if (fileUrl) {
          // window.open(fileUrl, "_blank");
          if (!isMobile) {
            window.open(fileUrl, "_blank");
          } else {
            setShowImageModal(true);
            setImageUrl(fileUrl);
          }
        } else {
          if (props?.setError) {
            props?.setError(t("CS_FILE_FETCH_ERROR"));
          } else {
          }
        }
      } else {
        if (props?.setError) {
          props?.setError(t("CS_FILE_FETCH_ERROR"));
        } else {
        }
      }
    } catch (e) {
      setLoading(false);
      if (props?.setError) {
        props?.setError(t("CS_FILE_FETCH_ERROR"));
      } else {
      }
    }
  };

  const routeToGeo = (geoLocation) => {
    window.open(
      `https://bharatmaps.gov.in/BharatMaps/Home/Map?lat=${Number(geoLocation.latitude).toFixed(6)}&long=${Number(geoLocation.longitude).toFixed(6)}`,
      "_blank"
    );
  };

  const documentsColumnsSiteImage = [
    {
      Header: t("BPA_SITES"),
      accessor: "title",
      Cell: ({ value }) => t(value) || t("CS_NA"),
    },
    {
      Header: t(" "),
      accessor: "fileStoreId",
      Cell: ({ value }) => {
        return value ? (
          <LinkButton style={{ float: "right", display: "inline" }} label={t("View")} onClick={() => routeToImage(value)} />
        ) : (
          t("CS_NA")
        );
      },
    },
  ];

  function areAllRemarksFilledForDocumentCheckList(record) {
    const entries = Object.entries(record);

    //remove null enteries
    const nonNullEntries = remainingDoc.filter((value) => !!value?.fileURL);
    // Rule 1: Must have exact entries equal to
    if (entries.length !== nonNullEntries?.length) {
      return false;
    }

    // Rule 2: Every value must be a non-empty string (trimmed)
    const allFilled = entries.every(([key, value]) => {
      const isFilled = typeof value === "string" && value.trim().length > 0;
      if (!isFilled);
      return isFilled;
    });

    return allFilled;
  }

  const submitAction = async (data, nocData = false, isOBPS = {}) => {
    // if(appData?.applicationData?.status === "INSPECTION_REPORT_PENDING" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_REPORT_INSPECTOR")).length > 0 && !canSubmit){
    //   alert(t("Please fill in the comments before submitting  "))
    // }
    if (data?.BPA?.status === "INSPECTION_REPORT_PENDING") {
      const recommendation = fieldInspectionPending?.[0]?.Recommendations || "";
      if (fieldInspectionPending?.length === 0) {
        closeModal();
        setShowToast({ error: true, label: t("Please fill in the Field Inspection Report before submitting") });
        return;
      } else if (recommendation.trim().length < 20) {
        closeModal();
        setShowToast({ error: true, label: t("Please fill in the Field Inspection Report with at least 20 characters before submitting") });
        return;
      } else if (fieldInspectionPending?.[0]?.questionLength === 0) {
        closeModal();
        setShowToast({ error: true, label: t("Please fill in the Field Inspection Report before submitting") });
        return;
      } else {
        const isQuestionEmpty = fieldInspectionPending?.[0]?.questionList?.some((q, index) => !fieldInspectionPending?.[0]?.["Remarks_" + index]);
        if (isQuestionEmpty) {
          closeModal();
          setShowToast({ error: true, label: t("Please fill in all the questions in Field Inspection Report before submitting") });
          return;
        }
      }
    }

    if (data?.BPA?.workflow?.action !== "UPDATE_ZONE" && appData?.applicationData?.status === "DOC_VERIFICATION_PENDING") {
      const allRemarksFilled = areAllRemarksFilledForDocumentCheckList(checklistRemarks);

      if (!allRemarksFilled) {
        closeModal();
        setTimeout(() => {
          setShowToast(null);
        }, 3000);
        setShowToast({ key: "true", error: true, label: t("BPA_DOCUMENT_VERIFICATION_VALIDATION_LABEL") });
        return;
      }
    }

    if (data?.BPA?.comment?.length == 0) {
      closeModal();
      setShowToast({ error: true, label: t("Please fill in the comments before submitting") });
    } else if (!data?.BPA?.additionalDetails?.blockingReason && data?.BPA?.workflow?.action == "BLOCK") {
      closeModal();
      setShowToast({ error: true, label: t("Please select Blocking reason") });
    } else {
      setIsEnableLoader(true);
      if (typeof data?.customFunctionToExecute === "function") {
        data?.customFunctionToExecute({ ...data });
      }
      if (nocData !== false && nocMutation) {
        const nocPrmomises = nocData?.map((noc) => {
          return nocMutation?.mutateAsync(noc);
        });
        try {
          setIsEnableLoader(true);
          const values = await Promise.all(nocPrmomises);
          values &&
            values.map((ob) => {
              Digit.SessionStorage.del(ob?.Noc?.[0]?.nocType);
            });
        } catch (err) {
          setIsEnableLoader(false);
          let errorValue = err?.response?.data?.Errors?.[0]?.code
            ? t(err?.response?.data?.Errors?.[0]?.code)
            : err?.response?.data?.Errors?.[0]?.message || err;
          closeModal();
          setShowToast({ key: "error", error: { message: errorValue } });
          setTimeout(closeToast, 5000);
          return;
        }
      }
      try {
        const nonNullEntries = remainingDoc.filter((value) => !!value?.fileURL);
        const checklistPayload = {
          checkList: (nonNullEntries || []).map((doc) => {
            const existing = searchChecklistData?.checkList?.find((c) => c.documentuid === doc.id);
            return {
              id: existing?.id, // include if updating
              documentuid: doc?.id,
              applicationNo: id,
              tenantId,
              action: existing ? "update" : "INITIATE",
              remarks: checklistRemarks[doc?.id] || "",
            };
          }),
        };

        // if (isSelfCertification) {
        //   if (searchChecklistData?.checkList?.length > 0) {
        //     await Digit.OBPSService.BPACheckListUpdate({
        //       details: checklistPayload,
        //       filters: { tenantId },
        //     });
        //   } else {
        //     await Digit.OBPSService.BPACheckListCreate({
        //       details: checklistPayload,
        //       filters: {},
        //     });
        //   }
        // }

        if (
          data?.BPA?.workflow?.action !== "UPDATE_ZONE" &&
          appData?.applicationData?.status === "DOC_VERIFICATION_PENDING" &&
          checklistPayload?.checkList?.length > 0
        ) {
          if (searchChecklistData?.checkList?.length > 0) {
            await Digit.OBPSService.BPACheckListUpdate({
              details: checklistPayload,
              filters: { tenantId },
            });
          } else {
            await Digit.OBPSService.BPACheckListCreate({
              details: checklistPayload,
              filters: {},
            });
          }
        }
      } catch (err) {}

      const newCalculation = {
        isLatest: true,
        updatedBy: Digit.UserService.getUser()?.info?.name,
        taxHeadEstimates: adjustedAmounts
          .filter((row) => row.taxHeadCode !== "BPA_TOTAL") // exclude UI-only total row
          .map((row) => ({
            taxHeadCode: row.taxHeadCode,
            estimateAmount: row.adjustedAmount || 0, // baseline + delta
            category: row.category,
            remarks: row.remark || null,
            filestoreId: row.filestoreId || null,
          })),
      };

      const oldCalculations = (data?.BPA?.additionalDetails?.calculations || [])?.map((c) => ({ ...c, isLatest: false }));

      let payload = {
        ...data,
        BPA: {
          ...data?.BPA,
          additionalDetails: {
            ...data?.BPA?.additionalDetails,
            otherFeesDiscription: otherChargesDisc || "",
            adjustedAmounts: (adjustedAmounts || []).map(({ userModified, ...row }) => row),
            calculations: [...oldCalculations, newCalculation],
            selfCertificationCharges: {
              ...data?.BPA?.additionalDetails?.selfCertificationCharges,
              BPA_MALBA_CHARGES: malbafees?.length > 0 ? malbafees : "0",
              BPA_LABOUR_CESS: labourCess?.length > 0 ? labourCess : "0",
              BPA_WATER_CHARGES: waterCharges?.length > 0 ? waterCharges : "0",
              BPA_GAUSHALA_CHARGES_CESS: gaushalaFees?.length > 0 ? gaushalaFees : "0",
              BPA_LESS_ADJUSMENT_PLOT: lessAdjusment?.length > 0 ? lessAdjusment : "0",
              BPA_DEVELOPMENT_CHARGES: development?.length > 0 ? development : "0",
              BPA_OTHER_CHARGES: otherCharges?.length > 0 ? otherCharges : "0",
            },
            siteImages:
              data?.BPA?.action === "SEND_FOR_INSPECTION_REPORT" &&
              (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length > 0
                ? siteImages?.documents
                : data?.BPA?.additionalDetails?.siteImages,
            // geoLocations: data?.BPA?.action === "SEND_FOR_INSPECTION_REPORT" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_INSPECTOR")).length > 0 ? geoLocations : data?.BPA?.additionalDetails?.geoLocations,
            // FieldReports: appData?.applicationData?.status === "INSPECTION_REPORT_PENDING" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_REPORT_INSPECTOR")).length > 0 ? canSubmit : null,
            fieldinspection_pending: fieldInspectionPending,
            draftComment: "",
          },
        },
      };
      if (data?.BPA?.action === "SEND_FOR_INSPECTION_REPORT") {
        payload = {
          ...payload,
          BPA: {
            ...payload?.BPA,
            workflow: {
              action: payload?.BPA?.workflow?.action,
              // assignes: payload?.BPA?.workflow?.assignes,
              assignee: [],
            },
          },
        };
      }
      const action = payload?.BPA?.workflow?.action
        ?.replace(/[^a-zA-Z0-9]/g, "")
        ?.toUpperCase();
      if (action?.includes("PULLBACK") || action?.includes("ROLLBACK")) {
        payload.BPA.workflow = {
          ...payload.BPA.workflow,
          assignes: [Digit.UserService.getUser()?.info?.uuid],
        };
      }
      if (mutate) {
        setIsEnableLoader(true);
        mutate(payload, {
          onError: (error, variables) => {
            setIsEnableLoader(false);
            setShowToast({ key: "error", error });
            setTimeout(closeToast, 5000);
          },
          onSuccess: (data, variables) => {
            setDraftComment("");
            sessionStorage.removeItem("WS_SESSION_APPLICATION_DETAILS");
            setIsEnableLoader(false);
            if (isOBPS?.bpa) {
              data.selectedAction = selectedAction;
              history.replace(`/digit-ui/employee/obps/response`, { data: data });
            }
            if (isOBPS?.isNoc) {
              history.push(`/digit-ui/employee/noc/response`, { data: data });
            }
            if (data?.Amendments?.length > 0) {
              if (variables?.AmendmentUpdate?.workflow?.action.includes("SEND_BACK")) {
                setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_SEND_BACK_UPDATE_SUCCESS") });
              } else if (variables?.AmendmentUpdate?.workflow?.action.includes("RE-SUBMIT")) {
                setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_RE_SUBMIT_UPDATE_SUCCESS") });
              } else if (variables?.AmendmentUpdate?.workflow?.action.includes("APPROVE")) {
                setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_APPROVE_UPDATE_SUCCESS") });
              } else if (variables?.AmendmentUpdate?.workflow?.action.includes("REJECT")) {
                setShowToast({ key: "success", label: t("ES_MODIFYWSCONNECTION_REJECT_UPDATE_SUCCESS") });
              }
              return;
            }
            if (data?.Licenses?.length > 0 && data?.Licenses[0]?.applicationNumber) {
              if (data?.Licenses[0]?.businessService?.includes("BPAREG")) {
                setShowToast({ key: "success", action: selectedAction });
                data.selectedAction = selectedAction;
                history.push(`/digit-ui/employee/obps/stakeholder-response`, { data: data });
                return;
              }
              setShowToast({ key: "success", action: selectedAction });
              history.replace(`/digit-ui/employee/tl/application-details/${data?.Licenses[0]?.applicationNumber}`);
              return;
            }
            setShowToast({ key: "success", label: selectedAction });
            // clearDataDetails && setTimeout(clearDataDetails, 3000);
            setTimeout(closeToast, 5000);
            // queryClient.clear();
            // queryClient.refetchQueries("APPLICATION_SEARCH");
            //push false status when reject
          },
        });
      }
      closeModal();
    }
  };

  const printCertificateWithESign = async () => {
    try {
      const fileStoreId = await getPermitOccupancyOrderSearchFilestore({ tenantId }, "buildingpermit-normal");

      // const callbackUrl = `${window.location.origin}/digit-ui/employee/obps/filestore/${id}`;
      const callbackUrl = `${window.location.origin}/digit-ui/employee/obps/bpa/esign/complete/${id}`;
      const authToken = localStorage.getItem("token");

      // Trigger eSign
      eSignCertificate(
        {
          fileStoreId,
          tenantId,
          callbackUrl,
          authToken,
          businessService: data?.applicationData?.businessService,
          selfCertification: isSelfCertification,
          serviceName: "bpa-service",
        },
        {
          onSuccess: () => void 0,
          onError: (error) => {
            setShowToast({
              key: "true",
              error: true,
              message: error.message || "Failed to initiate digital signing process, Kindly check if the document is e-signed already",
            });
          },
        }
      );
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: error.message || "Failed to prepare certificate for eSign, Kindly check if the document is e-signed already",
      });
    }
  };

  const printDrawingWithESign = async () => {
    try {
      const { id: fileStoreId, fullTenantId: tenant } = fetchOnlyFileStore(data?.edcrDetails?.updatedDxfFile);

      // const callbackUrl = `${window.location.origin}/digit-ui/citizen/obps/bpa/esign/complete/${id}/${fileStoreId}`;
      const callbackUrl = `${window.location.origin}/digit-ui/employee/obps/filestore/${id}`;
      const authToken = localStorage.getItem("token");

      // Trigger eSign
      eSignCertificate(
        {
          fileStoreId,
          tenantId: tenant,
          callbackUrl,
          authToken,
          businessService: data?.applicationData?.businessService,
          selfCertification: isSelfCertification,
          serviceName: "bpa-service",
        },
        {
          onSuccess: () => void 0,
          onError: (error) => {
            setShowToast({
              key: "true",
              error: true,
              message: error.message || "Failed to initiate digital signing process, Kindly check if the document is e-signed already",
            });
          },
        }
      );
    } catch (error) {
      setShowToast({
        key: "true",
        error: true,
        message: error.message || "Failed to prepare certificate for eSign, Kindly check if the document is e-signed already",
      });
    }
  };

  const [getOBPSRoles, setOBPSRoles] = useState([]);

  const searchOBPSRoles = async (appData) => {
    console.log("appData", appData);
    const category = appData?.applicationData?.landInfo?.unit?.[0]?.occupancyType;
    const subCategory = appData?.applicationData?.landInfo?.unit?.[0]?.usageCategory;
    const zone = appData?.applicationData?.additionalDetails?.zonenumber;
    const modulename = "bpa-service";
    const assignedTenantId = appData?.tenantId;

    const filters = { assignedTenantId: assignedTenantId, category: category, subcategory: subCategory, zone: zone, modulename: modulename };

    const response = await Digit.HRMSService.SearchEmpMap(tenantId, filters);

    console.log("response", response?.Employees);
    const Roles = response?.Employees?.map((item) => item?.roles);
    setOBPSRoles(Roles);
    console.log("Roles", Roles);
  };

  // console.log("data===", data);

  useEffect(() => {
    if (data) searchOBPSRoles(data);
  }, [data]);

  let isSingleButton = false;
  let isMenuBotton = false;

  let actions =
    workflowDetails?.data?.actionState?.nextActions?.filter((e) => {
      return e.roles?.includes(getOBPSRoles) || !e.roles;
    }) ||
    workflowDetails?.data?.nextActions?.filter((e) => {
      return e.roles?.includes(getOBPSRoles) || !e.roles;
    });

  if (Digit?.Utils?.obps?.filterForwardWhenApprovePresent) {
    actions = Digit.Utils.obps.filterForwardWhenApprovePresent(actions);
  }

  console.log("actions====", actions);
  console.log("userRoles====", userRoles);

  // let actions =
  //   workflowDetails?.data?.actionState?.nextActions?.filter((e) => {
  //     return userRoles?.some((role) => e.roles?.includes(role)) || !e.roles;
  //   }) ||
  //   workflowDetails?.data?.nextActions?.filter((e) => {
  //     return userRoles?.some((role) => e.roles?.includes(role)) || !e.roles;
  //   });

  if (actions && actions.length > 0) {
    if (!actions.some((a) => a.action === "EMPLOYEE_SAVE_AS_DRAFT")) {
      actions = [
        ...actions,
        {
          action: "EMPLOYEE_SAVE_AS_DRAFT",
          forcedName: "Save Draft",
        },
      ];
    }
  }

  if (
    ((window.location.href.includes("/obps") || window.location.href.includes("/noc")) && actions?.length == 1) ||
    (actions?.[0]?.redirectionUrl?.pathname.includes("/pt/property-details/") && actions?.length == 1)
  ) {
    isMenuBotton = false;
    isSingleButton = true;
  } else if (actions?.length > 0) {
    isMenuBotton = true;
    isSingleButton = false;
  }

  // if(actions?.length > 0){
  //   actions.push({
  //     action: "EMPLOYEE_SAVE_AS_DRAFT"
  //   })
  // }
  const handleZoneSubmit = (selectedZone, comment) => {
    const payload = {
      BPA:{ 
          ...data?.applicationData,
          riskType: data?.applicationData?.riskType ?? data?.applicationData?.additionalDetails?.riskType,
          additionalDetails: {
            ...data?.applicationData?.additionalDetails,
            zonenumber: selectedZone?.code
          },
          workflow: {
            action: "UPDATE_ZONE",
            comment: comment,
            comments: comment
          }
        },
        comment: comment,
    };
    submitAction(payload);
  };


  const employeeDraftSave = async (data, nocData = false, isOBPS = {}) => {
    // if(appData?.applicationData?.status === "INSPECTION_REPORT_PENDING" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_REPORT_INSPECTOR")).length > 0 && !canSubmit){
    //   alert(t("Please fill in the comments before submitting  "))
    // }
    // if (data?.BPA?.status === "INSPECTION_REPORT_PENDING") {
    //   const recommendation = fieldInspectionPending?.[0]?.Recommendations || "";
    //   if (fieldInspectionPending?.length === 0) {
    //     closeModal();
    //     setShowToast({ error: true, label: t("Please fill in the Field Inspection Report before submitting") });
    //     return;
    //   } else if (recommendation.trim().length < 20) {
    //     closeModal();
    //     setShowToast({ error: true, label: t("Please fill in the Field Inspection Report with at least 20 characters before submitting") });
    //     return;
    //   } else if (fieldInspectionPending?.[0]?.questionLength === 0) {
    //     closeModal();
    //     setShowToast({ error: true, label: t("Please fill in the Field Inspection Report before submitting") });
    //     return;
    //   } else {
    //     const isQuestionEmpty = fieldInspectionPending?.[0]?.questionList?.some((q, index) => !fieldInspectionPending?.[0]?.["Remarks_" + index]);
    //     if (isQuestionEmpty) {
    //       closeModal();
    //       setShowToast({ error: true, label: t("Please fill in all the questions in Field Inspection Report before submitting") });
    //       return;
    //     }
    //   }
    // }

    // if (data?.BPA?.workflow?.action !== "UPDATE_ZONE" && appData?.applicationData?.status === "DOC_VERIFICATION_PENDING") {
    //   const allRemarksFilled = areAllRemarksFilledForDocumentCheckList(checklistRemarks);

    //   if (!allRemarksFilled) {
    //     closeModal();
    //     setTimeout(() => {
    //       setShowToast(null);
    //     }, 3000);
    //     setShowToast({ key: "true", error: true, label: t("BPA_DOCUMENT_VERIFICATION_VALIDATION_LABEL") });
    //     return;
    //   }
    // }

    // if (data?.BPA?.comment?.length == 0) {
    //   closeModal();
    //   setShowToast({ error: true, label: t("Please fill in the comments before submitting") });
    // } else if (!data?.BPA?.additionalDetails?.blockingReason && data?.BPA?.workflow?.action == "BLOCK") {
    //   closeModal();
    //   setShowToast({ error: true, label: t("Please select Blocking reason") });
    // } else {
    setIsEnableLoader(true);
    if (typeof data?.customFunctionToExecute === "function") {
      data?.customFunctionToExecute({ ...data });
    }
    if (nocData !== false && nocMutation) {
      const nocPrmomises = nocData?.map((noc) => {
        return nocMutation?.mutateAsync(noc);
      });
      try {
        setIsEnableLoader(true);
        const values = await Promise.all(nocPrmomises);
        values &&
          values.map((ob) => {
            Digit.SessionStorage.del(ob?.Noc?.[0]?.nocType);
          });
      } catch (err) {
        setIsEnableLoader(false);
        let errorValue = err?.response?.data?.Errors?.[0]?.code
          ? t(err?.response?.data?.Errors?.[0]?.code)
          : err?.response?.data?.Errors?.[0]?.message || err;
        closeModal();
        setShowToast({ key: "error", error: { message: errorValue } });
        setTimeout(closeToast, 5000);
        return;
      }
    }
    try {
      const nonNullEntries = remainingDoc.filter((value) => !!value?.fileURL);
      const checklistPayload = {
        checkList: (nonNullEntries || []).map((doc) => {
          const existing = searchChecklistData?.checkList?.find((c) => c.documentuid === doc.id);
          return {
            id: existing?.id, // include if updating
            documentuid: doc?.id,
            applicationNo: id,
            tenantId,
            action: existing ? "update" : "INITIATE",
            remarks: checklistRemarks[doc?.id] || "",
          };
        }),
      };

      // if (isSelfCertification) {
      //   if (searchChecklistData?.checkList?.length > 0) {
      //     await Digit.OBPSService.BPACheckListUpdate({
      //       details: checklistPayload,
      //       filters: { tenantId },
      //     });
      //   } else {
      //     await Digit.OBPSService.BPACheckListCreate({
      //       details: checklistPayload,
      //       filters: {},
      //     });
      //   }
      // }

      if (
        data?.BPA?.workflow?.action !== "UPDATE_ZONE" &&
        appData?.applicationData?.status === "DOC_VERIFICATION_PENDING" &&
        checklistPayload?.checkList?.length > 0
      ) {
        if (searchChecklistData?.checkList?.length > 0) {
          await Digit.OBPSService.BPACheckListUpdate({
            details: checklistPayload,
            filters: { tenantId },
          });
        } else {
          await Digit.OBPSService.BPACheckListCreate({
            details: checklistPayload,
            filters: {},
          });
        }
      }
    } catch (err) {}

    //   const newCalculation = {
    //   isLatest: true,
    //   updatedBy: Digit.UserService.getUser()?.info?.name,
    //   taxHeadEstimates: adjustedAmounts
    //     .filter((row) => row.taxHeadCode !== "BPA_TOTAL") // exclude UI-only total row
    //     .map((row) => ({
    //       taxHeadCode: row.taxHeadCode,
    //       estimateAmount: row.adjustedAmount || 0, // baseline + delta
    //       category: row.category,
    //       remarks: row.remark || null,
    //       filestoreId: row.filestoreId || null,
    //     })),
    // };

    //   const oldCalculations = (data?.BPA?.additionalDetails?.calculations || [])?.map((c) => ({ ...c, isLatest: false }));;

    let payload = {
      ...data,
      BPA: {
        ...data?.BPA,
        additionalDetails: {
          ...data?.BPA?.additionalDetails,
          otherFeesDiscription: otherChargesDisc || "",
          adjustedAmounts: (adjustedAmounts || []).map(({ userModified, ...row }) => row),
          // calculations: [...oldCalculations, newCalculation],
          // selfCertificationCharges: {
          //   ...data?.BPA?.additionalDetails?.selfCertificationCharges,
          //   BPA_MALBA_CHARGES: malbafees?.length > 0 ? malbafees : "0",
          //   BPA_LABOUR_CESS: labourCess?.length > 0 ? labourCess : "0",
          //   BPA_WATER_CHARGES: waterCharges?.length > 0 ? waterCharges : "0",
          //   BPA_GAUSHALA_CHARGES_CESS: gaushalaFees?.length > 0 ? gaushalaFees : "0",
          //   BPA_LESS_ADJUSMENT_PLOT: lessAdjusment?.length > 0 ? lessAdjusment : "0",
          //   BPA_DEVELOPMENT_CHARGES: development?.length > 0 ? development : "0",
          //   BPA_OTHER_CHARGES: otherCharges?.length > 0 ? otherCharges : "0",
          // },
          siteImages:
            data?.BPA?.action === "SEND_FOR_INSPECTION_REPORT" &&
            (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length > 0
              ? siteImages?.documents
              : data?.BPA?.additionalDetails?.siteImages,
          // geoLocations: data?.BPA?.action === "SEND_FOR_INSPECTION_REPORT" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_INSPECTOR")).length > 0 ? geoLocations : data?.BPA?.additionalDetails?.geoLocations,
          // FieldReports: appData?.applicationData?.status === "INSPECTION_REPORT_PENDING" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_REPORT_INSPECTOR")).length > 0 ? canSubmit : null,
          fieldinspection_pending: fieldInspectionPending,
          draftComment: draftComment,
        },
        workflow: null,
      },
    };
    if (mutate) {
      setIsEnableLoader(true);
      mutate(payload, {
        onError: (error, variables) => {
          setIsEnableLoader(false);
          setShowToast({ key: "error", error });
          setTimeout(closeToast, 5000);
        },
        onSuccess: (data, variables) => {
          sessionStorage.removeItem("WS_SESSION_APPLICATION_DETAILS");
          setIsEnableLoader(false);
          if (isOBPS?.bpa) {
            data.selectedAction = selectedAction;
            history.replace(`/digit-ui/employee/obps/response`, { data: data });
          }
          if (isOBPS?.isNoc) {
            history.push(`/digit-ui/employee/noc/response`, { data: data });
          }
          if (data?.Amendments?.length > 0) {
            if (variables?.AmendmentUpdate?.workflow?.action.includes("SEND_BACK")) {
              setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_SEND_BACK_UPDATE_SUCCESS") });
            } else if (variables?.AmendmentUpdate?.workflow?.action.includes("RE-SUBMIT")) {
              setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_RE_SUBMIT_UPDATE_SUCCESS") });
            } else if (variables?.AmendmentUpdate?.workflow?.action.includes("APPROVE")) {
              setShowToast({ key: "success", label: t("ES_MODIFYSWCONNECTION_APPROVE_UPDATE_SUCCESS") });
            } else if (variables?.AmendmentUpdate?.workflow?.action.includes("REJECT")) {
              setShowToast({ key: "success", label: t("ES_MODIFYWSCONNECTION_REJECT_UPDATE_SUCCESS") });
            }
            refetch();
            return;
          }
          if (data?.Licenses?.length > 0 && data?.Licenses[0]?.applicationNumber) {
            if (data?.Licenses[0]?.businessService?.includes("BPAREG")) {
              setShowToast({ key: "success", action: selectedAction });
              data.selectedAction = selectedAction;
              history.push(`/digit-ui/employee/obps/stakeholder-response`, { data: data });
              return;
            }
            setShowToast({ key: "success", action: selectedAction });
            history.replace(`/digit-ui/employee/tl/application-details/${data?.Licenses[0]?.applicationNumber}`);
            return;
          }
          setShowToast({ key: "success", label: "Application Saved" });
          setAdjustedAmounts((prev = []) => (prev || []).map(({ userModified, ...row }) => row));
          refetch();
          refetchChecklist && refetchChecklist();
          setTimeout(closeToast, 5000);
          // queryClient.clear();
          // queryClient.refetchQueries("APPLICATION_SEARCH");
          //push false status when reject
        },
      });
    }
    // closeModal();
    // }
  };

  if (isLoading || bpaDocsLoading || isEnableLoader || loading) return <Loader />;

  const timelineStatusPrefix = workflowDetails?.data?.applicationBusinessService;
  const statusAttribute = "status";

  return (
    <Fragment>
      <div className={"employee-main-application-details"}>
        <div className="cardHeaderWithOptions" style={{ marginRight: "auto", maxWidth: "960px" }}>
          <Header styles={{ marginLeft: "0px", paddingTop: "10px", fontSize: "32px" }}>{t("CS_TITLE_APPLICATION_DETAILS")}</Header>
          <div
            style={{
              display: "flex",
              gap: "8px",
              flexWrap: "nowrap",
              alignItems: !isMobile ? "center" : "left",
              flexDirection: !isMobile ? "row" : "column",
            }}
          >
            <div>
              {dowloadOptions && dowloadOptions.length > 0 && (
                <MultiLink
                  className="multilinkWrapper"
                  onHeadClick={() => setShowOptions(!showOptions)}
                  displayOptions={showOptions}
                  options={dowloadOptions}
                />
              )}
            </div>
            <LinkButton label={t("VIEW_TIMELINE")} style={{ color: "#A52A2A" }} onClick={handleViewTimeline}></LinkButton>
            {data?.applicationData?.status === "FIELDINSPECTION_INPROGRESS" &&
              (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length > 0 && (
                <LinkButton label={t("VIEW_INSPECTION")} style={{ color: "#A52A2A" }} onClick={handleViewInspecction}></LinkButton>
              )}
          </div>
        </div>
        {/* <ApplicationDetailsTemplate
        applicationDetails={data}
        isLoading={isLoading}
        isDataLoading={isLoading}
        applicationData={data?.applicationData}
        nocMutation={nocMutation}
        mutate={mutate}
        id={"timeline"}
        workflowDetails={workflowDetails}
        businessService={workflowDetails?.data?.applicationBusinessService ? workflowDetails?.data?.applicationBusinessService : data?.applicationData?.businessService}
        moduleCode="BPA"
        showToast={showToast}
        ActionBarStyle={isMobile?{}:{paddingRight:"50px"}}
        MenuStyle={isMobile?{}:{right:"50px"}}
        setShowToast={setShowToast}
        closeToast={closeToast}
        statusAttribute={"state"}
        timelineStatusPrefix={`WF_${workflowDetails?.data?.applicationBusinessService ? workflowDetails?.data?.applicationBusinessService : data?.applicationData?.businessService}_`}
      /> */}

        <div style={{ marginTop: isMobile ? "100px" : "" }}>
          {data?.applicationDetails
            ?.filter((ob) => Object.keys(ob)?.length > 0)
            .map((detail, index, arr) => {
              return (
                <div key={index}>
                  {detail?.title === "BPA_APPLICANT_DETAILS_HEADER" && <CitizenAndArchitectPhoto data={data?.applicationData} />}
                  {!detail?.isNotAllowed ? (
                    detail?.isFieldInspection && data?.applicationData?.additionalDetails?.isSelfCertification ? null : (
                      <Card
                        key={index}
                        // style={!detail?.additionalDetails?.fiReport && detail?.title === "" ? { marginTop: "-30px" } : {}}
                      >
                        {!detail?.isTitleVisible ? (
                          <CardSubHeader style={{ fontSize: "20px", marginTop: "20px" }}>{t(detail?.title)}</CardSubHeader>
                        ) : null}

                        <div
                          style={
                            detail?.isBackGroundColor
                              ? {
                                  marginTop: "19px",
                                  background: "#FAFAFA",
                                  border: "1px solid #D6D5D4",
                                  borderRadius: "4px",
                                  padding: "8px",
                                  lineHeight: "19px",
                                  maxWidth: "950px",
                                  minWidth: "280px",
                                }
                              : {}
                          }
                        >
                          {!detail?.isFeeDetails && detail?.additionalDetails?.values?.length > 0
                            ? detail?.additionalDetails?.values?.map((value) => (
                                <div key={value?.title}>
                                  {!detail?.isTitleRepeat && value?.isHeader ? (
                                    <CardSubHeader style={{ fontSize: "20px", marginTop: "20px" }}>{t(value?.title)}</CardSubHeader>
                                  ) : null}
                                </div>
                              ))
                            : null}
                          <StatusTable>
                            {/* to get common values */}
                            {detail?.isCommon && detail?.values?.length > 0
                              ? detail?.values?.map((value) => {
                                  if (value?.isUnit)
                                    return (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        text={
                                          value?.value
                                            ? `${getTranslatedValues(value?.value, value?.isNotTranslated, value?.title)} ${t(value?.isUnit)}`
                                            : t("CS_NA")
                                        }
                                      />
                                    );
                                  if (value?.isLink)
                                    return (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        text={
                                          <div>
                                            <Link to={value?.to}>
                                              <span className="link">{value?.value}</span>
                                            </Link>
                                          </div>
                                        }
                                      />
                                    );
                                  else
                                    return (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        text={getTranslatedValues(value?.value, value?.isNotTranslated, value?.title) || t("CS_NA")}
                                      />
                                    );
                                })
                              : null}
                            {/* to get additional common values */}
                            {!detail?.isFeeDetails && detail?.additionalDetails?.values?.length > 0
                              ? detail?.additionalDetails?.values?.map((value) => (
                                  <div key={value?.title}>
                                    {!detail?.isTitleRepeat && !value?.isHeader && !value?.isUnit ? (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        textStyle={
                                          value?.value === "Paid" ? { color: "darkgreen" } : value?.value === "Unpaid" ? { color: "red" } : {}
                                        }
                                        text={value?.value ? getTranslatedValues(value?.value, value?.isNotTranslated, value?.title) : t("CS_NA")}
                                      />
                                    ) : null}
                                    {!detail?.isTitleRepeat && value?.isUnit ? (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        text={
                                          value?.value
                                            ? `${getTranslatedValues(value?.value, value?.isNotTranslated, value?.title)} ${t(value?.isUnit)}`
                                            : t("CS_NA")
                                        }
                                      />
                                    ) : null}
                                    {/* {!detail?.isTitleRepeat && value?.isHeader ? (
                                <CardSubHeader style={{ fontSize: "20px", marginTop: "20px" }}>{t(value?.title)}</CardSubHeader>
                              ) : null} */}
                                  </div>
                                ))
                              : null}

                            {/* to get subOccupancyValues values */}
                            {detail?.isSubOccupancyTable && detail?.additionalDetails?.subOccupancyTableDetails ? (
                              <SubOccupancyTable edcrDetails={detail?.additionalDetails} applicationData={data?.applicationData} />
                            ) : null}

                            {/* to get Scrutiny values */}
                            {detail?.isScrutinyDetails && detail?.additionalDetails?.scruntinyDetails?.length > 0 ? (
                              // detail?.additionalDetails?.scruntinyDetails.map((scrutiny) => {

                              //   return (
                              //   <Fragment key={scrutiny?.title}>
                              //     {/* <Row className="border-none" label={t(scrutiny?.title)} />
                              //     <LinkButton
                              //       onClick={() => downloadDiagram(scrutiny?.value)}
                              //       label={<PDFSvg />}
                              //     ></LinkButton>
                              //     <p
                              //       style={{
                              //         marginTop: "8px",
                              //         marginBottom: "20px",
                              //         fontWeight: "bold",
                              //         fontSize: "16px",
                              //         lineHeight: "19px",
                              //         color: "#505A5F",
                              //         fontWeight: "400",
                              //       }}
                              //     >
                              //       {t(scrutiny?.text)}
                              //     </p> */}
                              //   </Fragment>
                              // )})
                              <React.Fragment>
                                <Table
                                  className="customTable table-border-style"
                                  t={t}
                                  data={detail?.additionalDetails?.scruntinyDetails}
                                  columns={documentsColumnsEDCR}
                                  getCellProps={() => ({ style: {} })}
                                  disableSort={false}
                                  autoSort={true}
                                  manualPagination={false}
                                  isPaginationRequired={false}
                                />

                                {detail?.isScrutinyDetails && data?.applicationData?.additionalDetails?.oldEDCR?.length > 0 && (
                                  <Table
                                    className="customTable table-border-style"
                                    t={t}
                                    data={data?.applicationData?.additionalDetails?.oldEDCR}
                                    columns={oldEDCRDocumentsColumns}
                                    getCellProps={() => ({ style: {} })}
                                    disableSort={false}
                                    autoSort={true}
                                    manualPagination={false}
                                    isPaginationRequired={false}
                                  />
                                )}
                              </React.Fragment>
                            ) : null}

                            {/* to get Owner values */}
                            {detail?.isOwnerDetails && detail?.additionalDetails?.owners?.length > 0
                              ? detail?.additionalDetails?.owners.map((owner, index) => (
                                  <div
                                    key={index}
                                    style={
                                      detail?.additionalDetails?.owners?.length > 1
                                        ? {
                                            marginTop: "19px",
                                            background: "#FAFAFA",
                                            border: "1px solid #D6D5D4",
                                            borderRadius: "4px",
                                            padding: "8px",
                                            lineHeight: "19px",
                                            maxWidth: "950px",
                                            minWidth: "280px",
                                          }
                                        : {}
                                    }
                                  >
                                    {detail?.additionalDetails?.owners?.length > 1 ? (
                                      <Row className="border-none" label={`${t("Owner")} - ${index + 1}`} />
                                    ) : null}
                                    {owner?.values.map((value) => (
                                      <Row
                                        className="border-none"
                                        label={t(value?.title)}
                                        text={getTranslatedValues(value?.value, value?.isNotTranslated, value?.title) || t("CS_NA")}
                                        key={value?.title}
                                      />
                                    ))}
                                  </div>
                                ))
                              : null}
                            {detail?.title === "BPA_DOCUMENT_DETAILS_LABEL" &&
                              (data?.applicationData?.additionalDetails?.isSelfCertification ? (
                                <div>
                                  <StatusTable
                                    style={{
                                      display: "flex",
                                      gap: "20px",
                                      flexWrap: "wrap",
                                      justifyContent: "space-between",
                                    }}
                                  >
                                    {sitePhotos?.length > 0 &&
                                      [...sitePhotos].map((doc, index) => (
                                        <NocSitePhotographsBPA
                                          key={doc?.values?.[0]?.filestoreId}
                                          url={doc?.values?.[0]?.fileURL}
                                          documentType={doc?.title}
                                          coordinates={
                                            index === 0
                                              ? data?.applicationData?.landInfo?.address?.geoLocation
                                              : data?.applicationData?.additionalDetails?.geoLocationTwo
                                          }
                                        />
                                      ))}
                                  </StatusTable>
                                  {pdfLoading ? (
                                    <Loader />
                                  ) : (
                                    <Table
                                      className="customTable table-border-style"
                                      t={t}
                                      data={documentsData}
                                      columns={documentsColumns}
                                      getCellProps={() => ({ style: {} })}
                                      disableSort={true}
                                      autoSort={false}
                                      manualPagination={false}
                                      isPaginationRequired={false}
                                    />
                                  )}
                                  {/* <StatusTable>
                                {remainingDoc?.length > 0 && (
                                  <BPADocumentChecklist
                                    documents={remainingDoc}
                                    applicationNo={id}
                                    tenantId={tenantId}
                                    onRemarksChange={setChecklistRemarks}
                                  />
                                )}
                              </StatusTable> */}
                                  {ecbcDocumentsData?.length > 0 && (
                                    <div>
                                      {pdfLoading || isFileLoading ? (
                                        <Loader />
                                      ) : (
                                        <Table
                                          className="customTable table-border-style"
                                          t={t}
                                          data={ecbcDocumentsData}
                                          columns={documentsColumnsECBC}
                                          getCellProps={() => ({ style: {} })}
                                          disableSort={false}
                                          autoSort={true}
                                          manualPagination={false}
                                          isPaginationRequired={false}
                                        />
                                      )}
                                    </div>
                                  )}
                                </div>
                              ) : (
                                <>
                                  {/* <CardSubHeader>{t("BPA_DOCUMENT_DETAILS_LABEL")}</CardSubHeader>
                          <hr style={{ border: "0.5px solid #eaeaea", margin: "0 0 16px 0" }} /> */}
                                  <StatusTable
                                    style={{
                                      display: "flex",
                                      gap: "20px",
                                      flexWrap: "wrap",
                                      justifyContent: "space-between",
                                    }}
                                  >
                                    {sitePhotos?.length > 0 &&
                                      [...sitePhotos].map((doc, index) => (
                                        <NocSitePhotographsBPA
                                          key={doc?.values?.[0]?.filestoreId}
                                          url={doc?.values?.[0]?.fileURL}
                                          documentType={doc?.title}
                                          coordinates={
                                            index === 0
                                              ? data?.applicationData?.landInfo?.address?.geoLocation
                                              : data?.applicationData?.additionalDetails?.geoLocationTwo
                                          }
                                        />
                                      ))}
                                  </StatusTable>
                                  {!(
                                    data?.applicationData?.status === "DOC_VERIFICATION_PENDING" &&
                                    user?.info?.roles?.some((role) => role.code === "OBPAS_BPA_DM")
                                  ) &&
                                    ["DOC_VERIFICATION_PENDING", "FIELDINSPECTION_INPROGRESS", "INSPECTION_REPORT_PENDING"].includes(
                                      data?.applicationData?.status
                                    ) && (
                                      <div>
                                        {
                                          <div>
                                            {pdfLoading ? (
                                              <Loader />
                                            ) : (
                                              <Table
                                                className="customTable table-border-style"
                                                t={t}
                                                data={documentsData}
                                                columns={documentsColumns}
                                                getCellProps={() => ({ style: {} })}
                                                disableSort={true}
                                                autoSort={false}
                                                manualPagination={false}
                                                isPaginationRequired={false}
                                              />
                                            )}
                                          </div>
                                        }
                                      </div>
                                    )}
                                  {data?.applicationData?.status != "DOC_VERIFICATION_PENDING" &&
                                    !["FIELDINSPECTION_INPROGRESS", "INSPECTION_REPORT_PENDING"].includes(data?.applicationData?.status) && (
                                      <div>
                                        {
                                          <StatusTable>
                                            {remainingDoc?.length > 0 && (
                                              <BPADocumentChecklist
                                                documents={remainingDoc}
                                                applicationNo={id}
                                                tenantId={tenantId}
                                                onRemarksChange={setChecklistRemarks}
                                                readOnly="true"
                                              />
                                            )}
                                          </StatusTable>
                                        }
                                      </div>
                                    )}
                                  {data?.applicationData?.status === "DOC_VERIFICATION_PENDING" &&
                                    user?.info?.roles?.some((role) => role.code === "OBPAS_BPA_DM") &&
                                    !["FIELDINSPECTION_INPROGRESS", "INSPECTION_REPORT_PENDING"].includes(data?.applicationData?.status) && (
                                      <div>
                                        <CardSubHeader>{t("BPA_TITILE_DOCUMENT_UPLOADED")}</CardSubHeader>
                                        <StatusTable>
                                          {remainingDoc?.length > 0 && (
                                            <BPADocumentChecklist
                                              documents={remainingDoc}
                                              applicationNo={id}
                                              tenantId={tenantId}
                                              onRemarksChange={setChecklistRemarks}
                                              readOnly={false}
                                            />
                                          )}
                                        </StatusTable>
                                      </div>
                                    )}
                                  {/* <CardSubHeader>{t("BPA_ECBC_DETAILS_LABEL")}</CardSubHeader>
                          <hr style={{ border: "0.5px solid #eaeaea", margin: "0 0 16px 0" }} /> */}
                                  {ecbcDocumentsData?.length > 0 && (
                                    <div>
                                      {pdfLoading || isFileLoading ? (
                                        <Loader />
                                      ) : (
                                        <Table
                                          className="customTable table-border-style"
                                          t={t}
                                          data={ecbcDocumentsData}
                                          columns={documentsColumnsECBC}
                                          getCellProps={() => ({ style: {} })}
                                          disableSort={false}
                                          autoSort={true}
                                          manualPagination={false}
                                          isPaginationRequired={false}
                                        />
                                      )}
                                    </div>
                                  )}
                                  {/* <CardSubHeader>{t("BPA_OWNER_DETAILS_LABEL")}</CardSubHeader>
                          <hr style={{ border: "0.5px solid #eaeaea", margin: "0 0 16px 0" }} /> */}
                                </>
                              ))}

                            {/* to get FieldInspection values */}
                            {detail?.isFieldInspection ? (
                              <div>
                                {/* { data?.applicationData?.additionalDetails?.isSelfCertification &&
                                (
                                  <Card>
                                    <InspectionReport
                                      isCitizen={true}
                                      fiReport={data?.applicationData?.additionalDetails?.fieldinspection_pending}
                                      onSelect={onChangeReport}
                                    />
                                  </Card>
                              )} */}
                                {data?.applicationData?.status === "FIELDINSPECTION_INPROGRESS" &&
                                  (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length > 0 && (
                                    <div>
                                      {isMobile ? (
                                        <Card>
                                          <div id="fieldInspection"></div>
                                          <SiteInspection
                                            siteImages={siteImages}
                                            setSiteImages={setSiteImages}
                                            geoLocations={geoLocations}
                                            customOpen={routeToImage}
                                          />
                                        </Card>
                                      ) : (
                                        <Card>
                                          <div id="fieldInspection">{t("Please Use Mobile Device for Field Inspection.")}</div>
                                        </Card>
                                      )}
                                    </div>
                                  )}

                                {data?.applicationData?.status === "FIELDINSPECTION_INPROGRESS" &&
                                  (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length === 0 && (
                                    <Card>
                                      <div id="fieldInspection">
                                        {t("Site Inspection is in progress, Checklist will be available once completed.")}
                                      </div>
                                    </Card>
                                  )}

                                {data?.applicationData?.status !== "FIELDINSPECTION_INPROGRESS" && siteImages?.documents?.length > 0 && (
                                  <Card>
                                    {/* <CardSectionHeader style={{ marginTop: "20px" }}>{t("BPA_FIELD_INSPECTION_DOCUMENTS")}</CardSectionHeader>
                                  <Table
                                    className="customTable table-border-style"
                                    t={t}
                                    data={documentData}
                                    columns={documentsColumnsSiteImage}
                                    getCellProps={() => ({ style: {} })}
                                    disableSort={false}
                                    autoSort={true}
                                    manualPagination={false}
                                    isPaginationRequired={false}
                                  /> */}
                                    <StatusTable
                                      style={{
                                        display: "flex",
                                        gap: "20px",
                                        flexWrap: "wrap",
                                        justifyContent: "space-between",
                                      }}
                                    >
                                      {siteImages?.documents?.length > 0 &&
                                        siteImages?.documents?.map((doc) => (
                                          <BPASitePhotographs
                                            key={doc?.fileStoreId || doc?.documentUid}
                                            filestoreId={doc?.fileStoreId || doc?.documentUid}
                                            documentType={doc?.documentType}
                                            coordinates={{
                                              latitude: doc?.latitude,
                                              longitude: doc?.longitude,
                                            }}
                                          />
                                        ))}
                                    </StatusTable>
                                    {geoLocations?.length > 0 && (
                                      <React.Fragment>
                                        <CardSectionHeader style={{ marginBottom: "16px", marginTop: "32px" }}>
                                          {t("SITE_INSPECTION_IMAGES_LOCATIONS")}
                                        </CardSectionHeader>
                                        <CustomLocationSearch position={geoLocations} />
                                      </React.Fragment>
                                    )}
                                  </Card>
                                )}
                                {data?.applicationData?.status === "INSPECTION_REPORT_PENDING" &&
                                  (userInfo?.info?.roles.filter((role) => role.code === "BPA_FIELD_INSPECTOR")).length > 0 && (
                                    <Card>
                                      <InspectionReport
                                        isCitizen={true}
                                        fiReport={
                                          fieldInspectionPending?.length > 0
                                            ? fieldInspectionPending
                                            : data?.applicationData?.additionalDetails?.fieldinspection_pending
                                        }
                                        onSelect={onChangeReport}
                                      />
                                      {/* <SubmitBar ref={menuRef} style={{marginTop: "10px"}} label={t("Save Draft")} onSubmit={() => employeeDraftSave({BPA: data?.applicationData}, false, {})} /> */}
                                    </Card>
                                  )}
                                {data?.applicationData?.status != "INSPECTION_REPORT_PENDING" &&
                                  data?.applicationData?.additionalDetails?.fieldinspection_pending?.length > 0 && (
                                    <Card>
                                      <InspectionReportDisplay fiReport={data?.applicationData?.additionalDetails?.fieldinspection_pending} />
                                    </Card>
                                  )}
                              </div>
                            ) : null}

                            {/* to get NOC values */}
                            {detail?.additionalDetails?.noc?.length > 0
                              ? detail?.additionalDetails?.noc.map((nocob, ind) => (
                                  <div
                                    key={ind}
                                    style={{
                                      marginTop: "19px",
                                      background: "#FAFAFA",
                                      border: "1px solid #D6D5D4",
                                      borderRadius: "4px",
                                      padding: "8px",
                                      lineHeight: "19px",
                                      maxWidth: "960px",
                                      minWidth: "280px",
                                    }}
                                  >
                                    <StatusTable>
                                      <Row
                                        className="border-none"
                                        label={t(`${`BPA_${detail?.additionalDetails?.data?.nocType}_HEADER`}`)}
                                        labelStyle={{ fontSize: "20px" }}
                                      ></Row>
                                      <Row
                                        className="border-none"
                                        label={t(`${detail?.values?.[0]?.title}`)}
                                        textStyle={{ marginLeft: "10px" }}
                                        text={getTranslatedValues(detail?.values?.[0]?.value, detail?.values?.[0]?.isNotTranslated)}
                                      />
                                      <Row
                                        className="border-none"
                                        label={t(`${detail?.values?.[1]?.title}`)}
                                        textStyle={
                                          Digit?.Utils?.obps?.isAppStatus(detail?.values?.[1]?.value, "APPROVED", "AUTO_APPROVED")
                                            ? { marginLeft: "10px", color: "#00703C" }
                                            : { marginLeft: "10px", color: "#D4351C" }
                                        }
                                        text={getTranslatedValues(detail?.values?.[1]?.value, detail?.values?.[1]?.isNotTranslated)}
                                      />
                                      {detail?.values?.[2]?.value ? (
                                        <Row
                                          className="border-none"
                                          label={t(`${detail?.values?.[2]?.title}`)}
                                          textStyle={{ marginLeft: "10px" }}
                                          text={getTranslatedValues(detail?.values?.[2]?.value, detail?.values?.[2]?.isNotTranslated)}
                                        />
                                      ) : null}
                                      {detail?.values?.[3]?.value ? (
                                        <Row
                                          className="border-none"
                                          label={t(`${detail?.values?.[3]?.title}`)}
                                          textStyle={{ marginLeft: "10px" }}
                                          text={getTranslatedValues(detail?.values?.[3]?.value, detail?.values?.[3]?.isNotTranslated)}
                                        />
                                      ) : null}
                                      {detail?.values?.[3]?.value ? (
                                        <Row
                                          className="border-none"
                                          label={t(`${detail?.values?.[4]?.title}`)}
                                          textStyle={{ marginLeft: "10px" }}
                                          text={getTranslatedValues(detail?.values?.[4]?.value, detail?.values?.[4]?.isNotTranslated)}
                                        />
                                      ) : null}
                                      <Row className="border-none" label={t(`${nocob?.title}`)}></Row>
                                    </StatusTable>
                                    <StatusTable>
                                      {nocob?.values ? (
                                        <DocumentsPreview
                                          documents={getOrderDocuments(nocob?.values, true)}
                                          svgStyles={{}}
                                          isSendBackFlow={false}
                                          isHrLine={true}
                                          titleStyles={{
                                            fontSize: "18px",
                                            lineHeight: "24px",
                                            fontWeight: 700,
                                            marginBottom: "10px",
                                          }}
                                        />
                                      ) : (
                                        <div>
                                          <CardText>{t("BPA_NO_DOCUMENTS_UPLOADED_LABEL")}</CardText>
                                        </div>
                                      )}
                                    </StatusTable>
                                  </div>
                                ))
                              : null}

                            {/* to get permit values */}
                            {!detail?.isTitleVisible && detail?.additionalDetails?.permit?.length > 0
                              ? detail?.additionalDetails?.permit?.map((value) => <CardText key={value?.title}>{value?.title}</CardText>)
                              : null}

                            {/* to get Fee values */}
                            {detail?.additionalDetails?.inspectionReport && detail?.isFeeDetails && (
                              <ScruntinyDetails scrutinyDetails={detail?.additionalDetails} paymentsList={[]} />
                            )}
                            {/*blocking reason*/}
                            {detail?.additionalDetails?.inspectionReport &&
                              detail?.isFeeDetails &&
                              (workflowDetails?.data?.actionState?.nextActions?.[0]?.state == "POST_PAYMENT_CITIZEN_APPROVAL_PENDING" ||
                                workflowDetails?.data?.actionState?.state == "POST_PAYMENT_CITIZEN_APPROVAL_PENDING" ||
                                workflowDetails?.data?.actionState?.state == "POST_PAYMENT_INPROGRESS") && (
                                <div
                                  style={{
                                    marginTop: "19px",
                                    background: "#FAFAFA",
                                    border: "1px solid #D6D5D4",
                                    borderRadius: "4px",
                                    padding: "8px",
                                    lineHeight: "19px",
                                    maxWidth: "950px",
                                    minWidth: "280px",
                                  }}
                                >
                                  <Row
                                    className="border-none"
                                    label={t(`BLOCKING_REASON`)}
                                    labelStyle={{ fontSize: "15px" }}
                                    text={data?.applicationData.additionalDetails.blockingReason || "NA"}
                                  >
                                    {" "}
                                  </Row>
                                </div>
                              )}
                          </StatusTable>
                          {detail?.title === "BPA_APPLICANT_DETAILS_HEADER" && (
                            <div style={{ marginTop: "5px" }}>
                              {pdfLoading || isOwnerFileLoading ? (
                                <Loader />
                              ) : (
                                <Table
                                  className="customTable table-border-style"
                                  t={t}
                                  data={ownerDocumentsData}
                                  columns={documentsColumnsOwner}
                                  getCellProps={() => ({ style: {} })}
                                  disableSort={false}
                                  autoSort={true}
                                  manualPagination={false}
                                  isPaginationRequired={false}
                                />
                              )}
                            </div>
                          )}
                        </div>
                      </Card>
                    )
                  ) : null}

                  {detail?.title === "BPA_APPLICANT_DETAILS_HEADER" &&
                    (data?.applicationData?.additionalDetails?.stakeholderName ||
                      data?.applicationData?.additionalDetails?.architectid ||
                      data?.applicationData?.additionalDetails?.architectMobileNumber) && (
                      <Card>
                        <CardSubHeader>{t("BPA_PROFESSIONAL_DETAILS") || "Professional Details"}</CardSubHeader>
                        <div style={{ marginBottom: "30px", background: "#FAFAFA", padding: "16px", borderRadius: "4px" }}>
                          <StatusTable>
                            <RenderRow
                              label={t("BPA_PROFESSIONAL_NAME_LABEL")}
                              text={
                                data?.applicationData?.additionalDetails?.stakeholderName || data?.applicationData?.additionalDetails?.architectName
                              }
                            />
                            <RenderRow label={t("BPA_PROFESSIONAL_EMAIL_LABEL")} text={data?.applicationData?.additionalDetails?.architectEmailId} />
                            <RenderRow
                              label={t("BPA_PROFESSIONAL_REGISTRATION_ID_LABEL")}
                              text={
                                data?.applicationData?.additionalDetails?.architectid ||
                                data?.applicationData?.additionalDetails?.stakeholderRegistrationNumber
                              }
                            />
                            <RenderRow
                              label={t("BPA_PROFESSIONAL_REGISTRATION_ID_VALIDITY_LABEL")}
                              text={formatDate(data?.applicationData?.additionalDetails?.professionalRegIdValidity)}
                            />
                            <RenderRow
                              label={t("BPA_PROFESSIONAL_MOBILE_NO_LABEL")}
                              text={data?.applicationData?.additionalDetails?.architectMobileNumber}
                            />
                            <RenderRow
                              label={t("BPA_PROFESSIONAL_ADDRESS_LABEL")}
                              text={data?.applicationData?.additionalDetails?.stakeholderAddress}
                            />
                          </StatusTable>
                        </div>
                      </Card>
                    )}
                </div>
              );
            })}
        </div>

        <Card
          style={{
            padding: "20px",
            marginBottom: "30px",
            borderRadius: "12px",
            boxShadow: "0 4px 12px rgba(0,0,0,0.08)",
            border: "1px solid #f0f0f0",
            background: "#fff",
          }}
        >
          {/* <CardSubHeader style={{fontSize:"20px", color:"#3f4351"}}>{t("BPA_P2_SUMMARY_FEE_EST_MANUAL")}</CardSubHeader>
           <hr style={{ border: "0.5px solid #eaeaea", margin: "0 0 16px 0" }} />
          <CardLabel>{t("BPA_COMMON_DEVELOPMENT_AMT")}</CardLabel>
          <TextInput
            t={t}
            type={"text"}
            isMandatory={false}
            optionKey="i18nKey"
            name="development"
            defaultValue={data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_DEVELOPMENT_CHARGES}
            value={development}
            onChange={(e) => {
              setDevelopmentVal(e.target.value);
            }}
            {...{ required: true, pattern: "^[0-9]*$" }}
          />
          <CardLabel>{t("BPA_COMMON_OTHER_AMT")}</CardLabel>
          <TextInput
            t={t}
            type={"text"}
            isMandatory={false}
            optionKey="i18nKey"
            name="otherCharges"
            defaultValue={data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_OTHER_CHARGES}
            value={otherCharges}
            onChange={(e) => {
              setOtherChargesVal(e.target.value);
            }}
            {...{ required: true, pattern: /^[0-9]*$/ }}
          />
          {parseInt(otherCharges) > 0 ? (
            <div>
              <CardLabel>{t("BPA_COMMON_OTHER_AMT_DISCRIPTION")}</CardLabel>
              <TextArea
                t={t}
                type={"text"}
                name="otherChargesDiscription"
                defaultValue={data?.applicationData?.additionalDetails?.otherFeesDiscription}
                value={otherChargesDisc}
                onChange={(e) => {
                  setOtherChargesDis(e.target.value);
                }}
                {...{ required: true }}
              />
            </div>
          ) : null}
          <CardLabel>{t("BPA_COMMON_LESS_AMT")}</CardLabel>
          <TextInput
            t={t}
            type={"text"}
            isMandatory={false}
            optionKey="i18nKey"
            name="lessAdjusment"
            defaultValue={data?.applicationData?.additionalDetails?.selfCertificationCharges?.BPA_LESS_ADJUSMENT_PLOT}
            value={lessAdjusment}
            onChange={(e) => {
              setLessAdjusmentVal(e.target.value);
            }}
            {...{ required: true, pattern: "^[0-9]*$" }}
          /> */}
          {isLoading ? (
            <Loader />
          ) : (
            <FeeEstimation
              data={data}
              edcrDetails={data?.edcrDetails}
              disable={isBpaReadOnly}
              currentStepData={{
                createdResponse: {
                  ...(data?.applicationData || {}),
                },
              }}
              development={development}
              otherCharges={otherCharges}
              lessAdjusment={lessAdjusment}
              otherChargesDisc={otherChargesDisc}
              labourCess={labourCess}
              gaushalaFees={gaushalaFees}
              malbafees={malbafees}
              waterCharges={waterCharges}
              adjustedAmounts={adjustedAmounts}
              setAdjustedAmounts={setAdjustedAmounts}
              collectionData={data?.collectionBillDetails}
              actions={actions}
            />
          )}
        </Card>

        <Card>
          {workflowDetails?.data?.timeline?.length > 0 && (
            <React.Fragment>
              <BreakLine />
              {(workflowDetails?.isLoading || isLoading) && <Loader />}
              {!workflowDetails?.isLoading && !isLoading && (
                <Fragment>
                  <div id="timeline">
                    <CardSectionHeader style={{ marginBottom: "16px", marginTop: "32px" }}>
                      {t("ES_APPLICATION_DETAILS_APPLICATION_TIMELINE")}
                    </CardSectionHeader>
                    {/* {workflowDetails?.data?.timeline && workflowDetails?.data?.timeline?.length === 1 ? (
                      <CheckPoint
                        isCompleted={true}
                        label={t(`${timelineStatusPrefix}${workflowDetails?.data?.timeline[0]?.state}`)}
                        customChild={getTimelineCaptions(workflowDetails?.data?.timeline[0], workflowDetails?.data?.timeline)}
                      />
                    ) : (
                      <ConnectingCheckPoints>
                        {workflowDetails?.data?.timeline &&
                          workflowDetails?.data?.timeline
                            .slice(0, showAllTimeline ? workflowDetails?.data.timeline.length : 2)
                            .filter(item => item?.performedAction !== "SAVE_AS_DRAFT")
                            .map((checkpoint, index, arr) => {
                              let timelineStatusPostfix = "";
                              if (window.location.href.includes("/obps/")) {
                                if (
                                  workflowDetails?.data?.timeline[index - 1]?.state?.includes("BACK_FROM") ||
                                  workflowDetails?.data?.timeline[index - 1]?.state?.includes("SEND_TO_CITIZEN")
                                )
                                  timelineStatusPostfix = `_NOT_DONE`;
                                else if (checkpoint?.performedAction === "SEND_TO_ARCHITECT") timelineStatusPostfix = `_BY_ARCHITECT_DONE`;
                                else timelineStatusPostfix = index == 0 ? "" : `_DONE`;
                              }

                              return (
                                <React.Fragment key={index}>
                                  <CheckPoint
                                    keyValue={index}
                                    isCompleted={index === 0}
                                    info={checkpoint.comment}
                                    label={t(
                                      `${timelineStatusPrefix}${checkpoint?.performedAction === "REOPEN" ? checkpoint?.performedAction : checkpoint?.[statusAttribute]
                                      }${timelineStatusPostfix}`
                                    )}
                                    customChild={getTimelineCaptions(checkpoint, index, workflowDetails?.data?.timeline)}
                                  />
                                </React.Fragment>
                              );
                            })}
                      </ConnectingCheckPoints>
                    )} */}
                    {/* <BPAApplicationTimeline application={data?.applicationData} id={id} /> */}
                    <NewApplicationTimeline workflowDetails={workflowDetails?.data} t={t} />
                    {/* {workflowDetails?.data?.timeline?.length > 2 && (
                      <LinkButton label={showAllTimeline ? t("COLLAPSE") : t("VIEW_TIMELINE")} onClick={toggleTimeline}></LinkButton>
                    )} */}
                  </div>
                </Fragment>
              )}
            </React.Fragment>
          )}
        </Card>

        {actions?.length > 0 && data?.applicationData?.status !== "FIELDINSPECTION_INPROGRESS" && (
          <Card>
            <CardSectionHeader>{t("Saved Comments")}</CardSectionHeader>
            <RichTextBox
              value={draftComment}
              onChange={(e) => setDraftComment(e.target.value)}
              placeholder={t("Add Comments")}
              className="checklist-table-textarea"
              style={{ overflow: "hidden", maxHeight: "1500px" }}
              maxLength={5000}
            />
            {/* <SubmitBar ref={menuRef} style={{marginTop: "10px"}} label={t("Save Draft")} onSubmit={() => employeeDraftSave({BPA: data?.applicationData}, false, {})} /> */}
          </Card>
        )}

        {showPdfModal && (
          <PdfPreviewModal
            open={showPdfModal}
            url={pdfUrl}
            onClose={() => {
              setShowPdfModal(false);
              setPdfUrl(null);
              setSelectedAction(null);
            }}
            title={t("NOC_SANCTION_LETTER")}
          >
            <ActionBar>
              <SubmitBar
                label={t("ESIGN")}
                onSubmit={
                  selectedAction?.action === "DRAWING_ESIGN" || Digit?.Utils?.obps?.isAppStatus(data?.applicationStatus, "DRAWING_ESIGN_PENDING")
                    ? printDrawingWithESign
                    : printCertificateWithESign
                }
                disabled={eSignLoading}
              />
            </ActionBar>
          </PdfPreviewModal>
        )}

        {showModal && !isLoadingg ? (
          <BPAActionModal
            t={t}
            action={selectedAction}
            tenantId={tenantId}
            state={stateId}
            id={id}
            applicationDetails={data}
            applicationData={data?.applicationData}
            closeModal={closeModal}
            submitAction={submitAction}
            actionData={workflowDetails?.data?.timeline}
            businessService={
              workflowDetails?.data?.applicationBusinessService
                ? workflowDetails?.data?.applicationBusinessService
                : data?.applicationData?.businessService
            }
            draftComment={draftComment}
            workflowDetails={workflowDetails}
            moduleCode={"BPA"}
            blockReason={blockReason?.BPA?.BlockReason}
          />
        ) : null}

        {!workflowDetails?.isLoading &&
          (workflowDetails?.data?.actionState?.nextActions?.length > 0 || workflowDetails?.data?.nextActions?.length > 0) && (
            <ActionBar>
              {displayMenu && (workflowDetails?.data?.actionState?.nextActions || workflowDetails?.data?.nextActions) ? (
                <Menu
                  localeKeyPrefix={`WF_EMPLOYEE_${(workflowDetails?.data?.applicationBusinessService
                    ? workflowDetails?.data?.applicationBusinessService
                    : data?.applicationData?.businessService
                  )?.toUpperCase()}`}
                  options={actions}
                  optionKey={"action"}
                  t={t}
                  onSelect={onActionSelect}
                  // style={MenuStyle}
                />
              ) : null}
              <SubmitBar ref={menuRef} label={t("WF_TAKE_ACTION")} disabled={isZoneMismatch} onSubmit={() => setDisplayMenu(!displayMenu)} />
            </ActionBar>
          )}

        {/* {
          data?.applicationData?.status === "FIELDINSPECTION_INPROGRESS" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_INSPECTOR")).length > 0 &&
          <Card>
            <div id="fieldInspection"></div>
            <SiteInspection siteImages={siteImages} setSiteImages={setSiteImages} geoLocations={geoLocations} customOpen={routeToImage}/>
          </Card>
        }

        {
          data?.applicationData?.status !== "FIELDINSPECTION_INPROGRESS" && siteImages?.documents?.length > 0 && <Card>
            <CardSectionHeader style={{ marginTop: "20px" }}>{t("BPA_FIELD_INSPECTION_DOCUMENTS")}</CardSectionHeader>
            <Table
              className="customTable table-border-style"
              t={t}
              data={documentData}
              columns={documentsColumnsSiteImage}
              getCellProps={() => ({ style: {} })}
              disableSort={false}
              autoSort={true}
              manualPagination={false}
              isPaginationRequired={false}
            />
            {geoLocations?.length > 0 &&
                <React.Fragment>
                <CardSectionHeader style={{ marginBottom: "16px", marginTop: "32px" }}>{t("SITE_INSPECTION_IMAGES_LOCATIONS")}</CardSectionHeader>
                <CustomLocationSearch position={geoLocations}/>
                </React.Fragment>
            }
          </Card>
        } */}

        {showImageModal && (
          <Modal headerBarEnd={<CloseBtn onClick={closeImageModal} />} hideSubmit={true}>
            {/* <img src={imageUrl} alt="Site Inspection" style={{ width: "100%", height: "100%" }} /> */}
            {imageUrl?.toLowerCase().endsWith(".pdf") ? (
              <a style={{ color: "blue" }} href={imageUrl} target="_blank" rel="noopener noreferrer">
                {t("CS_VIEW_DOCUMENT")}
              </a>
            ) : (
              <img src={imageUrl} alt="Preview" style={{ width: "100%", height: "100%", objectFit: "contain" }} />
            )}
          </Modal>
        )}

        {showZoneModal && <ZoneModal onClose={() => setShowZoneModal(false)} onSelect={handleZoneSubmit} currentZoneCode={currentZoneCode} />}

        {/* {data?.applicationData?.status === "INSPECTION_REPORT_PENDING" && (userInfo?.info?.roles.filter(role => role.code === "BPA_FIELD_REPORT_INSPECTOR")).length > 0 && !isLoading &&
        <FormComposer
          heading={t("")}
          isDisabled={!canSubmit}
          config={configs.map((config) => {
            return {
              ...config,
              body: config.body.filter((a) => {
                return !a.hideInEmployee;
              }),
              head: checkHead(config.head),
            };
          })}
          fieldStyle={{ marginRight: 0 }}
          submitInForm={false}
          defaultValues={defaultValues}
          onFormValueChange={onFormValueChange}
          breaklineStyle={{ border: "0px" }}
          className={"employeeCard-override"}
          cardClassName={"employeeCard-override"}
          onSubmit={() => {console.log("")}}
        />
        } */}
      </div>

      {getLoading && <LoaderNew />}

      {showToast && (
        <Toast
          error={showToast.error}
          warning={showToast.warning}
          label={t(showToast.label)}
          onClose={() => {
            setShowToast(null);
          }}
          isDleteBtn={true}
        />
      )}
    </Fragment>
  );
};

export default BpaApplicationDetail;
