import { useState, useEffect, useMemo } from "react";
import { sortDropdownNames, stringReplaceAll } from "../../../../modules/obps/src/utils";
import { useTranslation } from "react-i18next";
import { useHistory, useLocation } from "react-router-dom";

const useEDCRForm = ({ formData }) => {
  const stateId = Digit.ULBService.getStateId();

  const [citymoduleList, setCitymoduleList] = useState([]);
  const [name, setName] = useState(formData?.Scrutiny?.[0]?.applicantName || "");
  const [ulb, setUlb] = useState(formData?.Scrutiny?.[0]?.ulbName || "pb.amritsar");
  const [areaType, setAreaType] = useState(formData?.Scrutiny?.[0]?.areaType || null);
  const [schName, setSchName] = useState(formData?.Scrutiny?.[0]?.schemeName || "");
  const [schemeArea, setSchemeArea] = useState(formData?.Scrutiny?.[0]?.schemeType || null);
  const [cluApprove, setCluApproved] = useState(formData?.Scrutiny?.[0]?.isCluApproved || null);
  const [coreArea, setcoreArea] = useState(formData?.Scrutiny?.[0]?.coreArea);
  const [isAffordable, setIsAffordable] = useState(formData?.Scrutiny?.[0]?.isAffordable || null);
  const [nonSchemeArea, setNonSchemeArea] = useState(formData?.Scrutiny?.[0]?.nonSchemeArea || null);
  const [purchasableFar, setPurchasableFar] = useState(formData?.Scrutiny?.[0]?.purchasableFar || "");
  const [siteReserved, setSiteReserved] = useState(formData?.Scrutiny?.[0]?.siteReserved || null);
  const [approvedCS, setApprovedCS] = useState(formData?.Scrutiny?.[0]?.approvedControlSheet || null);
  const [tenantIdData, setTenantIdData] = useState(formData?.Scrutiny?.[0]?.tenantIdData || "pb.amritsar");
  const [uploadedFile, setUploadedFile] = useState(() => formData?.Scrutiny?.[0]?.proofIdentity?.fileStoreId || null);
  const [selectLayout, setSelectLayout] = useState(formData?.Scrutiny?.[0]?.proofIdentity?.fileStoreId || null);
  const [file, setFile] = useState(formData?.owners?.documents?.proofIdentity || null);
  const [error, setError] = useState(null);
  const [uploadMessage, setUploadMessage] = useState("");
  const [layoutMessage, setLayoutMessage] = useState("");
  const [layoutFile, setLayoutFile] = useState(null);
  const [dxfFileStoreId, setDxfFileStoreId] = useState(formData?.Scrutiny?.[0]?.dxfFileStoreId || null);
  const [dxfFile, setDxfFile] = useState(formData?.Scrutiny?.[0]?.dxfFileStoreId || null);
  const [roadType, setRoadType] = useState(formData?.Scrutiny?.[0]?.roadType || null);

  // Initialize selectedCity with pb.amritsar as default
  const [selectedCity, setSelectedCity] = useState("");

  // Always return the selected city code as tenantId
  const tenantId = useMemo(() => {
    return selectedCity?.code;
  }, [selectedCity]);

  const { t } = useTranslation();
  const { data: citymodules, isLoading } = Digit.Hooks.obps.useMDMS(stateId, "tenant", ["citymodule"]);
  const { data: mdmsData, isLoading: isMdmsLoading } = Digit.Hooks.useCustomMDMS(stateId, "BPA", [{ name: "EDCRNewBuildingPlanScrutiny" }]);
  const { data: cities } = Digit.Hooks.useTenants();
  const location = useLocation();

  const edcrMaster = mdmsData?.BPA?.EDCRNewBuildingPlanScrutiny?.[0] || {};
  const areaTypeOptions = edcrMaster?.areaType?.filter((o) => o.active) || [];
  const schemeAreaOptions = edcrMaster?.schemeArea?.filter((o) => o.active) || [];
  const cluApproveOptions = edcrMaster?.cluApprove?.filter((o) => o.active) || [];
  const coreAreaOptions = edcrMaster?.coreArea?.filter((o) => o.active) || [];
  const mdmsNonSchemeArea = edcrMaster?.nonSchemeArea?.filter((o) => o.active) || [];
  const nonSchemeAreaOptions =
    mdmsNonSchemeArea.length > 0
      ? mdmsNonSchemeArea
      : [{ code: "AFFORDABLE", value: "Affordable", active: true }];
  const isAffordableOptions = [
    { code: "YES", value: "Yes" },
    { code: "NO", value: "No" },
  ];
  // const purchasableFarOptions = edcrMaster?.purchasableFar?.filter((o) => o.active) || [];

  const siteReservedOptions = [
    { code: "YES", value: "Yes" },
    { code: "NO", value: "No" },
  ];

  const approvedControlSheetOptions = [
    { code: "YES", value: "Yes" },
    { code: "NO", value: "No" },
  ];
  const purchasableFarOptions = [
    { code: "YES", value: "Yes" },
    { code: "NO", value: "No" },
  ];

  useEffect(() => {
    if (citymodules?.tenant?.citymodule?.length > 0) {
      const list = citymodules?.tenant?.citymodule?.filter((d) => d.code === "BPAAPPLY");
      list?.[0]?.tenants?.forEach((data) => {
        data.i18nKey = `TENANT_TENANTS_${stringReplaceAll(data?.code?.toUpperCase(), ".", "_")}`;
      });
      if (Array.isArray(list?.[0]?.tenants)) list?.[0]?.tenants.reverse();
      const sorted = sortDropdownNames(list?.[0]?.tenants, "code", t);
      setCitymoduleList(sorted);
    }
  }, [citymodules]);
  // When cities data is available, preselect based on ulb or fallback
  useEffect(() => {
    if (cities && cities.length > 0) {
      let defaultUlb = formData?.Scrutiny?.[0]?.ulbName || "pb.amritsar";
      const selected = cities.find((city) => city.code === defaultUlb);

      if (selected) {
        const cityWithDisplayName = {
          ...selected,
          displayName: t(selected.i18nKey),
        };
        setSelectedCity(cityWithDisplayName);
        setUlb(selected.code);
        setTenantIdData(selected.code);
      }
    }
  }, [cities, formData, t]);

  useEffect(() => {
    if (formData?.Scrutiny?.[0]?.ulbName) {
      const ulbCode = formData?.Scrutiny?.[0]?.ulbName;
      const selected = cities?.find((city) => city.code === ulbCode);
      if (selected) {
        const cityWithDisplayName = {
          ...selected,
          displayName: t(selected.i18nKey),
        };
        setSelectedCity(cityWithDisplayName);
        setUlb(ulbCode);
        setTenantIdData(ulbCode);
      }
    }
  }, [formData, cities, t]);

  // Sync tenantIdData and ulb with selectedCity
  useEffect(() => {
    if (selectedCity?.code) {
      setTenantIdData(selectedCity.code);
      if (!ulb || ulb === "pb") {
        setUlb(selectedCity.code);
      }
    }
  }, [selectedCity]);

  const handleAreaTypeChange = (value) => {
    setAreaType(value);
    setSchName("");
    setSchemeArea(null);
    setCluApproved(null);
    setcoreArea(null);
    setIsAffordable(null);
    setNonSchemeArea(null);
  };

  const handleIsAffordableChange = (value) => {
    setIsAffordable(value);
    if (value?.code !== "YES") {
      setNonSchemeArea(null);
    }
  };

  const selectFile = (e) => {
    setUploadedFile(e.target.files[0]);
    setFile(e.target.files[0]);
  };

  const handleLayoutUpload = (e) => {
    const selectedFile = e?.target?.files?.[0];
    if (!selectedFile) return;

    setError(null);
    setSelectLayout(selectedFile);
    setFile(selectedFile);
    setLayoutFile(selectedFile);
  };

  const handleDXFUpload = (event) => {
    const selectedFile = event?.target?.files?.[0];
    if (!selectedFile) return;

    setError(null);
    setUploadedFile(selectedFile);
    setFile(selectedFile);
    setDxfFile(selectedFile);
    setDxfFileStoreId(null);
  };

  const texts = useMemo(
    () => ({
      header: t("CS_COMMON_CHOOSE_LOCATION"),
      submitBarLabel: t("CORE_COMMON_CONTINUE"),
    }),
    [t]
  );

  function selectCity(city) {
    setSelectedCity(city);
  }

  function selectRoadType(type) {
    setRoadType(type);
  }

  const RadioButtonProps = useMemo(() => {
    return {
      options: cities,
      optionsKey: "i18nKey",
      additionalWrapperClass: "reverse-radio-selection-wrapper",
      onSelect: selectCity,
      selectedOption: selectedCity,
    };
  }, [cities, t, selectedCity]);

  const cityOptions = cities?.map((city) => ({
    ...city,
    displayName: t(city.i18nKey),
  }));

  const isFormValid = () => {
    if (!name || !selectedCity?.code || !areaType) return false;

    if (roadType === null || roadType === undefined) {
      return false;
    }

    if (areaType?.code === "SCHEME_AREA") {
      if (!schemeArea || !schName || !siteReserved) return false;
      if (siteReserved?.code === "YES") {
        if (!approvedCS) return false;
        if (approvedCS?.code === "YES") {
          if (!layoutFile) return false;
          return !!dxfFile;
        }
      }
      return !!dxfFile;
    }

    if (areaType?.code === "NON_SCHEME_AREA") {
      if (!cluApprove) return false;
      if (cluApprove?.code !== "NO") {
        if (!coreArea) return false;
      }
      if (!isAffordable) return false;
      if (isAffordable?.code === "YES" && !nonSchemeArea) return false;

      return !!dxfFile;
    }

    return true;
  };

  const getFormData = () => {
    const data = {
      applicantName: name,
      ulbName: ulb,
      areaType: areaType,
      file: file,
      tenantId: tenantId, // Use computed tenantId
    };

    if (areaType?.code === "SCHEME_AREA") {
      data.schemeType = schemeArea;
      data.schemeName = schName;
      data.siteReserved = siteReserved;
      if (siteReserved?.code === "YES") data.approvedControlSheet = approvedCS;
    } else {
      data.isCluApproved = cluApprove;
      data.coreType = coreArea;
      data.isAffordable = isAffordable;
      if (isAffordable?.code === "YES") data.nonSchemeArea = nonSchemeArea;
    }

    return data;
  };

  return {
    approvedCS,
    approvedControlSheetOptions,
    areaType,
    areaTypeOptions,
    cityOptions,
    citymoduleList,
    cluApprove,
    cluApproveOptions,
    coreArea,
    purchasableFar,
    coreAreaOptions,
    dxfFile,
    dxfFileStoreId,
    error,
    file,
    getFormData,
    handleAreaTypeChange,
    handleIsAffordableChange,
    handleDXFUpload,
    handleLayoutUpload,
    isAffordable,
    isAffordableOptions,
    isFormValid,
    isLoading,
    layoutFile,
    layoutMessage,
    name,
    nonSchemeArea,
    nonSchemeAreaOptions,
    schName,
    schemeArea,
    schemeAreaOptions,
    selectedCity,
    setApprovedCS,
    setCitymoduleList,
    setCluApproved,
    setcoreArea,
    setIsAffordable,
    setNonSchemeArea,
    setDxfFile,
    setDxfFileStoreId,
    setError,
    setFile,
    setLayoutFile,
    setLayoutMessage,
    setName,
    setSchName,
    setSchemeArea,
    setSelectedCity,
    setSiteReserved,
    setTenantIdData,
    setUlb,
    setUploadMessage,
    setUploadedFile,
    // setcoreArea,
    setSelectLayout,
    setPurchasableFar,
    siteReserved,
    siteReservedOptions,
    purchasableFarOptions,
    stateId,
    tenantId, // This should now be pb.amritsar
    tenantIdData,
    ulb,
    uploadMessage,
    uploadedFile,
    cities,
    roadType,
    selectRoadType,
  };
};

export default useEDCRForm;
