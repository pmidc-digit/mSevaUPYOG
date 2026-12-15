import React, { useEffect, useState } from "react";
import {
  TextInput,
  CardLabel,
  Dropdown,
  ActionBar,
  SubmitBar,
  LabelFieldPair,
  Toast,
  RadioButtons,
  Modal,
  StatusTable,
  Table,
  MobileNumber,
} from "@mseva/digit-ui-react-components";
import { Controller, useForm } from "react-hook-form";
import { useHistory } from "react-router-dom";
import { Loader } from "../components/Loader";
import PropertyDetailsCard from "../components/PropertyDetailsCard";
import { getPropertyPlotSize, resolveGCBillingAmount } from "../utils";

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

const CHBCitizenSecond = ({ onGoBack, goNext, currentStepData, t }) => {
  const history = useHistory();
  const tenantId = window.location.href.includes("employee") ? Digit.ULBService.getCurrentPermanentCity() : localStorage.getItem("CITIZEN.CITY");
  const [getPropertyId, setPropertyId] = useState(null);
  const [selectedProperty, setSelectedProperty] = useState(null);
  const [searchBy, setSearchBy] = useState({ code: "PROPERTY_ID", name: "Property ID" });
  const [mobileSearchInput, setMobileSearchInput] = useState("");
  const [searchResults, setSearchResults] = useState([]);
  const [showPropertyModal, setShowPropertyModal] = useState(false);
  const [noPropertyFound, setNoPropertyFound] = useState(false);
  const [loader, setLoader] = useState(false);
  const [showToast, setShowToast] = useState(false);
  const [error, setError] = useState("");
  const [getPUnits, setPUnits] = useState([]);
  const [getActiveStatus, setActiveStatus] = useState(false);
  const [billingConfigError, setBillingConfigError] = useState("");
  const [isRented, setIsRented] = useState(false);

  const { data: GCData = [], isLoading: GCLoading } = Digit.Hooks.useCustomMDMS(tenantId, "gc-services-calculation", [{ name: "PropertyUsageType" }]);
  const { data: WasteType = [], isLoading: WasteTypeLoading } = Digit.Hooks.useCustomMDMS(tenantId, "gc-services-masters", [{ name: "TypeOfWaste" }]);
  const { data: FreqType = [], isLoading: FreqTypeLoading } = Digit.Hooks.useCustomMDMS(tenantId, "gc-services-masters", [
    { name: "GarbageCollectionFrequency" },
  ]);

  // const { data: connectionCategory = [], isLoading: connectionCategoryLoading } = Digit.Hooks.useCustomMDMS(tenantId, "gc-services-masters", [
  //   { name: "connectionCategory" },
  // ]);

  const { data: amountData = [], isLoading: amountDataLoading } = Digit.Hooks.useCustomMDMS(tenantId, "gc-services-calculation", [
    { name: "GCBillingSlab" },
    { name: "CalculationAttribute" },
  ]);

  const {
    control,
    handleSubmit,
    setValue,
    formState: { errors },
    watch,
  } = useForm({
    defaultValues: {
      shouldUnregister: false,
      halls: [{ startDate: "", endDate: "", startTime: "", endTime: "" }], // predefine index 0
    },
  });

  // Plot size and property type are not form fields; they come from the selected property
  // (or from the saved application when editing).
  const getAutoPropertyValues = () => {
    const backStepData = currentStepData?.venueDetails || currentStepData?.apiResponseData;
    const usageCategory = selectedProperty?.usageCategory || backStepData?.propertyType;
    const pTypeOptions = GCData?.["gc-services-calculation"]?.PropertyUsageType || [];
    const pType = pTypeOptions.find((item) => item?.name === usageCategory || item?.code === usageCategory);
    return {
      propertyType: pType?.name || backStepData?.propertyType,
      plotSize: getPropertyPlotSize(selectedProperty) ?? backStepData?.plotSize,
    };
  };

  const onSubmit = async (data) => {
    let resolvedAmount = data?.defAmount;
    const isAmountEmpty = resolvedAmount === "" || resolvedAmount === null || resolvedAmount === undefined;
    if (billingConfigError || isAmountEmpty) {
      const resolution = resolveGCBillingAmount({
        billingSlabs: amountData?.["gc-services-calculation"]?.GCBillingSlab,
        calculationAttributes: amountData?.["gc-services-calculation"]?.CalculationAttribute,
        billingCycle: data?.frequency?.name,
        buildingType: data?.unitId?.usageCategory,
        plotSize: getPropertyPlotSize(selectedProperty),
      });
      if (
        billingConfigError ||
        resolution.error ||
        resolution.amount === "" ||
        resolution.amount === null ||
        resolution.amount === undefined
      ) {
        const msg = billingConfigError || resolution.error || "Billing configuration is missing in MDMS data. Cannot proceed.";
        setBillingConfigError(msg);
        setError(msg);
        setShowToast(true);
        return;
      }
      resolvedAmount = resolution.amount;
      setValue("defAmount", resolvedAmount);
    }

    const autoValues = getAutoPropertyValues();
    if (currentStepData?.venueDetails?.applicationNo || currentStepData?.apiResponseData?.applicationNo) {
      const ownerData = currentStepData?.ownerDetails;
      const updatedDatacheck = currentStepData?.venueDetails || currentStepData?.apiResponseData;
      const payload = {
        GarbageConnection: {
          ...updatedDatacheck,
          tenantId: tenantId,
          propertyId: data?.propertyId || selectedProperty?.propertyId,
          frequency: data?.frequency?.name,
          typeOfWaste: data?.typeOfWaste?.name,
          propertyType: autoValues.propertyType,
          plotSize: autoValues.plotSize,
          location: data?.location,
          connectionCategory: "Permanent",
          unitId: data?.unitId?.id || updatedDatacheck?.unitId,
          // connectionCategory: data?.connectionCategory?.name,
          connectionHolders: [
            {
              name: ownerData?.name,
              mobileNumber: ownerData?.mobileNumber,
              permanentAddress: ownerData?.address,
              emailId: ownerData?.emailId,
              type: "CITIZEN",
            },
          ],
          processInstance: {
            ...currentStepData?.venueDetails?.processInstance,
            action: "DRAFT",
          },
          additionalDetails: {
            connectionCategory: "Permanent",
            // connectionCategory: data?.connectionCategory?.name,
            locality: selectedProperty?.address?.locality?.code,
            floorNo: data?.floorNo?.floorNo,
            defAmount: resolvedAmount,
            isRented: isRented,
          },
        },
      };
      // return;
      // goNext(data);
      setLoader(true);
      try {
        const response = await Digit.GCService.update(payload);
        setLoader(false);
        goNext(response?.GarbageConnection?.[0]);
      } catch (error) {
        setLoader(false);
        setShowToast(true);
        setError(error.response.data?.Errors?.[0]?.message);
      }
    } else {
      setLoader(true);
      const ownerData = currentStepData?.ownerDetails;

      const payload = {
        GarbageConnection: {
          tenantId: tenantId,
          propertyId: data?.propertyId || selectedProperty?.propertyId,
          frequency: data?.frequency?.name,
          typeOfWaste: data?.typeOfWaste?.name,
          propertyType: autoValues.propertyType,
          connectionType: "Non Metered",
          plotSize: autoValues.plotSize,
          location: data?.location,
          applicationType: "NEW_GARBAGE_CONNECTION",
          connectionCategory: "Permanent",
          unitId: data?.unitId?.id,
          connectionHolders: [
            {
              name: ownerData?.name,
              mobileNumber: ownerData?.mobileNumber,
              permanentAddress: ownerData?.address,
              emailId: ownerData?.emailId,
              type: "CITIZEN",
            },
          ],
          processInstance: {
            businessService: "NewGC",
            action: "INITIATE",
            moduleName: "gc-services",
          },
          additionalDetails: {
            connectionCategory: "Permanent",
            locality: selectedProperty?.address?.locality?.code,
            floorNo: data?.floorNo?.floorNo,
            defAmount: resolvedAmount,
            isRented: isRented,
          },
        },
      };
      try {
        const response = await Digit.GCService.create(payload);
        setLoader(false);
        goNext(response?.GarbageConnection?.[0]);
      } catch (error) {
        setLoader(false);
        setShowToast(true);
        setError(error.response.data?.Errors?.[0]?.message);
      }
    }
    // GCService
  };

  const { isLoading, data: propertyDetailsFetch } = Digit.Hooks.pt.usePropertySearch(
    { filters: { propertyIds: getPropertyId }, tenantId: tenantId },
    {
      filters: { propertyIds: getPropertyId },
      tenantId: tenantId,
      enabled: getPropertyId ? true : false,
      privacy: Digit.Utils.getPrivacyObject(),
    }
  );

  const checkConnection = async (propertyId, unitId) => {
    setLoader(true);
    const filters = { propertyId: propertyId, unitId: unitId, tenantId };
    try {
      const responseData = await Digit.GCService.validateConnection({ tenantId, filters });
      setLoader(false);
      if (responseData?.canCreateConnection) {
        setActiveStatus(false);
      } else {
        setShowToast(true);
        setError(responseData?.message);
        // A connection can't be created for this unit: clear the connection details so the user starts again
        setValue("frequency", null);
        setValue("typeOfWaste", null);
        setValue("floorNo", null);
        setValue("unitId", null);
        setValue("defAmount", "");
        setBillingConfigError("");
      }
    } catch (error) {
      setLoader(false);
      setActiveStatus(true);
      setShowToast(true);
      setError(error.response.data?.Errors?.[0]?.message);
    }
  };

  const selectedFloorUnits = React.useMemo(() => {
    if (!watch("floorNo")) return [];

    return getPUnits.filter((unit) => unit.floorNo === watch("floorNo")?.floorNo);
  }, [watch("floorNo"), getPUnits]);

  const uniqueUsageCategories = React.useMemo(() => {
    if (!selectedFloorUnits?.length) return [];

    const map = new Map();

    selectedFloorUnits.forEach((unit) => {
      if (!map.has(unit.usageCategory)) {
        map.set(unit.usageCategory, unit);
      }
    });

    return Array.from(map.values());
  }, [selectedFloorUnits]);

  const uniqueFloors = React.useMemo(() => {
    if (!getPUnits?.length) return [];

    const map = new Map();

    getPUnits.forEach((item) => {
      if (!map.has(item.floorNo)) {
        map.set(item.floorNo, item);
      }
    });

    return Array.from(map.values()).sort((a, b) => a.floorNo - b.floorNo);
  }, [getPUnits]);

  // PT-1012-2006092
  useEffect(() => {
    if (propertyDetailsFetch?.Properties?.[0]) {
      setSelectedProperty(propertyDetailsFetch.Properties[0]);
      setNoPropertyFound(false);
    }
  }, [propertyDetailsFetch]);

  useEffect(() => {
    if (selectedProperty) {
      setPUnits(selectedProperty?.units || []);
      const backStepData = currentStepData?.venueDetails || currentStepData?.apiResponseData;
      const isSameSavedProperty = !backStepData?.propertyId || backStepData?.propertyId === selectedProperty?.propertyId;

      const location =
        selectedProperty?.owners?.[0]?.permanentAddress ||
        (isSameSavedProperty ? backStepData?.location : "") ||
        selectedProperty?.address?.locality?.name;

      if (selectedProperty?.propertyId) setValue("propertyId", selectedProperty.propertyId);
      else if (backStepData?.propertyId) setValue("propertyId", backStepData?.propertyId);
      setValue("location", location);

      if (!isSameSavedProperty) {
        setValue("frequency", null);
        setValue("typeOfWaste", null);
        setValue("unitId", null);
        setValue("defAmount", "");
        setValue("floorNo", null);
        setValue("termsAccepted", false);
        setIsRented(false);
        setBillingConfigError("");
        return;
      }

      const freqTypeOptions = FreqType?.["gc-services-masters"]?.GarbageCollectionFrequency || [];
      const wasteTypeOptions = WasteType?.["gc-services-masters"]?.TypeOfWaste || [];
      const frequency = backStepData?.frequency;
      const typeOfWaste = backStepData?.typeOfWaste;
      const freType = freqTypeOptions?.find((item) => item.name == frequency);
      const wasteType = wasteTypeOptions?.find((item) => item.name == typeOfWaste);
      const units = selectedProperty?.units || [];
      const checkUnitid = units?.find((item) => item?.id == backStepData?.unitId);
      const floorsMap = new Map();
      units.forEach((item) => {
        if (!floorsMap.has(item.floorNo)) floorsMap.set(item.floorNo, item);
      });
      const floors = Array.from(floorsMap.values()).sort((a, b) => a.floorNo - b.floorNo);
      const getFloors = floors?.find((item) => item?.floorNo == backStepData?.additionalDetails?.floorNo);
      setValue("frequency", freType || null);
      setValue("typeOfWaste", wasteType || null);
      setValue("unitId", checkUnitid || null);
      setValue("defAmount", backStepData?.additionalDetails?.defAmount ?? "");
      setValue("floorNo", getFloors || null);
      setValue("termsAccepted", backStepData?.additionalDetails?.isRented);
      setIsRented(Boolean(backStepData?.additionalDetails?.isRented));
    }
  }, [selectedProperty, GCData, FreqType, WasteType, setValue, currentStepData]);

  const translateOr = (key, fallback) => (t(key) !== key ? t(key) : fallback);

  // Plot size and property type are auto-filled and locked, so the property must provide them.
  // Returns an error message, or null when the property can be used.
  const getPropertyError = (property) => {
    if (!Array.isArray(property.units) || property.units.length === 0) {
      return translateOr("GC_PROPERTY_HAS_NO_UNITS", "This property does not have any unit");
    }
    if (getPropertyPlotSize(property) === null) {
      return translateOr("GC_PROPERTY_HAS_NO_LAND_AREA", "This property does not have land area (plot size)");
    }
    const usageCategory = property.usageCategory;
    const pTypeOptions = GCData?.["gc-services-calculation"]?.PropertyUsageType || [];
    const hasMatchingType = pTypeOptions.some((item) => item?.name === usageCategory || item?.code === usageCategory);
    if (!usageCategory || (pTypeOptions.length > 0 && !hasMatchingType)) {
      return translateOr("GC_PROPERTY_HAS_NO_PROPERTY_TYPE", "This property does not have a valid property type");
    }
    return null;
  };

  // Returns true when the property was applied
  const applySelectedProperty = (property) => {
    if (!property) return false;
    const propertyError = getPropertyError(property);
    if (propertyError) {
      setShowToast(true);
      setError(propertyError);
      return false;
    }
    setNoPropertyFound(false);
    setBillingConfigError("");
    setSelectedProperty(property);
    setValue("propertyId", property.propertyId || "");
    return true;
  };

  const searchProperty = async () => {
    const isMobileMode = searchBy?.code === "MOBILE_NUMBER";
    const query = isMobileMode ? String(mobileSearchInput || "").trim() : String(watch("propertyId") || "").trim();

    if (!query) {
      setShowToast(true);
      setError(
        isMobileMode
          ? t("CORE_COMMON_APPLICANT_MOBILE_NUMBER_INVALID") || "Enter a valid 10-digit mobile number"
          : t("NDC_MESSAGE_PROPERTY_ID") || "Enter Property ID"
      );
      return;
    }

    if (isMobileMode && !/^[6-9]\d{9}$/.test(query)) {
      setShowToast(true);
      setError(t("CORE_COMMON_APPLICANT_MOBILE_NUMBER_INVALID") || "Enter a valid 10-digit mobile number");
      return;
    }

    setLoader(true);
    setNoPropertyFound(false);
    try {
      const fetchedData = await Digit.PTService.search({
        tenantId,
        filters: isMobileMode ? { mobileNumber: query } : { propertyIds: query },
      });
      // Vacant land can't have a garbage connection, so leave those properties out
      const properties = (fetchedData?.Properties || []).filter(
        (property) => String(property?.propertyType || "").toUpperCase() !== "VACANT"
      );
      setLoader(false);

      if (properties.length === 0) {
        setSelectedProperty(null);
        setSearchResults([]);
        setShowPropertyModal(false);
        setNoPropertyFound(true);
      } else if (properties.length === 1) {
        setSearchResults([]);
        setShowPropertyModal(false);
        applySelectedProperty(properties[0]);
      } else {
        setSearchResults(properties);
        setShowPropertyModal(true);
      }
    } catch (err) {
      setLoader(false);
      setSelectedProperty(null);
      setSearchResults([]);
      setShowPropertyModal(false);
      setNoPropertyFound(true);
    }
  };

  useEffect(() => {
    if (currentStepData?.apiResponseData || currentStepData?.venueDetails) {
      const savedData = currentStepData?.venueDetails || currentStepData?.apiResponseData;
      if (savedData?.propertyId) {
        setValue("propertyId", savedData.propertyId);
        setPropertyId(savedData.propertyId);
      }
    }
  }, [currentStepData]);

  const closeToast = () => {
    setShowToast(false);
    setError("");
  };

  const handleReset = () => {
    setValue("location", "");
    setValue("frequency", null);
    setValue("typeOfWaste", null);
    setValue("floorNo", null);
    setValue("unitId", null);
    setValue("defAmount", "");
    setPUnits([]);
    setSelectedProperty(null);
    setSearchResults([]);
    setNoPropertyFound(false);
    setBillingConfigError("");
    setPropertyId(null); // prevent auto fetch
  };

  const filterAmountData = (propertyType, frequencyOverride) => {
    if (amountDataLoading) return;
    const freq = frequencyOverride ?? watch("frequency")?.name;
    const billingSlabs = amountData?.["gc-services-calculation"]?.GCBillingSlab;
    const calculationAttributes = amountData?.["gc-services-calculation"]?.CalculationAttribute;
    const { amount, error: billingError } = resolveGCBillingAmount({
      billingSlabs,
      calculationAttributes,
      billingCycle: freq,
      buildingType: propertyType?.usageCategory,
      plotSize: getPropertyPlotSize(selectedProperty),
    });

    setValue("defAmount", amount);
    if (billingError) {
      setBillingConfigError(billingError);
      setError(billingError);
      setShowToast(true);
    } else {
      setBillingConfigError("");
    }
  };

  useEffect(() => {
    if (!selectedProperty || amountDataLoading) return;
    const selectedUnit = watch("unitId");
    const selectedFreq = watch("frequency");
    const currentAmount = watch("defAmount");
    const isAmountEmpty = currentAmount === "" || currentAmount === null || currentAmount === undefined;
    if (selectedUnit && selectedFreq && isAmountEmpty) {
      filterAmountData(selectedUnit, selectedFreq?.name);
    }
  }, [selectedProperty, amountDataLoading, amountData]);

  const handleModalData = (e) => {
    setIsRented(e.target.checked);
  };

  return (
    <React.Fragment>
      <form className="employeeCard gc-style-ca65dc4865" onSubmit={handleSubmit(onSubmit)}>
        {/* <div className="card"> */}
          {/* search by Property ID or Mobile Number */}
          <LabelFieldPair className="gc-style-045aac899d" style={{ alignItems: "center" }}>
            <CardLabel className="card-label-smaller" style={{ marginBottom: 0 }}>
              {t("Search Property By") || "Search Property By"}
            </CardLabel>
            <div className="form-field">
              <RadioButtons
                onSelect={(val) => {
                  setSearchBy(val);
                  handleReset();
                  setMobileSearchInput("");
                }}
                selectedOption={searchBy}
                optionsKey="name"
                options={[
                  { code: "PROPERTY_ID", name: "Property ID" },
                  { code: "MOBILE_NUMBER", name: "Mobile Number" },
                ]}
                style={{ display: "flex", alignItems: "center", gap: "24px", flexWrap: "wrap", margin: 0 }}
                innerStyles={{ display: "inline-flex", alignItems: "center", gap: "8px", margin: 0 }}
              />
            </div>
          </LabelFieldPair>

          {/* property id / mobile number */}
          <LabelFieldPair className="gc-style-045aac899d" style={{ alignItems: "flex-start" }}>
            <CardLabel className="card-label-smaller" style={{ paddingTop: "10px", marginBottom: 0 }}>
              {searchBy?.code === "MOBILE_NUMBER" ? `${t("CORE_COMMON_MOBILE_NUMBER") || "Mobile Number"}` : `${t("NDC_MSG_PROPERTY_LABEL")}`} <span className="gc-style-31981a7d51">*</span>
            </CardLabel>
            <div className="form-field">
              <div style={{ display: "flex", alignItems: "center", gap: "10px", flexWrap: "nowrap", width: "100%" }}>
                <div style={{ flex: "1 1 auto", minWidth: 0 }}>
                  {searchBy?.code === "MOBILE_NUMBER" ? (
                    <MobileNumber
                      value={mobileSearchInput}
                      onChange={(val) => {
                        setMobileSearchInput(val);
                        handleReset();
                      }}
                      style={{ marginBottom: 0, width: "100%" }}
                      t={t}
                    />
                  ) : (
                    <Controller
                      control={control}
                      name="propertyId"
                      rules={{
                        required: `${t("NDC_MESSAGE_PROPERTY_ID")}`,
                      }}
                      render={(props) => (
                        <TextInput
                          className="gc-style-648149cea2"
                          style={{ marginBottom: 0, width: "100%" }}
                          value={props.value}
                          onChange={(e) => {
                            props.onChange(e.target.value);
                            handleReset();
                          }}
                          t={t}
                        />
                      )}
                    />
                  )}
                </div>
                <button
                  className="submit-bar"
                  type="button"
                  onClick={searchProperty}
                  style={{ width: "auto", minWidth: "110px", height: "40px", padding: "0 18px", margin: 0, flexShrink: 0 }}
                >
                  {`${t("PT_SEARCH")}`}
                </button>
              </div>
              {noPropertyFound && (
                <div
                  role="alert"
                  style={{
                    marginTop: "12px",
                    padding: "12px 16px",
                    borderRadius: "8px",
                    backgroundColor: "#fef2f2",
                    border: "1px solid #fecaca",
                    borderLeft: "4px solid #dc2626",
                    color: "#991b1b",
                    fontSize: "14px",
                    display: "flex",
                    alignItems: "center",
                    justifyContent: "space-between",
                    gap: "12px",
                    flexWrap: "wrap",
                  }}
                >
                  <div style={{ display: "flex", alignItems: "center", gap: "10px", flex: "1 1 240px" }}>
                    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true" style={{ flexShrink: 0 }}>
                      <circle cx="12" cy="12" r="10" fill="#dc2626" />
                      <path d="M12 7V13" stroke="#ffffff" strokeWidth="2.2" strokeLinecap="round" />
                      <circle cx="12" cy="16.5" r="1.2" fill="#ffffff" />
                    </svg>
                    <span style={{ fontWeight: 600, lineHeight: 1.4 }}>
                      {searchBy?.code === "MOBILE_NUMBER"
                        ? "No property is linked to this mobile number in our records. Please go ahead and add a property."
                        : "This property is not in our records. Please go ahead and add a property."}
                    </span>
                  </div>
                  <button
                    className="submit-bar"
                    type="button"
                    onClick={() =>
                      history.push(
                        window.location.href.includes("employee")
                          ? "/digit-ui/employee/pt/new-application"
                          : "/digit-ui/citizen/pt/property/create-application"
                      )
                    }
                    style={{
                      width: "auto",
                      minWidth: "128px",
                      height: "36px",
                      padding: "0 16px",
                      margin: 0,
                      flexShrink: 0,
                      backgroundColor: "#dc2626",
                      borderColor: "#dc2626",
                    }}
                  >
                    {t("PT_ADD_PROPERTY") !== "PT_ADD_PROPERTY" ? t("PT_ADD_PROPERTY") : "Add Property"}
                  </button>
                </div>
              )}
              {errors?.propertyId && searchBy?.code !== "MOBILE_NUMBER" && <p className="gc-style-ed9ef6a95c">{errors.propertyId.message}</p>}
            </div>
          </LabelFieldPair>
          {selectedProperty && <PropertyDetailsCard property={selectedProperty} t={t} />}
          {selectedProperty && (
            <div>
              {/* is rented */}
              <div className="gc-style-b76bfae924">
                <Controller
                  control={control}
                  name="termsAccepted"
                  // rules={{ required: t("PLEASE_ACCEPT_TERMS_CONDITIONS") }}
                  render={(props) => (
                    <input
                      id="termsAccepted"
                      type="checkbox"
                      checked={props.value || false}
                      onChange={(e) => {
                        props.onChange(e.target.checked);
                        handleModalData(e);
                      }}
                      className="gc-style-d8af4c59ac"
                    />
                  )}
                />
                <label htmlFor="termsAccepted" className="gc-style-f67fbbeae7">
                  {t("Rental Status")}
                </label>
              </div>
              {/* {errors.termsAccepted && <p style={{ color: "red" }}>{errors.termsAccepted.message}</p>} */}

              {/* location */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">
                  {`${t("GC_LOCATION")}`} <span className="gc-style-31981a7d51">*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name="location"
                    rules={{
                      required: `${t("GC_LOCATION_REQUIRED")}`,
                    }}
                    render={(props) => (
                      <TextInput
                        className="gc-style-648149cea2"
                        value={props.value}
                        onChange={(e) => {
                          props.onChange(e.target.value);
                        }}
                        t={t}
                      />
                    )}
                  />
                  {errors?.location && <p className="gc-style-ed9ef6a95c">{errors.location.message}</p>}
                </div>
              </LabelFieldPair>

              {/* frequency type  */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">
                  {`${t("GC_FREQUENCY")}`} <span className="gc-style-31981a7d51">*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name={"frequency"}
                    rules={{ required: t("GC_FREQUENCY_REQUIRED") }}
                    render={(props) => (
                      <Dropdown

                        className="form-field gc-style-648149cea2"
                        select={(e) => {
                          props.onChange(e);
                          const selectedUnit = watch("unitId");
                          if (selectedUnit) {
                            filterAmountData(selectedUnit, e?.name);
                          }
                        }}
                        selected={props.value}
                        option={FreqType?.["gc-services-masters"]?.GarbageCollectionFrequency}
                        optionKey="name"
                      />
                    )}
                  />
                  {errors?.frequency && <p className="gc-style-ed9ef6a95c">{errors.frequency.message}</p>}
                </div>
              </LabelFieldPair>

              {/* waste type  */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">
                  {`${t("GC_WASTE_TYPE")}`} <span className="gc-style-31981a7d51">*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name={"typeOfWaste"}
                    rules={{ required: t("GC_WASTE_TYPE_REQUIRED") }}
                    render={(props) => (
                      <Dropdown

                        className="form-field gc-style-648149cea2"
                        select={(e) => {
                          props.onChange(e);
                        }}
                        selected={props.value}
                        option={WasteType?.["gc-services-masters"]?.TypeOfWaste}
                        optionKey="name"
                      />
                    )}
                  />
                  {errors?.typeOfWaste && <p className="gc-style-ed9ef6a95c">{errors.typeOfWaste.message}</p>}
                </div>
              </LabelFieldPair>

              {/* connectionCategory type  */}
              {/* <LabelFieldPair style={{ marginBottom: "16px" }}>
                <CardLabel className="card-label-smaller">
                  {`${t("GC_CONNECTION_TYPE")}`} <span style={{ color: "red" }}>*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name={"connectionCategory"}
                    rules={{ required: t("GC_CONNECTION_TYPE_REQUIRED") }}
                    render={(props) => (
                      <Dropdown
                        style={{ marginBottom: 0 }}
                        className="form-field"
                        select={(e) => {
                          props.onChange(e);
                        }}
                        selected={props.value}
                        option={connectionCategory?.["gc-services-masters"]?.connectionCategory}
                        optionKey="name"
                      />
                    )}
                  />
                  {errors?.connectionCategory && (
                    <p style={{ color: "red", marginTop: "4px", marginBottom: "0" }}>{errors.connectionCategory.message}</p>
                  )}
                </div>
              </LabelFieldPair> */}

              {/* floorNo   */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">
                  {`${t("BPA_SCRUTINY_DETAILS_NUMBER_OF_FLOORS_LABEL")}`} <span className="gc-style-31981a7d51">*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name={"floorNo"}
                    rules={{ required: t("Floor is required") }}
                    render={(props) => (
                      <Dropdown

                        className="form-field gc-style-648149cea2"
                        select={(e) => {
                          props.onChange(e);
                          setValue("unitId", null);
                          setValue("defAmount", "");
                          setBillingConfigError("");
                        }}
                        selected={props.value}
                        option={uniqueFloors}
                        optionKey="floorNo"
                        t={t}
                      />
                    )}
                  />
                  {errors?.floorNo && <p className="gc-style-ed9ef6a95c">{errors.floorNo.message}</p>}
                </div>
              </LabelFieldPair>

              {/* Select unit */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">
                  {`${t("Select Unit")}`} <span className="gc-style-31981a7d51">*</span>
                </CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name={"unitId"}
                    rules={{ required: t("Usage category is required") }}
                    render={(props) => (
                      <Dropdown

                        className="form-field gc-style-648149cea2"
                        select={(e) => {
                          props.onChange(e);
                          const pID = selectedProperty?.propertyId;
                          checkConnection(pID, e?.id);
                          filterAmountData(e);
                        }}
                        selected={props.value}
                        option={uniqueUsageCategories}
                        optionKey="usageCategory"
                        t={t}
                      />
                    )}
                  />
                  {errors?.unitId && <p className="gc-style-ed9ef6a95c">{errors.unitId.message}</p>}
                </div>
              </LabelFieldPair>

              {/* amount */}
              <LabelFieldPair className="gc-style-045aac899d">
                <CardLabel className="card-label-smaller">{`${t("Amount")}`}</CardLabel>
                <div className="form-field">
                  <Controller
                    control={control}
                    name="defAmount"
                    render={(props) => (
                      <TextInput
                        className="gc-style-648149cea2"
                        value={props.value}
                        onChange={(e) => {
                          props.onChange(e.target.value);
                        }}
                        disabled={true}
                        t={t}
                      />
                    )}
                  />
                  {errors?.location && <p className="gc-style-ed9ef6a95c">{errors.location.message}</p>}
                </div>
              </LabelFieldPair>
            </div>
          )}
        {/* </div> */}
        <ActionBar>
          <SubmitBar className="gc-style-84b5441470" label="Back" onSubmit={onGoBack} />
          <SubmitBar label="Next" submit="submit" disabled={getActiveStatus || !selectedProperty || Boolean(billingConfigError)} />
        </ActionBar>
      </form>
      {showPropertyModal && searchResults?.length > 1 && (
        <Modal
          headerBarMain={<h1 className="heading-m">{t("PT_SELECT_PROPERTY") !== "PT_SELECT_PROPERTY" ? t("PT_SELECT_PROPERTY") : "Select Property"}</h1>}
          headerBarEnd={<CloseBtn onClick={() => setShowPropertyModal(false)} />}
          formId="gc-property-select-modal"
          hideSubmit={true}
          popupStyles={{ width: "92%", maxWidth: "980px", padding: "20px" }}
        >
          <div style={{ maxHeight: "58vh", overflowY: "auto", overflowX: "auto", border: "1px solid #e2e8f0", borderRadius: "6px" }}>
            <Table
              className="customTable table-border-style"
              t={t}
              data={searchResults}
              columns={[
                {
                  Header: t("PT_PROPERTY_ID") !== "PT_PROPERTY_ID" ? t("PT_PROPERTY_ID") : "Property ID",
                  accessor: "propertyId",
                  disableSortBy: true,
                  Cell: ({ value }) => value || "NA",
                },
                {
                  Header: t("PT_OWNER_NAME") !== "PT_OWNER_NAME" ? t("PT_OWNER_NAME") : "Owner Name",
                  accessor: "owners",
                  id: "ownerName",
                  disableSortBy: true,
                  Cell: ({ value }) => (value?.find((o) => o?.isPrimaryOwner) || value?.[0])?.name || "NA",
                },
                {
                  Header: t("CORE_COMMON_MOBILE_NUMBER") !== "CORE_COMMON_MOBILE_NUMBER" ? t("CORE_COMMON_MOBILE_NUMBER") : "Mobile Number",
                  accessor: "owners",
                  id: "mobileNumber",
                  disableSortBy: true,
                  Cell: ({ value }) => (value?.find((o) => o?.isPrimaryOwner) || value?.[0])?.mobileNumber || "NA",
                },
                {
                  Header: t("PT_COMMON_COL_ADDRESS") !== "PT_COMMON_COL_ADDRESS" ? t("PT_COMMON_COL_ADDRESS") : "Address",
                  accessor: "address",
                  disableSortBy: true,
                  Cell: ({ value }) => {
                    const { doorNo, buildingName, street, locality, city } = value || {};
                    return [doorNo, buildingName, street, locality?.name, city].filter(Boolean).join(", ") || "NA";
                  },
                },
                {
                  Header: t("NDC_MSG_PROPERTY_TYPE_LABEL") !== "NDC_MSG_PROPERTY_TYPE_LABEL" ? t("NDC_MSG_PROPERTY_TYPE_LABEL") : "Property Type",
                  accessor: "usageCategory",
                  disableSortBy: true,
                  Cell: ({ value }) => (
                    <span style={{ display: "inline-block", maxWidth: "180px", whiteSpace: "normal", wordBreak: "break-word" }}>
                      {value || "NA"}
                    </span>
                  ),
                },
                {
                  Header: "",
                  accessor: "propertyId",
                  id: "action",
                  disableSortBy: true,
                  Cell: ({ row }) => (
                    <div style={{ display: "flex", justifyContent: "flex-end", minWidth: "96px" }}>
                      <SubmitBar
                        label={t("ES_COMMON_SELECT") !== "ES_COMMON_SELECT" ? t("ES_COMMON_SELECT") : "Select"}
                        style={{ width: "auto", minWidth: "84px", height: "34px", padding: "0 14px", margin: 0 }}
                        onSubmit={() => {
                          // Keep the list open if the property can't be used (e.g. it has no units)
                          if (applySelectedProperty(row.original)) setShowPropertyModal(false);
                        }}
                      />
                    </div>
                  ),
                },
              ]}
              getCellProps={() => ({ style: { whiteSpace: "normal", wordBreak: "break-word", verticalAlign: "middle", padding: "10px 12px" } })}
              disableSort={true}
              autoSort={false}
              manualPagination={false}
              isPaginationRequired={false}
            />
          </div>
        </Modal>
      )}
      {showToast && <Toast isDleteBtn={true} error={true} label={error} onClose={closeToast} style={{ zIndex: 10001 }} />}

      {(amountDataLoading || loader || isLoading || GCLoading || WasteTypeLoading || FreqTypeLoading) && <Loader page={true} />}
    </React.Fragment>
  );
};

export default CHBCitizenSecond;
