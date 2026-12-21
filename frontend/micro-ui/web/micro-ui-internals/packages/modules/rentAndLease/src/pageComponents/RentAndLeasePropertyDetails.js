import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  TextInput,
  CardLabel,
  Dropdown,
  ActionBar,
  SubmitBar,
  CardLabelError,
  LabelFieldPair,
  CardSectionHeader,
  TextArea,
} from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { Controller, useForm } from "react-hook-form";
import { useDispatch, useSelector } from "react-redux";
import { useParams } from "react-router-dom";
import { UPDATE_RENTANDLEASE_NEW_APPLICATION_FORM } from "../redux/action/RentAndLeaseNewApplicationActions";
import RentANDLeaseDocuments from "../components/RentANDLeaseDocuments";

const RentAndLeasePropertyDetails = ({
  onGoBack,
  goNext,
  // currentStepData,
  validateStep,
  config,
}) => {
  const dispatch = useDispatch();
  const { id: applicationNumber } = useParams();
  const tenantId = window.localStorage.getItem("Employee.tenant-id");
  const [documentsData, setDocumentsData] = useState([]);
  const [getPropertyFiltered, setPropertyFiltered] = useState([]);
  const [error, setError] = useState(null);
  const { t } = useTranslation();

  const currentStepData = useSelector(function (state) {
    return state.rentAndLease?.RentAndLeaseNewApplicationFormReducer?.formData || {};
  });

  const isApprovedApplication = currentStepData?.CreatedResponse?.AllotmentDetails?.[0]?.status === "APPROVED";

  // 🔹 Dropdown options
  const propertyTypeOptions = [
    { name: t("ON_RENT"), code: "rent", i18nKey: "rent" },
    { name: t("ON_LEASE"), code: "lease", i18nKey: "lease" },
    { name: t("ON_DEED"), code: "deed", i18nKey: "deed" },
  ];

  const applicationTypeOptions = [
    { name: t("Legacy"), code: "Legacy" },
    { name: t("New"), code: "new" },
  ];

  const arrearTypeOptions = [
    { name: t("Yes"), code: "Yes" },
    { name: t("No"), code: "No" },
  ];

  const incrementPeriodMonthsValues = Array.from({ length: 60 }, (_, index) => ({
    name: index + 1,
    code: String(index + 1),
  }));

  const propertySpecificOptions = [
    { name: t("COMMERCIAL"), code: "Commercial", i18nKey: "Commercial" },
    { name: t("RESIDENTIAL"), code: "Residential", i18nKey: "Residential" },
  ];

  // 🔹 Location Type options
  const locationTypeOptions = [
    { name: t("PRIME"), code: "Prime", i18nKey: "Prime" },
    { name: t("NON_PRIME"), code: "Non-Prime", i18nKey: "Non-Prime" },
  ];

  const arrearReasonOptions = [
    { name: t("PREVIOUS DUES"), code: "PREVIOUS DUES" },
    { name: t("UNDER DISPUTE"), code: "UNDER DISPUTE" },
    { name: t("COURT CASE"), code: "COURT CASE" },
  ];

  const filters = {
    tenantId,
    searchType: "2",
    ...(applicationNumber && { applicationNumber }),
  };

  const { data, isLoading, isError } = Digit.Hooks.rentandlease.useRentAndLeaseProperties(filters);

  // const { data: rentANDLeaseArea = [], isLoading: RLAreaLoading } = Digit.Hooks.useCustomMDMS(tenantId, "rentAndLease", [{ name: "Area" }]);
  const { data: areaSearchResponse, isLoading: RLAreaLoading } = Digit.Hooks.rentandlease.useRentAndLeaseAreaSearch({
    tenantId,
    isActive: true,
    limit: 5000,
    offset: 0,
  });
  const areaOptions = useMemo(() => areaSearchResponse?.Areas || [], [areaSearchResponse]);
  const { data: rentANDLeaseTaxRates = [], isLoading: RLTaxRatesLoading } = Digit.Hooks.useCustomMDMS(tenantId, "rentAndLease", [
    { name: "TaxRates" },
  ]);

  const { data: rentANDLeaseProperty = [], isLoading: RLPropertyLoading } = Digit.Hooks.useCustomMDMS(tenantId, "rentAndLease", [
    { name: "RLProperty" },
  ]);

  const { data: dueDateRL = [], isLoading: DueDateLoading } = Digit.Hooks.useCustomMDMS(tenantId, "rl-services-masters", [{ name: "DueDate" }]);

  const { triggerLoader, triggerToast } = config?.currStepConfig[0];

  // 🔹 Form setup
  const {
    control,
    handleSubmit,
    setValue,
    watch,
    clearErrors,
    formState: { errors },
  } = useForm({
    defaultValues: {
      applicationType: { name: t("Legacy"), code: "Legacy" },
      // propertyId: "",
      propertyName: "",
      propertyType: "",
      propertySpecific: "",
      locationType: "",
      allotmentType: "",
      propertySizeOrArea: "",
      baseRent: "",
      securityDeposit: "",
      refundApplicableOnDiscontinuation: null,
      penaltyType: "",
      // latePayment: "",
      startDate: "",
      endDate: "",
      incrementApplicable: "",
      incrementPercentage: "",
      incrementCycle: "",
      selectedProperty: null,
      duration: "",
      gstAmount: "",
      rebateAmount: "",
      arrearGST: "",
      arrearPenalty: "",
      futurePenalty: "",
    },
  });

  const docUploadData = {
    Challan: {
      Documents: [
        {
          code: "arrearDoc",
          documentType: "ID_PROOF",
          required: watch("arrear") > 0 ? true : false,
          active: true,
          description: "ID proof of offender",
          maxSizeMB: 2,
          hasDropdown: true,
        },
      ],
    },
  };

  const selectedPropertyType = watch("propertyType");
  const selectedPropertySpecific = watch("propertySpecific");
  const selectedLocationType = watch("locationType");
  const isLegacyApplication = watch("applicationType")?.code === "Legacy";
  const hasArrears = watch("isArrear")?.code === "Yes";
  const hasNoArrears = watch("isArrear")?.code === "No";

  const [filteredProperties, setFilteredProperties] = useState([]);

  useEffect(() => {
    if (data?.property) {
      // Start with all properties from MDMS
      let properties = data?.property;

      setFilteredProperties(properties);
    }
  }, [data, selectedPropertyType, selectedPropertySpecific, selectedLocationType]);

  useEffect(() => {
    if (!isLegacyApplication || !hasArrears) {
      setValue("arrear", "");
      setValue("arrearGST", "");
      setValue("arrearPenalty", "");
      setValue("futurePenalty", "");

      setValue("lastBillingPeriod", "");
      clearErrors(["arrear", "lastBillingPeriod", "arrearGST", "arrearPenalty", "futurePenalty"]);
    }

    if (!isLegacyApplication || hasArrears) {
      setValue("lastPaidUpto", "");
      clearErrors("lastPaidUpto");
    }

    if (!isLegacyApplication) {
      setValue("isArrear", null);
      clearErrors("isArrear");
    }
  }, [isLegacyApplication, hasArrears, setValue, clearErrors]);

  const todayISO = new Date().toISOString().split("T")[0];
  const minStartDate = new Date();
  minStartDate.setMonth(minStartDate.getMonth() - 11);
  const minStartDateISO = minStartDate.toISOString().split("T")[0];

  const getErrorMessage = (fieldName) => {
    if (!errors[fieldName]) return null;
    return errors[fieldName]?.message || t("PTR_FIELD_REQUIRED");
  };

  const handlePropertySelect = (property) => {
    if (!property) return;

    const findPropertySpecific = propertySpecificOptions?.find((item) => item?.code == property?.propertyType);
    const findlocationTypeOptions = locationTypeOptions?.find((item) => item?.code == property?.locationType);

    setValue("propertySpecific", findPropertySpecific);
    setValue("locationType", findlocationTypeOptions);

    // List only the fields you want to prefill
    const fieldsToPrefill = ["propertyName", "baseRent", "refundApplicableOnDiscontinuation", "penaltyType"];
    setValue("securityDeposit", property?.securityDeposit);

    setValue("selectedProperty", property);
    fieldsToPrefill?.forEach((field) => {
      let value = property?.[field];

      if (field === "securityDeposit" && typeof value === "number") {
        value = value.toString();
      }

      setValue(field, value || null, {
        shouldValidate: true,
        shouldDirty: true,
      });
    });
  };

  const onSubmit = async (data) => {
    const applicationType = data?.applicationType?.code;

    if (applicationType === "Legacy" && data?.isArrear?.code === "Yes") {
      data["arrearDoc"] = documentsData?.[0]?.filestoreId;
    } else {
      delete data["arrearDoc"];
    }

    if (applicationType !== "Legacy" || data?.isArrear?.code !== "Yes") {
      delete data["arrear"];
      data["arrearGST"] = null;
      data["arrearPenalty"] = null;
      data["futurePenalty"] = null;

      delete data["lastBillingPeriod"];
    }

    if (applicationType !== "Legacy" || data?.isArrear?.code !== "No") {
      delete data["lastPaidUpto"];
    }

    if (validateStep) {
      const validationErrors = validateStep(data);
      if (Object.keys(validationErrors).length > 0) return;
    }

    triggerLoader(true);
    // Build one consistent object
    const propertyDetails = Object.keys(data).reduce((acc, key) => {
      acc[key] = data?.[key] ?? null; // ✅ optional chaining + null fallback
      return acc;
    }, {});

    propertyDetails["propertyId"] = propertyDetails?.selectedProperty?.propertyId;

    // Dispatch to Redux under one key
    dispatch(UPDATE_RENTANDLEASE_NEW_APPLICATION_FORM("propertyDetails", propertyDetails));
    triggerLoader(false);
    // return;

    goNext(propertyDetails);
  };

  useEffect(() => {
    if (currentStepData?.propertyDetails) {
      const rawAdditionalDetails = currentStepData?.CreatedResponse?.AllotmentDetails?.[0]?.additionalDetails;
      const additionalDetailsRes = Array.isArray(rawAdditionalDetails) ? rawAdditionalDetails[0] : rawAdditionalDetails;
      const findIncrementPeriodMonthsValues = incrementPeriodMonthsValues?.find((item) => item?.code == additionalDetailsRes?.incrementPeriodMonths);
      setValue("securityDeposit", currentStepData?.propertyDetails?.securityDeposit);
      setValue("incrementPercentage", additionalDetailsRes?.incrementPercentage);
      setValue("incrementPeriodMonths", findIncrementPeriodMonthsValues);
      const propertyDetails = currentStepData.propertyDetails;
      const checkBillingPeriod = additionalDetailsRes?.lastBillingPeriod || propertyDetails?.lastBillingPeriod;
      const checklastPaidUpto = additionalDetailsRes?.lastPaidUpto || propertyDetails?.lastPaidUpto;
      const checkRevisedDatePeriod = additionalDetailsRes?.lastRentRevisedDate || propertyDetails?.lastRentRevisedDate;
      const savedArrear = propertyDetails?.arrear !== undefined ? propertyDetails.arrear : additionalDetailsRes?.arrear;
      const arrearAmount = Number(savedArrear);
      const isArrearCode = Number.isFinite(arrearAmount) && arrearAmount !== 0 ? "Yes" : "No";
      const selectedIsArrear = arrearTypeOptions.find((option) => option.code === isArrearCode);
      const formatDateForInput = (value) => {
        if (!value) return "";
        if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}/.test(value)) return value.slice(0, 10);

        const date = new Date(value);
        return Number.isNaN(date.getTime()) ? "" : date.toISOString().split("T")[0];
      };

      Object.keys(propertyDetails)?.forEach((key) => {
        if (key === "securityDeposit" || key === "duration") return; // Skip this field
        setValue(key, propertyDetails[key], { shouldValidate: true });
      });

      // "area" (locality) is prefilled in a separate effect once the MDMS Area list has loaded.
      // const lastBillingPeriod = currentStepData?.CreatedResponse?.AllotmentDetails?.[0]?.additionalDetails?.lastBillingPeriod;

      setValue(
        "arrearGST",
        Object.prototype.hasOwnProperty.call(propertyDetails, "arrearGST") ? propertyDetails.arrearGST ?? "" : additionalDetailsRes?.arrearGST ?? ""
      );
      setValue(
        "arrearPenalty",
        Object.prototype.hasOwnProperty.call(propertyDetails, "arrearPenalty")
          ? propertyDetails.arrearPenalty ?? ""
          : additionalDetailsRes?.arrearPenalty ?? ""
      );
      setValue(
        "futurePenalty",
        Object.prototype.hasOwnProperty.call(propertyDetails, "futurePenalty")
          ? propertyDetails.futurePenalty ?? ""
          : additionalDetailsRes?.futurePenalty ?? ""
      );
      setValue("arrear", savedArrear ?? "");
      setValue("isArrear", selectedIsArrear, { shouldValidate: true });
      setValue("lastBillingPeriod", formatDateForInput(checkBillingPeriod));
      setValue("lastRentRevisedDate", formatDateForInput(checkRevisedDatePeriod));
      setValue("lastPaidUpto", formatDateForInput(checklastPaidUpto));

      // Normalize API strings, saved options, and older nested form values.
      let reasonCode = propertyDetails.arrearReason ?? additionalDetailsRes?.arrearReason;
      while (reasonCode && typeof reasonCode === "object") reasonCode = reasonCode.code;
      const selectedReason = arrearReasonOptions.find((option) => option.code === reasonCode) || null;
      setValue("arrearReason", selectedReason, { shouldValidate: true });

      // Restore documentsData for persistence
      if (propertyDetails.arrearDoc) {
        setDocumentsData([
          {
            documentType: "arrearDoc",
            filestoreId: propertyDetails.arrearDoc,
            documentUid: propertyDetails.arrearDoc,
          },
        ]);
      }
    }
  }, [currentStepData, setValue]);

  useEffect(() => {
    const start = watch("startDate");
    const end = watch("endDate");

    if (start && end) {
      const startDate = new Date(start);
      const endDate = new Date(end);

      // Calculate total months difference
      let months = (endDate.getFullYear() - startDate.getFullYear()) * 12;
      months += endDate.getMonth() - startDate.getMonth();

      // Adjust if end day is before start day
      if (endDate.getDate() < startDate.getDate()) {
        months -= 1;
      }

      // Convert to years + months
      const years = Math.floor(months / 12);
      const remainingMonths = months % 12;

      let durationText = "";
      if (years > 0) {
        durationText += `${years} ${years === 1 ? "year" : "years"}`;
      }
      if (remainingMonths > 0) {
        durationText += (durationText ? " " : "") + `${remainingMonths} ${remainingMonths === 1 ? "month" : "months"}`;
      }

      // If exactly 0 months (edge case), show "0 months"
      if (!durationText) {
        durationText = "0 months";
      }

      setValue("duration", durationText, { shouldValidate: true });
    } else {
      setValue("duration", "", { shouldValidate: false });
    }
  }, [watch("startDate"), watch("endDate")]);

  useEffect(() => {
    if (triggerLoader) {
      triggerLoader(isLoading);
    }
  }, [isLoading, triggerLoader]);

  useEffect(() => {
    if (isError && triggerToast) {
      triggerToast("ERROR_WHILE_FETCHING_PROPERTIES", true);
    }
  }, [isError, triggerToast]);

  const handleDocumentsSelect = (data) => {
    setDocumentsData(data);
  };

  const filterProperties = (checkProperty) => {
    const checkAllotment = watch("propertyType");

    // const filteredData = rentANDLeaseProperty?.rentAndLease?.RLProperty?.filter((item) => item.areaCode == checkProperty?.code);
    const filteredData = filteredProperties?.filter((item) => item.areaCode == checkProperty?.code);
    const filterSet = filteredData?.filter((item) => item?.allotmentType == checkAllotment?.code);

    setPropertyFiltered(filterSet);
  };

  // Prefill locality ("area") once the MDMS Area list is available, and build the
  // Building/Plot/Shop Name options for it once the properties list is available.
  // Refs ensure each runs only once so a user's later change isn't overwritten.
  const areaPrefilledRef = useRef(false);
  const propertyOptionsPrefilledRef = useRef(false);
  const [prefilledArea, setPrefilledArea] = useState(null);

  useEffect(() => {
    if (areaPrefilledRef.current) return;
    const areas = areaOptions;
    const pd = currentStepData?.propertyDetails;
    if (!areas?.length || !pd) return;

    const savedArea = pd.area;
    const code =
      pd.areaCode ||
      pd.selectedProperty?.areaCode ||
      (savedArea && typeof savedArea === "object" ? savedArea.code : savedArea);
    if (!code) return;

    const match = areas.find((item) => String(item?.code).toLowerCase() === String(code).toLowerCase());
    if (match) {
      setValue("area", match, { shouldValidate: true });
      setPrefilledArea(match);
    }
    areaPrefilledRef.current = true;
  }, [areaOptions, currentStepData, setValue]);

  useEffect(() => {
    if (propertyOptionsPrefilledRef.current || !prefilledArea || !filteredProperties?.length) return;
    filterProperties(prefilledArea);
    propertyOptionsPrefilledRef.current = true;
  }, [prefilledArea, filteredProperties]);

  const handleBillingPeriod = (val) => {
    const dueDateRLData = dueDateRL?.["rl-services-masters"]?.DueDate;

    const filteredRLData = dueDateRLData?.find((item) => item?.billingCycle == val?.feesPeriodCycle);

    const dueDay = Number(filteredRLData?.dueDay);

    const today = new Date();
    const currentDate = today.getDate();

    let billingDate;

    if (dueDay >= currentDate) {
      // Last day of previous month
      billingDate = new Date(today.getFullYear(), today.getMonth(), 0);
    } else {
      // Last day of current month
      billingDate = new Date(today.getFullYear(), today.getMonth() + 1, 0);
    }

    const formattedDate = `${billingDate.getFullYear()}-${String(billingDate.getMonth() + 1).padStart(2, "0")}-${String(
      billingDate.getDate()
    ).padStart(2, "0")}`;

    setValue("lastBillingPeriod", formattedDate);
  };

  useEffect(() => {
    const taxRates = rentANDLeaseTaxRates?.rentAndLease?.TaxRates;

    if (taxRates) {
      const cgst = taxRates.find((item) => item.taxType === "RL_CGST_FEE");
      const sgst = taxRates.find((item) => item.taxType === "RL_SGST_FEE");

      const totalGST = (cgst?.amount || 0) + (sgst?.amount || 0);
      setValue("gstAmount", totalGST);
    }
  }, [rentANDLeaseTaxRates?.rentAndLease?.TaxRates]);

  console.log("getPropertyFiltered",getPropertyFiltered)

  return (
    <form onSubmit={handleSubmit(onSubmit)}>
      <CardSectionHeader className="card-section-header">{t("ES_TITILE_PROPERTY_DETAILS")}</CardSectionHeader>
      {/* application Type */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("PT_COMMON_TABLE_COL_APP_TYPE")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <Controller
          control={control}
          name="applicationType"
          rules={{ required: t("RENT_LEASE_APPLICATION_TYPE_REQUIRED") }}
          render={(props) => (
            <Dropdown
              className="form-field"
              select={props.onChange}
              selected={props.value}
              option={applicationTypeOptions}
              defaultValues
              optionKey="name"
              t={t}
            />
          )}
        />
      </LabelFieldPair>
      {errors.applicationType && <CardLabelError className="ral-error-label">{getErrorMessage("applicationType")}</CardLabelError>}

      {isLegacyApplication && (
        <React.Fragment>
          <LabelFieldPair>
            <CardLabel className="card-label-smaller">
              {t("Is Arrear")} <span className="mandatory-asterisk">*</span>
            </CardLabel>
            <Controller
              control={control}
              name="isArrear"
              rules={{ required: t("RENT_LEASE_APPLICATION_TYPE_REQUIRED") }}
              render={(props) => (
                <Dropdown
                  className="form-field"
                  select={props.onChange}
                  selected={props.value}
                  option={arrearTypeOptions}
                  defaultValues
                  optionKey="name"
                  t={t}
                />
              )}
            />
          </LabelFieldPair>
          {errors.isArrear && <CardLabelError className="ral-error-label">{getErrorMessage("isArrear")}</CardLabelError>}
        </React.Fragment>
      )}

      {/* Allotment Type */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("Allotment Type")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <Controller
          control={control}
          name="propertyType"
          rules={{ required: t("Allotment Type is required") }}
          render={(props) => (
            <Dropdown className="form-field" select={props.onChange} selected={props.value} option={propertyTypeOptions} optionKey="name" t={t} />
          )}
        />
      </LabelFieldPair>
      {errors.propertyType && <CardLabelError className="ral-error-label">{getErrorMessage("propertyType")}</CardLabelError>}
      {/* Building/Plot/Shop Area */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("Building/Plot/Shop Locality")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <Controller
          control={control}
          name="area"
          rules={{ required: t("Building/Plot/Shop Locality is required") }}
          render={(props) => (
            <Dropdown
              className="form-field"
              // select={props.onChange}
              select={(selected) => {
                // ✅ set propertyName field
                props.onChange(selected);
                filterProperties(selected);
              }}
              selected={props.value}
              option={areaOptions}
              defaultValues
              optionKey="name"
              t={t}
            />
          )}
        />
      </LabelFieldPair>
      {errors.area && <CardLabelError className="ral-error-label">{getErrorMessage("area")}</CardLabelError>}
      {/* Building/Plot/Shop Name Dropdown */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("Building/Plot/Shop Name")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <Controller
          control={control}
          name="propertyName"
          rules={{ required: t("Building/Plot/Shop Name is required") }}
          render={({ value, onChange }) => (
            <Dropdown
              className="form-field"
              select={(selected) => {
                // ✅ set propertyName field
                onChange(selected.propertyName);
                // ✅ also set propertyId field
                handleBillingPeriod(selected);
                handlePropertySelect(selected); // ✅ prefill all other fields
              }}
              selected={filteredProperties.find((p) => p.propertyName === value)}
              option={getPropertyFiltered}
              optionKey="propertyName"
              t={t}
            />
          )}
        />
      </LabelFieldPair>
      {errors.propertyName && <CardLabelError className="ral-error-label">{getErrorMessage("propertyName")}</CardLabelError>}
      {/* Building/Plot/Shop Specific Dropdown */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("Building/Plot/Shop Specific")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <Controller
          control={control}
          name="propertySpecific"
          rules={{ required: t("Building/Plot/Shop Specific is required") }}
          render={(props) => (
            <Dropdown className="form-field" select={props.onChange} selected={props.value} option={propertySpecificOptions} optionKey="name" t={t} />
          )}
        />
      </LabelFieldPair>
      {errors.propertySpecific && <CardLabelError className="ral-error-label">{getErrorMessage("propertySpecific")}</CardLabelError>}

      {/* GST */}
      <div>
        <LabelFieldPair>
          <CardLabel>{t("GST")}</CardLabel>
          <div className="form-field">
            <Controller control={control} name="gstAmount" render={({ value }) => <TextInput type="text" value={value || ""} disabled={true} />} />
          </div>
        </LabelFieldPair>
      </div>

      {/* Rebate */}
      <div>
        <LabelFieldPair>
          <CardLabel>{t("Rebate")}</CardLabel>
          <div className="form-field">
            <Controller control={control} name="rebateAmount" render={({ value }) => <TextInput type="text" value={value || ""} disabled={true} />} />
          </div>
        </LabelFieldPair>
      </div>

      {/* Hidden field for selected property */}
      <Controller control={control} name="selectedProperty" render={() => null} />
      <div
        className={`ral-property-details__non-legacy${
          watch("applicationType")?.code === "Legacy" ? " ral-property-details__non-legacy--hidden" : ""
        }`}
      >
        <LabelFieldPair>
          <CardLabel>
            {t("RAL_START_DATE")} <span className="mandatory-asterisk">*</span>
          </CardLabel>
          <div className="form-field">
            <Controller
              control={control}
              name="startDate"
              rules={{
                required: watch("applicationType")?.code !== "Legacy" ? t("PTR_FIELD_REQUIRED") : false,
                validate: (value) => {
                  // Skip validation for Legacy
                  if (watch("applicationType")?.code === "Legacy") {
                    return true;
                  }

                  if (!value) return t("PTR_FIELD_REQUIRED");

                  const chosen = new Date(value);
                  const today = new Date(todayISO);

                  if (chosen > today) {
                    return t("RAL_START_DATE_CANNOT_BE_FUTURE");
                  }
                  return true;
                },
              }}
              render={({ value, onChange }) => (
                <TextInput
                  type="date"
                  max={todayISO}
                  value={value || ""}
                  onChange={(e) => {
                    const newStart = e.target.value;
                    onChange(newStart);

                    // ✅ Prefill End Date = Start Date + 11 months
                    if (newStart) {
                      const startDateObj = new Date(newStart);
                      const prefillEnd = new Date(startDateObj);
                      prefillEnd.setMonth(prefillEnd.getMonth() + 11);

                      // format YYYY-MM-DD
                      const prefillISO = prefillEnd.toISOString().split("T")[0];
                      setValue("endDate", prefillISO, { shouldValidate: true });
                    }
                  }}
                />
              )}
            />
          </div>
        </LabelFieldPair>
        {errors.startDate && <CardLabelError className="ral-error-label">{getErrorMessage("startDate")}</CardLabelError>}

        {/* End Date */}
        <LabelFieldPair>
          <CardLabel>{t("RAL_END_DATE")}</CardLabel>
          <div className="form-field">
            <Controller
              control={control}
              name="endDate"
              rules={{
                validate: (value) => {
                  if (!value) return true; // optional
                  const start = watch("startDate");
                  if (!start) return t("PTR_START_DATE_REQUIRED");

                  const startDate = new Date(start);
                  const endDate = new Date(value);

                  if (endDate <= startDate) return t("PTR_END_DATE_AFTER_START");

                  // ✅ Must be at least 11 months after Start Date
                  const minEnd = new Date(startDate);
                  minEnd.setMonth(minEnd.getMonth() + 11);
                  if (endDate < minEnd) return t("PTR_MIN_DURATION_11_MONTHS");

                  return true;
                },
              }}
              render={({ value, onChange }) => {
                const start = watch("startDate");
                let minEndISO = todayISO;
                if (start) {
                  const minEnd = new Date(start);
                  minEnd.setMonth(minEnd.getMonth() + 11);
                  minEndISO = minEnd.toISOString().split("T")[0];
                }

                return (
                  <TextInput
                    type="date"
                    min={minEndISO} // ✅ restrict selectable dates
                    value={value || ""}
                    onChange={(e) => onChange(e.target.value)}
                  />
                );
              }}
            />
          </div>
        </LabelFieldPair>
        {errors.endDate && <CardLabelError className="ral-error-label">{getErrorMessage("endDate")}</CardLabelError>}
      </div>
      <div
        className={`ral-property-details__non-legacy${
          watch("applicationType")?.code === "Legacy" ? " ral-property-details__non-legacy--hidden" : ""
        }`}
      >
        <LabelFieldPair>
          <CardLabel>{t("DURATION")}</CardLabel>
          <div className="form-field">
            <Controller control={control} name="duration" render={({ value }) => <TextInput type="text" value={value || ""} disabled={true} />} />
          </div>
        </LabelFieldPair>
      </div>
      {/* )} */}
      {/* Rent Amount */}
      <LabelFieldPair>
        <CardLabel>
          {t("RAL_RENT_AMOUNT")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <div className="form-field">
          <Controller
            control={control}
            name="baseRent"
            rules={{ required: t("PTR_FIELD_REQUIRED") }}
            render={({ value, onChange }) => <TextInput type="text" value={value || ""} onChange={(e) => onChange(e.target.value)} disable={true} />}
          />
        </div>
      </LabelFieldPair>
      {errors.baseRent && <CardLabelError className="ral-error-label">{getErrorMessage("baseRent")}</CardLabelError>}
      {/* Penalty Type */}
      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {t("PENALTY_TYPE")} <span className="mandatory-asterisk">*</span>
        </CardLabel>
        <div className="form-field">
          <Controller
            control={control}
            name="penaltyType"
            rules={{ required: t("PTR_FIELD_REQUIRED") }}
            render={({ value, onChange }) => (
              <TextInput type="text" value={value || ""} onChange={(e) => onChange(e.target.value)} t={t} disabled={true} />
            )}
          />
        </div>
      </LabelFieldPair>
      {errors.penaltyType && <CardLabelError>{getErrorMessage("penaltyType")}</CardLabelError>}

      <div
        className={`ral-property-details__non-legacy${
          watch("applicationType")?.code === "Legacy" ? " ral-property-details__non-legacy--hidden" : ""
        }`}
      >
        <LabelFieldPair>
          <CardLabel>
            {t("RAL_SECURITY_AMOUNT")} <span className="mandatory-asterisk">*</span>
          </CardLabel>
          <div className="form-field">
            <Controller
              control={control}
              name="securityDeposit"
              rules={{
                required: watch("applicationType")?.code !== "Legacy" ? t("PTR_FIELD_REQUIRED") : false,
              }}
              render={({ value, onChange }) => (
                <TextInput type="number" value={value || ""} onChange={(e) => onChange(e.target.value)} disable={true} />
              )}
            />
          </div>
        </LabelFieldPair>
        {errors.securityDeposit && <CardLabelError className="ral-error-label">{getErrorMessage("securityDeposit")}</CardLabelError>}
      </div>
      {/* )} */}
      <React.Fragment>
        <div className={hasArrears ? "ral-arrear-details" : "ral-arrear-details ral-arrear-details-hidden"}>
          <LabelFieldPair>
            <CardLabel>
              {t("Base Arrear")} <span className="mandatory-asterisk">*</span>
            </CardLabel>

            <div className="form-field">
              <div style={{ fontSize: "13px", color: "green", paddingBottom: "10px" }}>
                Please add Arrears including penalty until last billing period.
              </div>
              <Controller
                control={control}
                name="arrear"
                rules={{ required: hasArrears ? t("RENT_LEASE_ARREAR_REQUIRED") : false }}
                render={({ value, onChange, onBlur }) => (
                  <input
                    className="employee-card-input undefined focus-visible undefined"
                    type="number"
                    disabled={isApprovedApplication}
                    value={value || ""}
                    onChange={(e) => onChange(e.target.value)}
                    onWheel={(e) => e.currentTarget.blur()}
                    onBlur={(e) => {
                      onBlur(e);
                    }}
                  />
                )}
              />
            </div>
          </LabelFieldPair>
          {errors.arrear && <CardLabelError className="ral-error-label">{getErrorMessage("arrear")}</CardLabelError>}

          {/* arrearGST */}
          <LabelFieldPair>
            <CardLabel>
              {t("Arrear GST")} <span className="mandatory-asterisk">*</span>
            </CardLabel>

            <div className="form-field">
              <Controller
                control={control}
                name="arrearGST"
                rules={{ required: hasArrears ? t("Arrear GST is required") : false }}
                render={({ value, onChange, onBlur }) => (
                  <input
                    className="employee-card-input undefined focus-visible undefined"
                    type="number"
                    disabled={isApprovedApplication}
                    value={value ?? ""}
                    onChange={(e) => onChange(e.target.value)}
                    onWheel={(e) => e.currentTarget.blur()}
                    onBlur={(e) => {
                      onBlur(e);
                    }}
                  />
                )}
              />
            </div>
          </LabelFieldPair>
          {errors.arrearGST && <CardLabelError className="ral-error-label">{getErrorMessage("arrearGST")}</CardLabelError>}

          {/* arrearPenalty */}
          <LabelFieldPair>
            <CardLabel>
              {t("Arrear Penalty")} <span className="mandatory-asterisk">*</span>
            </CardLabel>

            <div className="form-field">
              <Controller
                control={control}
                name="arrearPenalty"
                rules={{ required: hasArrears ? t("Arrear Penalty is required") : false }}
                render={({ value, onChange, onBlur }) => (
                  <input
                    className="employee-card-input undefined focus-visible undefined"
                    type="number"
                    disabled={isApprovedApplication}
                    value={value ?? ""}
                    onChange={(e) => onChange(e.target.value)}
                    onWheel={(e) => e.currentTarget.blur()}
                    onBlur={(e) => {
                      onBlur(e);
                    }}
                  />
                )}
              />
            </div>
          </LabelFieldPair>
          {errors.arrearPenalty && <CardLabelError className="ral-error-label">{getErrorMessage("arrearPenalty")}</CardLabelError>}

          {/* futurePenalty */}
          <LabelFieldPair>
            <CardLabel>
              {t("Annual future penalty (%)")} <span className="mandatory-asterisk">*</span>
            </CardLabel>

            <div className="form-field">
              <Controller
                control={control}
                name="futurePenalty"
                rules={{ required: hasArrears ? t("Future Penalty is required") : false }}
                render={({ value, onChange, onBlur }) => (
                  <input
                    className="employee-card-input undefined focus-visible undefined"
                    type="number"
                    disabled={isApprovedApplication}
                    value={value ?? ""}
                    onChange={(e) => onChange(e.target.value)}
                    onWheel={(e) => e.currentTarget.blur()}
                    onBlur={(e) => {
                      onBlur(e);
                    }}
                  />
                )}
              />
            </div>
          </LabelFieldPair>
          {errors.futurePenalty && <CardLabelError className="ral-error-label">{getErrorMessage("futurePenalty")}</CardLabelError>}

          {/* Last Billing Month */}
          <LabelFieldPair>
            <CardLabel>
              {t("Last Billing Month")} {watch("arrear") > 0 && <span className="mandatory-asterisk">*</span>}
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="lastBillingPeriod"
                rules={{
                  validate: (value) => {
                    const arrear = watch("arrear");
                    if (hasArrears && arrear > 0 && !value) {
                      return t("RENT_LEASE_RAL_END_DATE_REQUIRED");
                    }
                    return true;
                  },
                }}
                render={({ value, onChange }) => {
                  return <TextInput type="date" value={value || ""} onChange={(e) => onChange(e.target.value)} disabled={true} />;
                }}
              />
            </div>
          </LabelFieldPair>
          {errors.lastBillingPeriod && <CardLabelError className="ral-error-label">{getErrorMessage("lastBillingPeriod")}</CardLabelError>}
        </div>

        <div className={hasNoArrears ? "ral-last-paid-upto" : "ral-last-paid-upto ral-last-paid-upto-hidden"}>
          <p className="ral-last-paid-upto-label">Select the last date upto which You have paid the rent</p>
          <LabelFieldPair>
            <CardLabel>
              {t("Last Paid Upto")} <span className="mandatory-asterisk">*</span>
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="lastPaidUpto"
                rules={{ required: hasNoArrears ? t("PTR_FIELD_REQUIRED") : false }}
                render={({ value, onChange }) => (
                  <TextInput type="date" max={todayISO} value={value || ""} onChange={(e) => onChange(e.target.value)} />
                )}
              />
            </div>
          </LabelFieldPair>
          {errors.lastPaidUpto && <CardLabelError className="ral-error-label">{getErrorMessage("lastPaidUpto")}</CardLabelError>}
        </div>

        {/* last Rent Revised Date */}
        <LabelFieldPair>
          <CardLabel>{t("Last Rent Revised Date")}</CardLabel>
          <div className="form-field">
            <Controller
              control={control}
              name="lastRentRevisedDate"
              render={({ value, onChange }) => {
                return <TextInput type="date" value={value || ""} onChange={(e) => onChange(e.target.value)} />;
              }}
            />
          </div>
        </LabelFieldPair>
        {errors.lastRentRevisedDate && <CardLabelError className="ral-error-label">{getErrorMessage("lastRentRevisedDate")}</CardLabelError>}

        {/* Increment Period Months */}
        <LabelFieldPair>
          <CardLabel className="card-label-smaller">{t("Increment Period Months")}</CardLabel>
          <Controller
            control={control}
            name="incrementPeriodMonths"
            render={(props) => (
              <Dropdown
                className="form-field"
                select={props.onChange}
                selected={props.value}
                option={incrementPeriodMonthsValues}
                defaultValues
                optionKey="name"
                t={t}
              />
            )}
          />
        </LabelFieldPair>
        {errors.incrementPeriodMonths && <CardLabelError className="ral-error-label">{getErrorMessage("incrementPeriodMonths")}</CardLabelError>}

        {/* increment Percentage */}
        <LabelFieldPair>
          <CardLabel>{t("Increment Percentage")}</CardLabel>

          <div className="form-field">
            <Controller
              control={control}
              name="incrementPercentage"
              render={({ value, onChange, onBlur }) => (
                <input
                  className="employee-card-input undefined focus-visible undefined"
                  type="number"
                  value={value || ""}
                  onChange={(e) => onChange(e.target.value)}
                  onWheel={(e) => e.currentTarget.blur()}
                  onBlur={(e) => {
                    onBlur(e);
                  }}
                />
              )}
            />
          </div>
        </LabelFieldPair>
        {errors.incrementPercentage && <CardLabelError className="ral-error-label">{getErrorMessage("incrementPercentage")}</CardLabelError>}

        {/* Areas reason */}
        <LabelFieldPair>
          <CardLabel className="card-label-smaller">
            {t("Reason")} {watch("arrear") > 0 && <span className="mandatory-asterisk">*</span>}
          </CardLabel>
          <Controller
            control={control}
            name="arrearReason"
            rules={{
              validate: (value) => {
                const arrear = watch("arrear");
                if (arrear > 0 && !value) {
                  return t("RENT_LEASE_REASON_REQUIRED");
                }
                return true;
              },
            }}
            render={(props) => (
              <Dropdown
                className="form-field"
                select={props.onChange}
                selected={props.value}
                option={arrearReasonOptions}
                defaultValues
                optionKey="name"
                t={t}
              />
            )}
          />

          {/* arrearReasonOptions/ */}
        </LabelFieldPair>
        {errors.arrearReason && <CardLabelError className="ral-error-label">{getErrorMessage("arrearReason")}</CardLabelError>}

        {/* Remarks */}
        <LabelFieldPair>
          <CardLabel className="card-label-smaller">
            {t("Remarks")} {watch("arrear") > 0 && <span className="mandatory-asterisk">*</span>}
          </CardLabel>
          <div className="form-field">
            <Controller
              control={control}
              name="remarks"
              rules={{
                validate: (value) => {
                  const arrear = watch("arrear");
                  if (arrear > 0 && !value?.trim()) {
                    return t("RENT_LEASE_REMARKS_REQUIRED");
                  }
                  return true;
                },
              }}
              render={({ value, onChange }) => <TextInput type="text" value={value || ""} onChange={(e) => onChange(e.target.value)} t={t} />}
            />
          </div>
        </LabelFieldPair>
        {errors.remarks && <CardLabelError className="ral-error-label">{getErrorMessage("remarks")}</CardLabelError>}

        <div>
          <RentANDLeaseDocuments
            t={t}
            config={{ key: "documents" }}
            onSelect={handleDocumentsSelect}
            userType="CITIZEN"
            formData={{ documents: { documents: documentsData } }}
            setError={setError}
            error={error}
            clearErrors={() => {}}
            formState={{}}
            data={docUploadData}
            isLoading={isLoading}
          />
        </div>
      </React.Fragment>

      {/* Action Bar */}
      <ActionBar>
        <SubmitBar label={t("Back")} className="ral-back-btn" onSubmit={onGoBack} />
        <SubmitBar label={t("Next")} submit="submit" />
      </ActionBar>
    </form>
  );
};

export default RentAndLeasePropertyDetails;
