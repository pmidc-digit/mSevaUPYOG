import React, { useState } from "react";
import { useDispatch, useSelector } from "react-redux";
import { Toast, ActionBar, SubmitBar } from "@mseva/digit-ui-react-components";
import { UPDATE_NOCNewApplication_FORM } from "../../redux/action/NOCNewApplicationActions";
import { useTranslation } from "react-i18next";
import { Controller, useForm, useFieldArray } from "react-hook-form";
import FireNOCApplicantDetails from "../FireNOCApplicantDetails";
const getRelationshipApiValue = (rel) => {
  if (!rel) return "";
  const code = (typeof rel === "object" ? rel.code : rel) || "";
  const upper = code.toUpperCase();
  if (upper === "FATHER" || upper === "COMMON_RELATION_FATHER") return "Father";
  if (upper === "HUSBAND" || upper === "COMMON_RELATION_HUSBAND") return "Husband";
  return typeof rel === "object" ? (rel.code || rel.i18nKey || "") : rel;
};

// Indian financial year runs April–March, e.g. "2026-27"
const getCurrentFinancialYear = () => {
  const now = new Date();
  const startYear = now.getMonth() >= 3 ? now.getFullYear() : now.getFullYear() - 1;
  return `${startYear}-${String((startYear + 1) % 100).padStart(2, "0")}`;
};

const NewNOCStepFormOne = ({ config, onGoNext, onBackClick }) => {
  const dispatch = useDispatch();
  const { t } = useTranslation();
  const [showToast, setShowToast] = useState(null);

  const currentStepData = useSelector((state) => state.noc.NOCNewApplicationFormReducer.formData);

  const saved = currentStepData?.applicationDetails || {};

  const {
    control,
    handleSubmit,
    setValue,
    formState: { errors },
    trigger,
    watch,
    reset,
    getValues,
  } = useForm({
    defaultValues: {
      applicantType: saved.applicantType || null,
      applicantSubtype: saved.applicantSubtype || null,
      owners: saved.owners || [
        {
          mobileNumber: "",
          name: "",
          gender: null,
          dateOfBirth: "",
          emailId: "",
          fatherOrHusbandName: "",
          relationship: null,
          panNo: "",
          address: "",
        },
      ],
    },
  });

  let tenantId;
  if (window.location.href.includes("citizen")) tenantId = window.localStorage.getItem("CITIZEN.CITY");
  else tenantId = window.localStorage.getItem("Employee.tenant-id");

  const stateId = Digit.ULBService.getStateId();
  const { data: fireStationData } = Digit.Hooks.useCustomMDMS(stateId, "firenoc", [{ name: "FireStations" }], {
    select: (d) => d?.firenoc?.FireStations?.filter((s) => s.active) || [],
  });

  /* ─── Validation ─── */
  function checkValidation(data) {
    const applicantSubtype = data?.applicantSubtype?.code || "";
    const owners = data?.owners != null ? data.owners : [];

    if (applicantSubtype.includes("MULTIPLEOWNERS") && owners.length < 2) {
      setShowToast({ key: "true", error: true, message: t("NOC_ERROR_ADD_ALL_OWNER_DETAILS") || "Please add all the owner details" });
      setTimeout(() => setShowToast(null), 3000);
      return false;
    }

    const uniqueMobiles = new Set(owners.map((o) => o.mobileNumber));
    if (uniqueMobiles.size !== owners.length) {
      setShowToast({ key: "true", error: true, message: t("DUPLICATE_OWNER_FOUND_LABEL") });
      setTimeout(() => setShowToast(null), 3000);
      return false;
    }
    return true;
  }

  const onSubmit = (data) => {
    if (!checkValidation(data)) return;

    dispatch(UPDATE_NOCNewApplication_FORM(config.key, data));

    const fireNOC = currentStepData?.apiData?.FireNOCs?.[0];
    const applicationStatus = fireNOC?.applicationStatus || fireNOC?.fireNOCDetails?.status || fireNOC?.status || "";
    const isSentBack = ["CITIZENACTIONREQUIRED", "SENDBACKTOCITIZEN", "CITIZEN_ACTION_REQUIRED"].includes(applicationStatus) || window.location.href.includes("/edit-application/");
    const isDraft = (fireNOC?.fireNOCDetails?.status === "INITIATED" || fireNOC?.status === "INITIATED") && fireNOC?.fireNOCDetails?.applicationNumber;

    if (isDraft || isSentBack) {
      onGoNext();
    } else {
      callCreateAPI({ ...currentStepData, [config.key]: data });
    }
  };

  /* ─── Create API ─── */
  const callCreateAPI = async (formData) => {
    const appDetails = formData?.applicationDetails || {};
    const site = formData?.siteDetails || {};
    const noc = formData?.nocDetails || {};
    const isIndividual = appDetails.applicantType?.code === "INDIVIDUAL";

    /* ── resolve firestationId from selected city ── */
    const cityCode = site.cityName?.code || "";
    const matchedStation = fireStationData?.find(
      (s) => s.baseTenantId === cityCode || (Array.isArray(s.ulb) && s.ulb.some((u) => u.code === cityCode))
    );
    const resolvedFirestationId = site.fireStationId || matchedStation?.code || "";

    const selectedStationCode = site?.fireStationId || resolvedFirestationId;
    const selectedStationObj = fireStationData?.find(
      (s) => s.code === selectedStationCode || s.id === selectedStationCode
    );
    const applicationTenantId = selectedStationObj?.tenantId || selectedStationObj?.baseTenantId || tenantId;


    /* ── ownerShipType mapping ── */
    const ownerShipType = appDetails.applicantSubtype?.code || "INDIVIDUAL.SINGLEOWNER";
    const majorType = ownerShipType.split(".")[0];

    /* ── buildings ── */
    const buildings = (site.buildings != null ? site.buildings : []).map((b) => {
      const floors = Number(b.noOfFloors?.code || b.noOfFloors || 0);
      const basements = Number(b.noOfBasements?.code || b.noOfBasements || 0);
      const height = Number(b.heightOfBuilding || 0);
      const builtUpArea = Number(b.groundFloorBuiltupArea || 0);
      return {
        name: b.buildingName || "",
        usageType: b.buildingUsageType?.code || b.buildingUsageType || "",
        usageSubType: b.buildingUsageSubType?.code || b.buildingUsageSubType || "",
        uomsMap: {
          HEIGHT_OF_BUILDING: height,
          NO_OF_FLOORS: floors,
          NO_OF_BASEMENTS: basements,
          BUILTUP_AREA: builtUpArea,
        },
        landArea: Number(b.landArea || 0),
        totalCoveredArea: Number(b.totalCoveredArea || 0),
        parkingArea: Number(b.parkingArea || 0),
        rightSurrounding: b.rightSurrounding || "",
        leftSurrounding: b.leftSurrounding || "",
        frontSurrounding: b.frontSurrounding || "",
        backSurrounding: b.backSurrounding || "",
        uoms: [
          { code: "HEIGHT_OF_BUILDING", value: height, isActiveUom: true, active: true },
          { code: "NO_OF_FLOORS", value: floors, isActiveUom: false, active: true },
          { code: "NO_OF_BASEMENTS", value: basements, isActiveUom: false, active: true },
          { code: "BUILTUP_AREA", value: builtUpArea, isActiveUom: false, active: true },
        ],
        usageTypeMajor: b.buildingUsageType?.code || b.buildingUsageType || "",
        applicationDocuments: [],
      };
    });

    /* ── owners ── */
    const owners = (appDetails.owners != null ? appDetails.owners : []).map((item) => {
      if (isIndividual) {
        return {
          mobileNumber: item.mobileNumber || "",
          name: item.name || "",
          dob: Digit.Utils.pt.convertDateToEpoch(item.dateOfBirth || ""),
          gender: item.gender?.code || "",
          relationship: getRelationshipApiValue(item.relationship),
          fatherOrHusbandName: item.fatherOrHusbandName || "",
          correspondenceAddress: item.address || "",
          emailId: item.emailId || "",
          pan: item.panNo || item.pan || "",
        };
      }
      return {
        mobileNumber: item.mobileNumber || "",
        name: item.authorizedPersonName || "",
        gender: item.gender?.code || "",
        emailId: item.emailId || "",
        correspondenceAddress: item.officialAddress || "",
        institutionName: item.institutionName || "",
        officialTelNo: item.officialTelNo || "",
        designation: item.designation || "",
        fatherOrHusbandName: item.fatherOrHusbandName || "",
        relationship: getRelationshipApiValue(item.relationship),
      };
    });

    /* ── propertyDetails.address ── */
    const address = {
      areaType: (site.areaType?.code || site.areaType?.name || "").toUpperCase(),
      city: site.cityName?.code || site.cityName || tenantId,
      subDistrict: site.districtName?.code || site.districtName?.name || site.districtName || "",
      addressLine2: (site.areaType?.code === "RURAL" || site.areaType?.code === "Rural") ? (site.villageName || "") : (site.mohalla?.name || site.mohalla || ""),
      doorNo: site.plotSurveyNo || "",
      street: site.streetName || "",
      landmark: site.landmarkName || "",
      pincode: site.pincode || "",
      locality: site.mohalla ? { code: site.mohalla.code || site.mohalla } : { code: "UNKNOWN" },
      latitude: site.geoLocation?.latitude ? Number(site.geoLocation.latitude) : 0,
      longitude: site.geoLocation?.longitude ? Number(site.geoLocation.longitude) : 0,
    };

    const payload = {
      FireNOCs: [
        {
          fireNOCDetails: {
            noOfBuildings: site.noOfBuildings || "SINGLE",
            fireNOCType: noc.fireNOCType?.code || "NEW",
            provisionalNocNumber: noc.provisionalNocNumber || "",
            oldFireNocNumber: noc.oldFireNocNumber || "",
            propertyDetails: {
              address,
              propertyId: site.propertyId || "",
            },
            firestationId: resolvedFirestationId,
            buildings,
            applicantDetails: {
              ownerShipMajorType: majorType,
              ownerShipType,
              owners,
              additionalDetail: {
                ownerAuditionalDetail: { documents: [] },
              },
            },
            action: "INITIATE",
            additionalDetail: {
              documents: [],
            },
            channel: window.location.href.includes("employee") ? "COUNTER" : "CITIZEN",
            financialYear: getCurrentFinancialYear(),
            tenantId: applicationTenantId,
          },
          tenantId: applicationTenantId,
          isLegacy: false,
          ...(noc.fireNOCType?.code === "NEW" && noc.provisionalNocNumber ? {
            provisionFireNOCNumber: noc.provisionalNocNumber,
            fireNOCNumber: noc.provisionalNocNumber
          } : {}),
        },
      ],
    };

    try {
      const response = await Digit.FIRENOCService.create({ tenantId: applicationTenantId, details: payload });
      if (response?.ResponseInfo?.status === "successful" && !response?.Errors?.length) {
        dispatch(UPDATE_NOCNewApplication_FORM("apiData", response));
        onGoNext();
      } else {
        const errMsg = response?.Errors?.[0]?.message || "COMMON_SOMETHING_WENT_WRONG_LABEL";
        setShowToast({ key: "true", error: true, message: errMsg });
      }
    } catch (err) {
      const errMsg = err?.Errors?.[0]?.message || err?.message || "COMMON_SOME_ERROR_OCCURRED_LABEL";
      setShowToast({ key: "true", error: true, message: errMsg });
    }
  };

  /* ─── Back ─── */
  const handleBack = () => {
    dispatch(UPDATE_NOCNewApplication_FORM(config.key, getValues()));
    onBackClick();
  };

  const closeToast = () => setShowToast(null);

  const commonProps = { Controller, control, setValue, errors, trigger, reset, useFieldArray, watch, getValues, config };

  return (
    <React.Fragment>
      <form onSubmit={handleSubmit(onSubmit)}>
        <FireNOCApplicantDetails t={t} currentStepData={currentStepData} {...commonProps} />
        <ActionBar>
          <SubmitBar className="submit-bar-back" label="Back" onSubmit={handleBack} />
          <SubmitBar label="Next" submit="submit" />
        </ActionBar>
      </form>
      {showToast && <Toast error={showToast?.error} label={t(showToast?.message)} isDleteBtn={true} onClose={closeToast} />}
    </React.Fragment>
  );
};

export default NewNOCStepFormOne;
