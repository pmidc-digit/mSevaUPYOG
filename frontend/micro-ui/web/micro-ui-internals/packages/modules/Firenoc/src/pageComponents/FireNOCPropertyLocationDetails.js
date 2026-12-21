import React, { useMemo } from "react";
import {
  LabelFieldPair,
  TextInput,
  CardLabel,
  Dropdown,
  CardSectionHeader,
  CitizenInfoLabel,
} from "@mseva/digit-ui-react-components";

const twoColRow = { display: "flex", gap: "24px", flexWrap: "wrap" };
const colItem = { flex: 1, minWidth: "250px" };

const areaTypeOptions = [
  { code: "URBAN", name: "Urban" },
  { code: "RURAL", name: "Rural" },
];

const FireNOCPropertyLocationDetails = (_props) => {
  const { t, Controller, control, setValue, errors, watch } = _props;
  const stateId = Digit.ULBService.getStateId();

  // Fetch fire stations from MDMS
  const { data: fireStationData } = Digit.Hooks.useCustomMDMS(stateId, "firenoc", [{ name: "FireStations" }], {
    select: (d) => d?.firenoc?.FireStations?.filter((s) => s.active) || [],
  });

  // Fetch all tenants
  const allCities = Digit.Hooks.noc.useTenants();

  // Watch cascading form values
  const areaType = watch("areaType");
  const selectedDistrict = watch("districtName");
  const selectedCity = watch("cityName");

  // Eligible tenants = those that have a fire station
  const eligibleTenants = useMemo(() => {
    const fullCitiesList = Digit.SessionStorage.get("initData")?.tenants || allCities || [];
    if (!fullCitiesList?.length || !fireStationData?.length) return [];
    
    const stationTenantIds = new Set();
    fireStationData.forEach((s) => {
      if (s.active) {
        if (s.baseTenantId) stationTenantIds.add(s.baseTenantId);
        if (Array.isArray(s.ulb)) {
          s.ulb.forEach((u) => {
            if (u.code) stationTenantIds.add(u.code);
          });
        }
      }
    });

    return fullCitiesList.filter((t) => stationTenantIds.has(t.code));
  }, [allCities, fireStationData]);

  // District options from eligible tenants
  const districtOptions = useMemo(() => {
    if (!eligibleTenants?.length) return [];
    const seen = new Set();
    const list = eligibleTenants.reduce((acc, tenant) => {
      const distCode = tenant?.city?.districtTenantCode;
      const distName = tenant?.city?.districtName;
      if (distCode && !seen.has(distCode)) {
        seen.add(distCode);
        acc.push({ code: distCode, name: distName || distCode });
      }
      return acc;
    }, []);
    return list.sort((a, b) => a.name.localeCompare(b.name));
  }, [eligibleTenants]);

  // City options based on selected district
  const cityOptions = useMemo(() => {
    if (!eligibleTenants?.length || !selectedDistrict?.code) return [];
    const list = eligibleTenants
      .filter((t) => t?.city?.districtTenantCode === selectedDistrict.code)
      .map((t) => ({ code: t.code, name: t.name || t.code }));
    return list.sort((a, b) => a.name.localeCompare(b.name));
  }, [eligibleTenants, selectedDistrict]);

  // Fetch mohalla/localities based on selected city
  const { data: fetchedLocalities } = Digit.Hooks.useBoundaryLocalities(
    selectedCity?.code || stateId,
    "revenue",
    { enabled: !!selectedCity?.code },
    t
  );

  const isUrban = areaType?.code === "URBAN";
  const isRural = areaType?.code === "RURAL";

  // Cascading reset handlers
  const handleAreaTypeChange = (val, onChange) => {
    onChange(val);
    setValue("districtName", null);
    setValue("cityName", null);
    setValue("mohalla", null);
    setValue("villageName", "");
  };

  const handleDistrictChange = (val, onChange) => {
    onChange(val);
    setValue("cityName", null);
    setValue("mohalla", null);
    setValue("villageName", "");
  };

  const handleCityChange = (val, onChange) => {
    onChange(val);
    setValue("mohalla", null);
    setValue("villageName", "");
    // Auto-set fire station for selected city/tehsil
    if (fireStationData?.length && val?.code) {
      const station = fireStationData.find(
        (s) => s.baseTenantId === val.code || (Array.isArray(s.ulb) && s.ulb.some((u) => u.code === val.code))
      );
      if (station) setValue("fireStationId", station.code);
    }
  };

  return (
    <React.Fragment>
      <CitizenInfoLabel
        info={t("Note")}
        text={t("Property ID is mandatory for Urban Commercial properties.")}
        style={{ margin: "0 0 16px 0", maxWidth: "100%" }}
      />
      <CardSectionHeader>{t("Property Location Details")}</CardSectionHeader>

      {/* Row 1: Area Type + District Name */}
      <div style={twoColRow}>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("Area Type")}<span className="requiredField">*</span></CardLabel>
          <div className="field">
            <Controller control={control} name="areaType" rules={{ required: t("REQUIRED_FIELD") }}
              render={(props) => (
                <Dropdown className="form-field" select={(val) => handleAreaTypeChange(val, props.onChange)} selected={props.value} option={areaTypeOptions} optionKey="name" t={t} placeholder={t("Select Area Type")} />
              )}
            />
            {errors?.areaType && <p style={{ color: "red", marginTop: "4px" }}>{errors.areaType.message}</p>}
          </div>
        </LabelFieldPair>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("District Name")}<span className="requiredField">*</span></CardLabel>
          <div className="field">
            <Controller control={control} name="districtName" rules={{ required: t("REQUIRED_FIELD") }}
              render={(props) => (
                <Dropdown className="form-field" select={(val) => handleDistrictChange(val, props.onChange)} selected={props.value} option={districtOptions} optionKey="name" t={t} placeholder={t("Select District")} disable={!areaType} />
              )}
            />
            {errors?.districtName && <p style={{ color: "red", marginTop: "4px" }}>{errors.districtName.message}</p>}
          </div>
        </LabelFieldPair>
      </div>

      {/* Urban: City/Town + Mohalla */}
      {isUrban && (
        <div style={twoColRow}>
          <LabelFieldPair style={colItem}>
            <CardLabel className="card-label-smaller">{t("City/Town")}<span className="requiredField">*</span></CardLabel>
            <div className="field">
              <Controller control={control} name="cityName" rules={{ required: isUrban ? t("REQUIRED_FIELD") : false }}
                render={(props) => (
                  <Dropdown className="form-field" select={(val) => handleCityChange(val, props.onChange)} selected={props.value} option={cityOptions} optionKey="name" t={t} placeholder={t("Select City/Town")} />
                )}
              />
              {errors?.cityName && <p style={{ color: "red", marginTop: "4px" }}>{errors.cityName.message}</p>}
            </div>
          </LabelFieldPair>
          <LabelFieldPair style={colItem}>
            <CardLabel className="card-label-smaller">{t("Mohalla")}<span className="requiredField">*</span></CardLabel>
            <div className="field">
              <Controller control={control} name="mohalla" rules={{ required: isUrban ? t("REQUIRED_FIELD") : false }}
                render={(props) => (
                  <Dropdown className="form-field" select={props.onChange} selected={props.value} option={fetchedLocalities || []} optionKey="i18nkey" t={t} placeholder={t("Select Mohalla")} />
                )}
              />
              {errors?.mohalla && <p style={{ color: "red", marginTop: "4px" }}>{errors.mohalla.message}</p>}
            </div>
          </LabelFieldPair>
        </div>
      )}

      {/* Rural: Tehsil + Village Name */}
      {isRural && (
        <div style={twoColRow}>
          <LabelFieldPair style={colItem}>
            <CardLabel className="card-label-smaller">{t("Tehsil")}<span className="requiredField">*</span></CardLabel>
            <div className="field">
              <Controller control={control} name="cityName" rules={{ required: isRural ? t("REQUIRED_FIELD") : false }}
                render={(props) => (
                  <Dropdown className="form-field" select={(val) => handleCityChange(val, props.onChange)} selected={props.value} option={cityOptions} optionKey="name" t={t} placeholder={t("Select Tehsil")} />
                )}
              />
              {errors?.cityName && <p style={{ color: "red", marginTop: "4px" }}>{errors.cityName.message}</p>}
            </div>
          </LabelFieldPair>
          <LabelFieldPair style={colItem}>
            <CardLabel className="card-label-smaller">{t("Village Name")}<span className="requiredField">*</span></CardLabel>
            <div className="field">
              <Controller control={control} name="villageName" rules={{ required: isRural ? t("REQUIRED_FIELD") : false }}
                render={(props) => (
                  <TextInput value={props.value} onChange={(e) => props.onChange(e.target.value)} placeholder={t("Enter Village Name")} />
                )}
              />
              {errors?.villageName && <p style={{ color: "red", marginTop: "4px" }}>{errors.villageName.message}</p>}
            </div>
          </LabelFieldPair>
        </div>
      )}

      {/* Row 2: Plot/Survey No + Pincode */}
      <div style={twoColRow}>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("Plot/Survey No.")}</CardLabel>
          <div className="field">
            <Controller control={control} name="plotSurveyNo"
              render={(props) => (
                <TextInput value={props.value} onChange={(e) => props.onChange(e.target.value)} placeholder={t("Enter Plot/Survey No.")} />
              )}
            />
          </div>
        </LabelFieldPair>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("Pincode")}</CardLabel>
          <div className="field">
            <Controller control={control} name="pincode"
              rules={{ pattern: { value: /^[0-9]{6}$/, message: t("INVALID_PINCODE") } }}
              render={(props) => (
                <TextInput value={props.value} onChange={(e) => props.onChange(e.target.value)} placeholder={t("Enter Pincode")} />
              )}
            />
            {errors?.pincode && <p style={{ color: "red", marginTop: "4px" }}>{errors.pincode.message}</p>}
          </div>
        </LabelFieldPair>
      </div>

      {/* Row 3: Street Name + Landmark Name */}
      <div style={twoColRow}>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("Street Name")}<span className="requiredField">*</span></CardLabel>
          <div className="field">
            <Controller control={control} name="streetName"
              rules={{
                required: t("REQUIRED_FIELD"),
                maxLength: { value: 190, message: t("Street Name should not exceed 190 characters") },
              }}
              render={(props) => (
                <TextInput value={props.value} onChange={(e) => props.onChange(e.target.value)} placeholder={t("Enter Street Name")} />
              )}
            />
            {errors?.streetName && <p style={{ color: "red", marginTop: "4px" }}>{errors.streetName.message}</p>}
          </div>
        </LabelFieldPair>
        <LabelFieldPair style={colItem}>
          <CardLabel className="card-label-smaller">{t("Landmark Name")}</CardLabel>
          <div className="field">
            <Controller control={control} name="landmarkName"
              render={(props) => (
                <TextInput value={props.value} onChange={(e) => props.onChange(e.target.value)} placeholder={t("Enter Landmark")} />
              )}
            />
          </div>
        </LabelFieldPair>
      </div>
    </React.Fragment>
  );
};

export default FireNOCPropertyLocationDetails;
