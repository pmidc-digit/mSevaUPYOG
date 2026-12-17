import React, { useState, useEffect, useRef } from "react";
import { CardLabel, LabelFieldPair, MobileNumber, Modal, RadioButtons, SubmitBar, Table, TextInput, Toast } from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { useDispatch, useSelector } from "react-redux";
import _ from "lodash";
import { resetNDCForm, updateNDCForm } from "../redux/actions/NDCFormActions";
import { useLocation } from "react-router-dom";
import { Loader } from "../components/Loader";

const SEARCH_BY_OPTIONS = [
  { code: "PROPERTY_ID", name: "Property ID" },
  { code: "MOBILE_NUMBER", name: "Mobile Number" },
];

const INDIAN_MOBILE_REGEX = /^[6-9]\d{9}$/;

const ModalCloseBtn = ({ onClick }) => (
  <div className="icon-bg-secondary" onClick={onClick}>
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF">
      <path d="M0 0h24v24H0V0z" fill="none" />
      <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
    </svg>
  </div>
);

const normalizeProperty = (property) => ({
  ...property,
  units: (property?.units || []).filter((unit) => unit.active),
  owners: property?.owners || [],
});

const getAddress = (address, t) => {
  return `${address?.doorNo ? `${address?.doorNo}, ` : ""} ${address?.street ? `${address?.street}, ` : ""}${address?.landmark ? `${address?.landmark}, ` : ""}${
  t(Digit.Utils.pt.getMohallaLocale(address?.locality.code, address?.tenantId))}, ${t(Digit.Utils.pt.getCityLocale(address?.tenantId))}${address?.pincode && t(address?.pincode) ? `, ${address.pincode}` : " "}`;

};

export const PropertySearchNSummary = ({ config, onSelect, formData }) => {
  const { t } = useTranslation();
  const myElementRef = useRef(null);
  const dispatch = useDispatch();
  let { pathname, state } = useLocation();
  state = state && (typeof state === "string" || state instanceof String) ? JSON.parse(state) : state;
  const apiDataCheck = useSelector((state) => state.ndc.NDCForm?.formData?.responseData);
  const isEditScreen = pathname.includes("/modify-application/");
  const tenantId = window.location.href.includes("employee") ? Digit.ULBService.getCurrentPermanentCity() : localStorage.getItem("CITIZEN.CITY");
  const search = useLocation().search;
  const urlPropertyId = new URLSearchParams(search).get("propertyId");
  const isfirstRender = useRef(true);
  const [getLoader, setLoader] = useState(false);

  const ptFromApi = apiDataCheck?.[0]?.NdcDetails?.find((item) => item.businessService == "PT");

  const [searchBy, setSearchBy] = useState(SEARCH_BY_OPTIONS[0]);
  const [mobileNumber, setMobileNumber] = useState("");
  const [searchResults, setSearchResults] = useState([]);
  const [showPropertyModal, setShowPropertyModal] = useState(false);

  const [propertyId, setPropertyId] = useState(formData?.cpt?.id || (urlPropertyId !== "null" ? urlPropertyId : "") || ptFromApi?.consumerCode || "");
  const [searchPropertyId, setSearchPropertyId] = useState(
    formData?.cpt?.id || (urlPropertyId !== "null" ? urlPropertyId : "") || ptFromApi?.consumerCode || ""
  );
  const [showToast, setShowToast] = useState(null);

  const [propertyDetails, setPropertyDetails] = useState(() => {
    if (formData?.cpt?.details && Object.keys(formData?.cpt?.details).length > 0) {
      return { Properties: [{ ...formData?.cpt?.details }] };
    } else {
      return {
        Properties: []
      };
    }
  });

  const [propertyDues, setPropertyDues] = useState(() => {
    if (formData?.cpt?.dues && Object.keys(formData?.cpt?.dues).length > 0) {
      return { dues: { ...formData?.cpt?.dues } };
    } else {
      return {
        dues: {}
      };
    }
  });

  const [isSearchClicked, setIsSearchClicked] = useState(false);
  const [getNoDue, setNoDue] = useState(false);
  const [getCheckStatus, setCheckStats] = useState(false);
  const [getPayDuesButton, setPayDuesButton] = useState(false);

  const { isLoading, isError, error, data: propertyDetailsFetch } = Digit.Hooks.pt.usePropertySearch(
    { filters: { propertyIds: searchPropertyId }, tenantId: tenantId },
    {
      filters: { propertyIds: searchPropertyId },
      tenantId: tenantId,
      enabled: searchBy?.code === "PROPERTY_ID" && Boolean(searchPropertyId),
      privacy: Digit.Utils.getPrivacyObject()
    }
  );



  useEffect(() => {
    if (ptFromApi?.consumerCode) {
      setIsSearchClicked(true);
      setPropertyId(ptFromApi.consumerCode);
      setSearchPropertyId(ptFromApi.consumerCode);
      setNoDue(true);
      setPropertyDues({ dues: { totalAmount: 0 } });
      onSelect(config.key, { ...formData[config.key], id: ptFromApi.consumerCode });
    }
  }, [ptFromApi]);

  useEffect(() => {
    if (searchBy?.code !== "PROPERTY_ID") return;
    if (propertyDetailsFetch && propertyDetailsFetch?.Properties && propertyDetailsFetch?.Properties?.length > 0) {
      setPropertyDetails(propertyDetailsFetch);
      setShowToast(null);
      setCheckStats(true);
    } else {
      if (isfirstRender.current) {
        isfirstRender.current = false;
        return;
      }
      if (!searchPropertyId) return;
      if (!formData?.cpt?.details) {
        setPropertyDetails({});
        setShowToast({ error: true, label: "CS_PT_NO_PROPERTIES_FOUND" });
      }
    }
  }, [propertyDetailsFetch, searchBy?.code, searchPropertyId]);

  useEffect(() => {
    if (searchBy?.code === "PROPERTY_ID" && propertyId && (window.location.href.includes("/renew-application-details/") || window.location.href.includes("/edit-application-details/")))
    setSearchPropertyId(propertyId);
  }, [propertyId, searchBy?.code]);

  useEffect(() => {
    if (searchBy?.code === "PROPERTY_ID" && isLoading == false && error && error == true && propertyDetails?.Properties?.length == 0) {
      setShowToast({ error: true, label: "CS_PT_NO_PROPERTIES_FOUND" });
    }
  }, [error, propertyDetails, searchBy?.code]);

  useEffect(() => {
    const currentDetails = propertyDetails?.Properties?.[0];
    const resolvedId = currentDetails?.propertyId || propertyId || "";
    onSelect(config.key, {
      ...formData[config.key],
      id: resolvedId,
      details: currentDetails,
    });
  }, [propertyDetails, pathname]);

  useEffect(() => {
    const currentDetails = propertyDetails?.Properties?.[0];
    const resolvedId = currentDetails?.propertyId || propertyId || "";
    onSelect(config.key, {
      ...formData[config.key],
      id: resolvedId,
      ...(currentDetails ? { details: currentDetails } : {}),
      dues: propertyDues?.dues,
    });
  }, [propertyDues, pathname]);

  const clearDownstreamDetails = () => {
    onSelect("PropertyDetails", {
      email: "",
      propertyBillData: { isLoading: false, billData: {} },
      waterConnection: [],
      sewerageConnection: [],
      firstName: "",
      mobileNumber: "",
      address: ""
    });
    dispatch(resetNDCForm());
  };

  const clearPropertySearchState = ({ clearMobile = false } = {}) => {
    if (clearMobile) setMobileNumber("");
    setPropertyId("");
    setSearchPropertyId("");
    setSearchResults([]);
    setShowPropertyModal(false);
    setPropertyDetails({ Properties: [] });
    setPropertyDues({ dues: null });
    setIsSearchClicked(false);
    setNoDue(false);
    setCheckStats(false);
    setPayDuesButton(false);
    setShowToast(null);
    onSelect(config.key, { id: "", details: undefined, dues: null });
    clearDownstreamDetails();
  };

  const applySelectedProperty = (property) => {
    if (!property) return;
    const normalized = normalizeProperty(property);
    const selectedId = normalized.propertyId || "";

    clearDownstreamDetails();
    setPropertyDetails({ Properties: [normalized] });
    setPropertyId(selectedId);
    setSearchPropertyId("");
    setPropertyDues({ dues: null });
    setIsSearchClicked(true);
    setNoDue(false);
    setPayDuesButton(false);
    setCheckStats(true);
    setShowToast(null);
    onSelect(config.key, {
      ...(formData?.[config.key] || {}),
      id: selectedId,
      details: normalized,
      dues: null,
    });
  };

  const searchProperty = async () => {
    if (searchBy?.code === "MOBILE_NUMBER") {
      const trimmedMobile = String(mobileNumber || "").trim();
      if (!trimmedMobile || !INDIAN_MOBILE_REGEX.test(trimmedMobile)) {
        const msg = t("CORE_COMMON_APPLICANT_MOBILE_NUMBER_INVALID");
        setShowToast({
          error: true,
          label: msg !== "CORE_COMMON_APPLICANT_MOBILE_NUMBER_INVALID" ? msg : "Enter a valid 10-digit mobile number",
        });
        return;
      }

      setLoader(true);
      try {
        const fetchedData = await Digit.PTService.search({
          tenantId,
          filters: { mobileNumber: trimmedMobile },
        });
        const properties = fetchedData?.Properties || [];

        if (properties.length === 0) {
          clearPropertySearchState();
          setShowToast({ error: true, label: "CS_PT_NO_PROPERTIES_FOUND" });
        } else if (properties.length === 1) {
          setSearchResults([]);
          setShowPropertyModal(false);
          applySelectedProperty(properties[0]);
        } else {
          setSearchResults(properties);
          setShowPropertyModal(true);
        }
      } catch (err) {
        setSearchResults([]);
        setShowPropertyModal(false);
        setShowToast({ error: true, label: "CS_PT_NO_PROPERTIES_FOUND" });
      } finally {
        setLoader(false);
      }
      return;
    }

    if (!propertyId) {
      setShowToast({ error: true, label: "PT_ENTER_PROPERTY_ID_AND_SEARCH" });
      return;
    }

    if (propertyId !== searchPropertyId) {
      setPropertyDetails({ Properties: [] });
      setSearchPropertyId(propertyId);
      setIsSearchClicked(true);
      setPropertyDues({ dues: null });

      // 🔑 Clear PropertyDetails from formData
      clearDownstreamDetails();
      // refetch();
    }
  };

  const handlePropertyChange = (e) => {
    setPropertyId(e.target.value);
    setValue(e.target.value, propertyIdInput.name);
    setIsSearchClicked(false); // ✅ show button again when input changes
    setNoDue(false);
    setCheckStats(false);
    setPayDuesButton(false);
  };

  const handleMobileChange = (val) => {
    setMobileNumber(val);
    setIsSearchClicked(false);
    setNoDue(false);
    setCheckStats(false);
    setPayDuesButton(false);
    setSearchResults([]);
    setShowPropertyModal(false);
  };

  const handleSearchByChange = (val) => {
    if (!val || val.code === searchBy?.code) return;
    setSearchBy(val);
    clearPropertySearchState({ clearMobile: true });
  };

  if (isEditScreen) {
    return <React.Fragment />;
  }

  let propertyAddress = "";

  if (propertyDetails && propertyDetails?.Properties?.length) {
    propertyAddress = getAddress(propertyDetails?.Properties?.[0]?.address, t);
  }
  const isWaterService = window.location.href.includes("/ws/");

  let clns = "";
  if (window.location.href.includes("/ws/")) clns = ":";

  const propertyIdInput = {
    label: "PROPERTY_ID",
    type: "text",
    name: "id"
  };

  function setValue(value, input) {
    onSelect(config.key, { ...formData[config.key], [input]: value });
  }

  function getValue(input) {
    return formData && formData[config.key] ? formData[config.key][input] : undefined;
  }

  const activePropertyId = formData?.cpt?.id || propertyId;
  const activeTenantId = formData?.cpt?.details?.tenantId || propertyDetails?.Properties?.[0]?.tenantId || tenantId;

  const fetchBill = async () => {
    setLoader(true);
    try {
      const result = await Digit.PaymentService.fetchBill(tenantId, {
        businessService: "PT",
        consumerCode: activePropertyId
      });
      if (result?.Bill?.length > 0) {
        if (result?.Bill[0]?.totalAmount > 0) {
          setShowToast({ error: true, label: t("NDC_MESSAGE_DUES_FOUND_PLEASE_PAY") });
          setPayDuesButton(true);
        } else {
          setShowToast({ error: false, label: t("NDC_NO_BILLS_FOUND_PROPERTY") });
          setNoDue(true);
          setCheckStats(false);
        }
        setPropertyDues({ dues: result?.Bill[0] });
      } else if (result?.Bill) {
        setShowToast({ error: false, label: t("NDC_NO_BILLS_FOUND_PROPERTY") });
        setPropertyDues({ dues: { totalAmount: 0 } });
        setNoDue(true);
        setCheckStats(false);
      } else {
        setShowToast({ error: false, label: t("NDC_NO_BILLS_FOUND_PROPERTY") });
        setPropertyDues({ dues: { totalAmount: 0 } });
        setNoDue(true);
        setCheckStats(false);
      }
      setLoader(false);
    } catch (error) {
      setLoader(false);
      setShowToast({ error: true, label: t("NDC_MESSAGE_FETCH_FAILED") });
    }
  };

  function redirectToPayBill(billData, index, isEdit) {
    const userType = window.location.href.includes("employee") ? "employee" : "citizen";

    const payUrl =
    "https://sdc-uat.lgpunjab.gov.in" +
    `/${userType}/egov-common/pay?consumerCode=${activePropertyId}&tenantId=${activeTenantId}&businessService=PT`;

    window.open(payUrl, "_blank");
    setPropertyDues({});
  }

  useEffect(() => {
    if (showToast) {
      const timer = setTimeout(() => {
        setShowToast(null);
      }, 3000); // auto close after 3 sec

      return () => clearTimeout(timer); // cleanup
    }
  }, [showToast]);

  const isMobileSearchMode = searchBy?.code === "MOBILE_NUMBER";
  const selectedProperty = propertyDetails?.Properties?.[0];
  const mobileLabelText = t("CORE_COMMON_MOBILE_NUMBER");
  const mobileFieldLabel = mobileLabelText !== "CORE_COMMON_MOBILE_NUMBER" ? mobileLabelText : "Mobile Number";

  const propertyTableColumns = [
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
      Header: mobileFieldLabel,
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
              applySelectedProperty(row.original);
              setShowPropertyModal(false);
            }}
          />
        </div>
      ),
    },
  ];

  return (
    <React.Fragment>
    <div className="ndc-style-87c136dfd0">
      <LabelFieldPair style={{ alignItems: "center", marginBottom: "16px" }}>
        <CardLabel className="card-label-smaller ndc_card_labels" style={{ marginBottom: 0 }}>
          {t("Search Property By") || "Search Property By"}
        </CardLabel>
        <div className="field">
          <RadioButtons
            onSelect={handleSearchByChange}
            selectedOption={searchBy}
            optionsKey="name"
            options={SEARCH_BY_OPTIONS}
            style={{ display: "flex", alignItems: "center", gap: "24px", flexWrap: "wrap", margin: 0 }}
            innerStyles={{ display: "inline-flex", alignItems: "center", gap: "8px", margin: 0 }}
          />
        </div>
      </LabelFieldPair>

      <LabelFieldPair>
        <CardLabel className={`card-label-smaller ndc_card_labels ${isWaterService ? "ndc-property-search__label--water" : ""}`}>
          {`${isMobileSearchMode ? mobileFieldLabel : t(propertyIdInput.label)} *`}
        </CardLabel>
        <div className="field ndc_property_search" ref={myElementRef} id="search-property-field">
          {isMobileSearchMode ? (
            <MobileNumber
              value={mobileNumber}
              onChange={handleMobileChange}
              t={t}
            />
          ) : (
            <TextInput
              key={propertyIdInput.name}
              value={propertyId} //{propertyId}
              onChange={handlePropertyChange}
              disable={false}
              // maxlength={16}
              defaultValue={undefined}
              {...propertyIdInput.validation}
            />
          )}


          {!isSearchClicked &&
            <button className="submit-bar" type="button" onClick={searchProperty}>
              {`${t("PT_SEARCH")}`}
            </button>
            }

          {!apiDataCheck?.[0]?.NdcDetails && getCheckStatus && !getPayDuesButton &&
            <button
              className="submit-bar"
              type="button"
              onClick={() => {
                fetchBill("PT", activePropertyId);
              }}>

              {`${t("CHECK_STATUS_PROPERTY")}`}
              {/* Check Status */}
            </button>
            }
          {getPayDuesButton && <div className="ndc-pay-due-button">Rs. {formData?.cpt?.dues?.totalAmount} </div>}

          {getPayDuesButton &&
            <button
              className="submit-bar"
              type="button"
              onClick={() => {
                redirectToPayBill(formData?.cpt?.dues?.totalAmount);
                setPayDuesButton(false);
              }}>

              {`${t("PAY_DUES")} `}
            </button>
            }
          {getNoDue && <div className="ndc-no-due-button">{t("NO_DUES_FOUND_FOR_PROPERTY")}</div>}
        </div>
      </LabelFieldPair>

      {isMobileSearchMode && selectedProperty?.propertyId && (
        <LabelFieldPair style={{ marginTop: "8px" }}>
          <CardLabel className="card-label-smaller ndc_card_labels" />
          <div className="field" style={{ display: "flex", alignItems: "center", gap: "12px", fontSize: "14px", flexWrap: "wrap" }}>
            <span>
              {`${t("PT_PROPERTY_ID") !== "PT_PROPERTY_ID" ? t("PT_PROPERTY_ID") : "Property ID"}: `}
              <strong>{selectedProperty.propertyId}</strong>
            </span>
            {searchResults?.length > 1 && (
              <button
                type="button"
                className="link"
                style={{ color: "#1d4ed8", background: "none", border: "none", cursor: "pointer", padding: 0, textDecoration: "underline" }}
                onClick={() => setShowPropertyModal(true)}
              >
                {t("PT_SELECT_PROPERTY") !== "PT_SELECT_PROPERTY" ? t("PT_SELECT_PROPERTY") : "Change Property"}
              </button>
            )}
          </div>
        </LabelFieldPair>
      )}

      {showPropertyModal && searchResults?.length > 1 && (
        <Modal
          headerBarMain={<h1 className="heading-m">{t("PT_SELECT_PROPERTY") !== "PT_SELECT_PROPERTY" ? t("PT_SELECT_PROPERTY") : "Select Property"}</h1>}
          headerBarEnd={<ModalCloseBtn onClick={() => setShowPropertyModal(false)} />}
          formId="ndc-property-select-modal"
          hideSubmit={true}
          popupStyles={{ width: "92%", maxWidth: "980px", padding: "20px" }}
        >
          <div style={{ maxHeight: "58vh", overflowY: "auto", overflowX: "auto", border: "1px solid #e2e8f0", borderRadius: "6px" }}>
            <Table
              className="customTable table-border-style"
              t={t}
              data={searchResults}
              columns={propertyTableColumns}
              getCellProps={() => ({ style: { whiteSpace: "normal", wordBreak: "break-word", verticalAlign: "middle", padding: "10px 12px" } })}
              disableSort={true}
              autoSort={false}
              manualPagination={false}
              isPaginationRequired={false}
            />
          </div>
        </Modal>
      )}

      {showToast &&
        <Toast
          isDleteBtn={true}
          error={showToast.error}
          warning={showToast.warning}
          label={t(showToast.label)}
          onClose={() => {
            setShowToast(null);
          }} />

        }
    </div>
    {(isLoading || getLoader) && <Loader page={true} />}
  </React.Fragment>);

};
