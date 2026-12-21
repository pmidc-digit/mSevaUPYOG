import React, { useEffect, useRef, useState } from "react";
import {
  LabelFieldPair,
  TextInput,
  CardLabel,
  CardSectionHeader,
  Loader,
  MobileNumber,
  Modal,
  RadioButtons,
  SubmitBar,
  Table,
} from "@mseva/digit-ui-react-components";

const LUDHIANA_TENANT = "pb.ludhiana";
const BATHINDA_TENANT = "pb.bathinda";
const NOT_FOUND = "No property found for this Property ID in the selected city";

const SEARCH_BY_ID = { code: "PROPERTY_ID", name: "Property ID" };
const SEARCH_BY_MOBILE = { code: "MOBILE_NUMBER", name: "Mobile Number" };

const normalizeId = (value) => String(value || "").trim().toUpperCase();
const joinParts = (parts) => parts.filter(Boolean).join(", ");

/* Ludhiana and Bathinda keep property records in their own systems, every other ULB uses property-services.
   Their API can only search by Property ID. */
const searchLudhiana = async (propertyId) => {
  const response = await Digit.PTService.ludhianaSearch({ filters: { ulb: "MCL", uidNo: propertyId } });
  const record = response?.IsSuccess && response?.Record;
  if (!record) throw new Error(NOT_FOUND);
  return {
    propertyId,
    ownerName: record.OwnerName,
    mobileNumber: record.MobileNo,
    landArea: record.PropertyArea,
    propertyType: record.PropertyType,
    address: joinParts([record.PropertyNo, record.Block, record.ColonyName]),
  };
};

const searchBathinda = async (propertyId) => {
  if (!/^[A-Z0-9]{7}(-[0-9]{3}){0,2}$/i.test(propertyId)) {
    throw new Error("Invalid Property ID. Expected format: XXXXXXX-000-000");
  }
  const [uid, uid1 = "000", uid2 = "000"] = propertyId.split("-");
  const response = await Digit.PTService.ludhianaSearch({ filters: { ulb: "MCB", uidNo: `${uid}-${uid1}-${uid2}` } });
  const record = response?.status === "1" && response?.data;
  if (!record) throw new Error(NOT_FOUND);
  return {
    propertyId,
    ownerName: record.Nameofpropertyowner,
    mobileNumber: record.Mobile,
    landArea: record.Totalplotareasqyd ? `${record.Totalplotareasqyd} sq. yd.` : "",
    propertyType: record.Propertytype,
    address: joinParts([record.Fulladdress, record.Roadname, record.Pincode]),
  };
};

const translateWithFallback = (t, key, fallback) => {
  const value = t(key);
  return value && value !== key ? value : fallback;
};

const readableCode = (code) => String(code || "").replace(/[._]/g, " ");

/* property-services record -> the fields shown on screen */
const formatProperty = (property, t) => {
  const owners = property.owners || [];
  const activeOwners = owners.filter((owner) => owner?.status === "ACTIVE");
  const currentOwners = activeOwners.length ? activeOwners : owners;
  const address = property.address || {};
  // Shared properties (e.g. flats) may only have a built-up area
  const area = property.landArea || property.superBuiltUpArea;

  return {
    propertyId: property.propertyId,
    ownerName: joinParts(currentOwners.map((owner) => owner?.name)),
    mobileNumber: currentOwners.find((owner) => owner?.mobileNumber)?.mobileNumber,
    landArea: area ? `${area} sq. yd.` : "",
    // PT translations may not be loaded in this module, fall back to a readable form of the code
    propertyType: property.propertyType
      ? translateWithFallback(t, `COMMON_PROPTYPE_${property.propertyType.replace(/\./g, "_")}`, readableCode(property.propertyType))
      : "",
    usage: readableCode(property.usageCategory),
    address: joinParts([address.doorNo, address.buildingName, address.street, address.locality?.name, address.city, address.pincode]),
  };
};

/* Both searches resolve to a list of formatted properties, or throw an Error with a displayable message.
   notFound marks the errors where adding a new property makes sense. */
const notFoundError = (message) => Object.assign(new Error(message), { notFound: true });

const searchPropertyServices = async (filters, tenantId, t, notFoundMessage) => {
  const response = await Digit.PTService.search({ tenantId, filters });
  const properties = (response?.Properties || []).filter(
    (property) => !filters.propertyIds || normalizeId(property?.propertyId) === normalizeId(filters.propertyIds)
  );
  if (!properties.length) throw notFoundError(notFoundMessage);

  const usable = properties.filter((property) => property?.status !== "INACTIVE");
  if (!usable.length) throw new Error("This property is inactive. Please use an active property");
  return usable.map((property) => formatProperty(property, t));
};

const searchById = async (propertyId, tenantId, t) => {
  if (tenantId === LUDHIANA_TENANT) return [await searchLudhiana(propertyId)];
  if (tenantId === BATHINDA_TENANT) return [await searchBathinda(propertyId)];
  return searchPropertyServices({ propertyIds: propertyId }, tenantId, t, NOT_FOUND);
};

const searchByMobile = (mobileNumber, tenantId, t) =>
  searchPropertyServices({ mobileNumber }, tenantId, t, "No property is linked to this mobile number in the selected city");

const getInitials = (name) => {
  const parts = String(name || "").trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "PR";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const CloseBtn = ({ onClick }) => (
  <div className="icon-bg-secondary" onClick={onClick}>
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFFFFF">
      <path d="M0 0h24v24H0V0z" fill="none" />
      <path d="M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12 19 6.41z" />
    </svg>
  </div>
);

const VerifiedProperty = ({ property, t }) => (
  <div style={{ marginTop: "16px" }}>
    <div className="digit-details-hero">
      <div className="digit-details-hero-left">
        <div className="digit-details-avatar">{getInitials(property.ownerName)}</div>
        <div className="digit-details-hero-meta">
          <div className="digit-details-name-row">
            <h2 className="digit-details-name">{property.ownerName || "NA"}</h2>
            <span className="digit-details-status-pill digit-details-status-pill--active">
              <span className="digit-details-status-dot" />
              {t("Verified")}
            </span>
          </div>
          <div className="digit-details-sub-row">
            <span className="digit-details-id-chip">
              {t("Property ID")}: {property.propertyId}
            </span>
            {property.mobileNumber && (
              <span>
                {t("Mobile Number")}: +91 {property.mobileNumber}
              </span>
            )}
          </div>
        </div>
      </div>
    </div>

    <div className="digit-details-card">
      <div className="digit-details-card-header">
        <h3 className="digit-details-card-title">{t("Property Details")}</h3>
      </div>
      <div className="digit-details-kv-grid digit-details-kv-grid--three">
        {[
          { label: t("Owner Name"), value: property.ownerName },
          { label: t("Land Area"), value: property.landArea },
          { label: t("Property Type"), value: property.propertyType },
          ...(property.usage ? [{ label: t("Usage"), value: property.usage }] : []),
          { label: t("Address"), value: property.address, full: true },
        ].map(({ label, value, full }) => (
          <div key={label} className={`digit-details-kv-item ${full ? "digit-details-kv-item--full" : ""}`}>
            <span className="digit-details-kv-label">{label}</span>
            <span className="digit-details-kv-value">{value || "NA"}</span>
          </div>
        ))}
      </div>
    </div>
  </div>
);

const PropertySelectModal = ({ properties, onSelect, onClose, t }) => {
  const textColumn = (Header, accessor) => ({ Header, accessor, disableSortBy: true, Cell: ({ value }) => value || "NA" });
  const columns = [
    textColumn(t("Property ID"), "propertyId"),
    textColumn(t("Owner Name"), "ownerName"),
    textColumn(t("Mobile Number"), "mobileNumber"),
    textColumn(t("Address"), "address"),
    textColumn(t("Property Type"), "propertyType"),
    {
      Header: "",
      id: "action",
      accessor: "propertyId",
      disableSortBy: true,
      Cell: ({ row }) => (
        <SubmitBar
          label={t("Select")}
          style={{ width: "auto", minWidth: "84px", height: "34px", padding: "0 14px", margin: 0 }}
          onSubmit={() => onSelect(row.original)}
        />
      ),
    },
  ];

  return (
    <Modal
      headerBarMain={<h1 className="heading-m">{t("Select Property")}</h1>}
      headerBarEnd={<CloseBtn onClick={onClose} />}
      formId="firenoc-property-select-modal"
      hideSubmit={true}
      popupStyles={{ width: "92%", maxWidth: "980px", padding: "20px" }}
    >
      <div style={{ maxHeight: "58vh", overflow: "auto", border: "1px solid #e2e8f0", borderRadius: "6px" }}>
        <Table
          className="customTable table-border-style"
          t={t}
          data={properties}
          columns={columns}
          getCellProps={() => ({ style: { whiteSpace: "normal", wordBreak: "break-word", verticalAlign: "middle", padding: "10px 12px" } })}
          disableSort={true}
          autoSort={false}
          manualPagination={false}
          isPaginationRequired={false}
        />
      </div>
    </Modal>
  );
};

const FireNOCPropertyIdSection = ({ t, Controller, control, errors, watch, setValue, trigger, currentStepData }) => {
  const cityCode = watch("cityName")?.code || "";
  const propertyId = watch("propertyId");
  const savedPropertyId = currentStepData?.propertyId;

  const [searchBy, setSearchBy] = useState(SEARCH_BY_ID);
  const [mobileNumber, setMobileNumber] = useState("");
  const [matches, setMatches] = useState([]);
  const hasExternalRecords = cityCode === LUDHIANA_TENANT || cityCode === BATHINDA_TENANT;
  const isMobileMode = !hasExternalRecords && searchBy.code === SEARCH_BY_MOBILE.code;

  // The result remembers which city + ID it belongs to, so editing either one makes it stale automatically
  const [result, setResult] = useState(null);
  const [isLoading, setIsLoading] = useState(false);
  const latestRequest = useRef(0);
  const verifiedKey = useRef(null);

  const getKey = (id) => `${cityCode}|${normalizeId(id)}`;
  const current = result?.key === getKey(propertyId) ? result : null;

  // A late response must not overwrite what the user has entered since
  const cancelSearch = () => {
    latestRequest.current += 1;
    setIsLoading(false);
    setMatches([]);
  };

  const clearSelection = () => {
    cancelSearch();
    verifiedKey.current = null;
    setResult(null);
    setValue("propertyId", "");
  };

  const selectProperty = (property) => {
    const key = getKey(property.propertyId);
    verifiedKey.current = key;
    setMatches([]);
    setValue("propertyId", property.propertyId);
    setResult({ key, property });
    trigger("propertyId");
  };

  // key: the propertyId form value the outcome belongs to (empty while searching by mobile number)
  const runSearch = async (key, search) => {
    const request = ++latestRequest.current;
    verifiedKey.current = null;
    setMatches([]);
    setResult(null);
    setIsLoading(true);
    try {
      const properties = await search();
      if (request !== latestRequest.current) return;
      if (properties.length === 1) selectProperty(properties[0]);
      else setMatches(properties);
    } catch (err) {
      if (request !== latestRequest.current) return;
      const message = err?.response?.data?.Errors?.[0]?.message || err?.message;
      setResult({ key, error: message || "Unable to verify the property. Please try again", notFound: err?.notFound });
    } finally {
      if (request === latestRequest.current) setIsLoading(false);
    }
  };

  const handleIdSearch = (value) => {
    const id = String(value || "").trim();
    const key = getKey(id);
    if (!id) return setResult({ key, error: "Please enter Property ID" });
    if (!cityCode) return setResult({ key, error: "Please select City/Town first" });
    return runSearch(key, () => searchById(id, cityCode, t));
  };

  const handleMobileSearch = () => {
    clearSelection();
    const key = getKey("");
    if (!/^[6-9]\d{9}$/.test(mobileNumber)) return setResult({ key, error: "Please enter a valid 10-digit mobile number" });
    if (!cityCode) return setResult({ key, error: "Please select City/Town first" });
    return runSearch(key, () => searchByMobile(mobileNumber, cityCode, t));
  };

  const handleSearch = () => (isMobileMode ? handleMobileSearch() : handleIdSearch(propertyId));

  // Runs before the saved ID lookup below, so it only cancels searches made for the previous city
  useEffect(() => {
    cancelSearch();
  }, [cityCode]);

  // Ignore responses that arrive after the section is hidden
  useEffect(() => () => { latestRequest.current += 1; }, []);

  // Coming back to this step or resuming a draft: verify the saved ID without asking for another click
  const autoSearched = useRef(false);
  useEffect(() => {
    if (autoSearched.current || !savedPropertyId || !cityCode || propertyId !== savedPropertyId) return;
    autoSearched.current = true;
    handleIdSearch(savedPropertyId);
  }, [savedPropertyId, cityCode, propertyId]);

  const validate = (value) => {
    if (value?.trim() && verifiedKey.current === getKey(value)) return true;
    if (isMobileMode) return t("Please search by mobile number and select a property");
    return value?.trim() ? t("Please search and verify the Property ID") : t("REQUIRED_FIELD");
  };

  const openAddProperty = () => {
    const path = window.location.href.includes("/employee/")
      ? "/digit-ui/employee/pt/new-application"
      : "/digit-ui/citizen/pt/property/create-application";
    // New tab, so the details already filled in this application are not lost
    window.open(path, "_blank");
  };

  const errorMessage = current?.error ? t(current.error) : !current?.property && !isLoading && errors?.propertyId?.message;

  return (
    <div className="employeeCard">
      <CardSectionHeader>{t("Property ID Details")}</CardSectionHeader>

      {!hasExternalRecords && (
        <LabelFieldPair>
          <CardLabel className="card-label-smaller">{t("Search Property By")}</CardLabel>
          <div className="field">
            <RadioButtons
              name="propertySearchBy"
              selectedOption={searchBy}
              onSelect={(option) => {
                setSearchBy(option);
                setMobileNumber("");
                clearSelection();
              }}
              options={[SEARCH_BY_ID, SEARCH_BY_MOBILE]}
              optionsKey="name"
              style={{ display: "flex", alignItems: "center", gap: "24px", flexWrap: "wrap", margin: 0 }}
              innerStyles={{ display: "inline-flex", alignItems: "center", gap: "8px", margin: 0 }}
            />
          </div>
        </LabelFieldPair>
      )}

      <LabelFieldPair>
        <CardLabel className="card-label-smaller">
          {isMobileMode ? t("Mobile Number") : t("Property ID")}
          <span className="requiredField">*</span>
        </CardLabel>
        <div className="field">
          <div style={{ display: "flex", gap: "16px", alignItems: "center" }}>
            <div
              style={{ flex: "1 1 auto", minWidth: 0 }}
              onKeyDown={(e) => {
                if (e.key !== "Enter") return;
                e.preventDefault(); // Enter should search, not submit the step
                if (!isLoading) handleSearch();
              }}
            >
              {isMobileMode && (
                <MobileNumber
                  value={mobileNumber}
                  fullWidth
                  style={{ marginBottom: 0, width: "100%" }}
                  onChange={(value) => {
                    setMobileNumber(value);
                    clearSelection();
                  }}
                />
              )}
              {/* Only hidden in mobile mode: unmounting would drop propertyId and its validation from the form */}
              <div style={isMobileMode ? { display: "none" } : undefined}>
                <Controller
                  control={control}
                  name="propertyId"
                  rules={{ validate }}
                  render={(props) => (
                    <TextInput
                      value={props.value}
                      onChange={(e) => {
                        cancelSearch();
                        props.onChange(e.target.value);
                      }}
                      style={{ marginBottom: 0 }}
                      placeholder={t("Enter Property ID")}
                    />
                  )}
                />
              </div>
            </div>
            <button
              className="submit-bar"
              type="button"
              disabled={isLoading}
              style={{ color: "white", width: "auto", minWidth: "110px", height: "40px", margin: 0, flexShrink: 0, opacity: isLoading ? 0.6 : 1 }}
              onClick={handleSearch}
            >
              {t("Search")}
            </button>
          </div>
          {errorMessage && <p style={{ color: "red", marginTop: "4px" }}>{errorMessage}</p>}
          {current?.notFound && (
            <button type="button" className="digit-details-btn digit-details-btn--danger" style={{ marginTop: "8px" }} onClick={openAddProperty}>
              {t("Add Property")}
            </button>
          )}
        </div>
      </LabelFieldPair>

      {isLoading && <Loader />}
      {current?.property && <VerifiedProperty property={current.property} t={t} />}
      {matches.length > 1 && <PropertySelectModal properties={matches} onSelect={selectProperty} onClose={() => setMatches([])} t={t} />}
    </div>
  );
};

export default FireNOCPropertyIdSection;
