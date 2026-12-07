import { CardLabelError, SubmitBar, TextInput, MobileNumber, Dropdown } from "@mseva/digit-ui-react-components";
import React from "react";
import { Controller, useForm } from "react-hook-form";

// Visual language shared with the PT application search page (components/SearchApplication.js).
// The outer card (border, radius, shadow) comes from pages/employee/Search.js.
const styles = {
  body: { padding: "20px 24px 8px 24px" },
  sectionTitle: { margin: 0, fontSize: "18px", fontWeight: 600, color: "#0b0c0c" },
  sectionHelp: { margin: "4px 0 20px 0", fontSize: "14px", color: "#505A5F" },
  grid: { display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))", gap: "4px 24px", alignItems: "start" },
  field: { minWidth: 0 },
  label: { display: "block", marginBottom: "6px", fontSize: "14px", fontWeight: 600, color: "#0b0c0c" },
  required: { color: "#d4351c", marginLeft: "2px" },
  error: { marginTop: "-8px", marginBottom: "8px" },
  actions: {
    display: "flex",
    justifyContent: "flex-end",
    alignItems: "center",
    gap: "12px",
    padding: "16px 24px",
    borderTop: "1px solid #eef0f4",
    backgroundColor: "#fafbfc",
    borderRadius: "0 0 12px 12px",
  },
  secondaryButton: {
    height: "40px",
    padding: "0 20px",
    borderRadius: "8px",
    border: "1px solid #d6d5d4",
    backgroundColor: "#ffffff",
    color: "#0b0c0c",
    fontSize: "16px",
    fontWeight: 500,
    cursor: "pointer",
  },
};

const PROPERTY_TYPE_MENU = [
  { code: "RESIDENTIAL", name: "RESIDENTIAL", i18nKey: "PROPERTYTAX_BILLING_SLAB_RESIDENTIAL", label: "PropertyType" },
  { code: "NONRESIDENTIAL.COMMERCIAL", name: "NONRESIDENTIAL.COMMERCIAL", i18nKey: "PROPERTYTAX_BILLING_SLAB_COMMERCIAL", label: "PropertyType" },
  { code: "NONRESIDENTIAL.INDUSTRIAL", name: "NONRESIDENTIAL.INDUSTRIAL", i18nKey: "PROPERTYTAX_BILLING_SLAB_INDUSTRIAL", label: "PropertyType" },
  { code: "NONRESIDENTIAL.INSTITUTIONAL", name: "NONRESIDENTIAL.INSTITUTIONAL", i18nKey: "PROPERTYTAX_BILLING_SLAB_INSTITUTIONAL", label: "PropertyType" },
  { code: "NONRESIDENTIAL.OTHERS", name: "NONRESIDENTIAL.OTHERS", i18nKey: "PROPERTYTAX_BILLING_SLAB_OTHERS", label: "PropertyType" },
];

const SearchPTID = ({ tenantId, t, onSubmit, onReset, searchBy, PTSearchFields, setSearchBy, payload }) => {
  const { register, control, handleSubmit, setValue, watch, getValues, formState } = useForm({
    defaultValues: payload,
  });
  const formValue = watch();
  const fields = PTSearchFields?.[searchBy] || {};
  const allCities = Digit.Hooks.pt.useTenants()?.sort((a, b) => a?.i18nKey?.localeCompare?.(b?.i18nKey));
  sessionStorage.removeItem("revalidateddone");

  const renderInput = (key, field) => {
    const validation = field?.validation || {};
    const placeholder = field?.placeHolder || field?.placeholder ? t(field?.placeHolder || field?.placeholder) : undefined;

    if (field?.type === "ulb") {
      return (
        <Controller
          name={key}
          control={control}
          defaultValue={payload?.tenantId}
          rules={field.validation}
          render={({ onChange, value }) => {
            const selectedOption = allCities?.find((city) => city.code === value?.code) || null;
            return (
              <Dropdown
                option={allCities}
                optionKey="i18nKey"
                selected={selectedOption}
                disable={true}
                select={(d) => {
                  Digit.LocalizationService.getLocale({
                    modules: [`rainmaker-${d?.code}`],
                    locale: Digit.StoreData.getCurrentLanguage(),
                    tenantId: d?.code,
                  });
                  onChange(d);
                  setValue("locality", null, { shouldDirty: true });
                }}
                t={t}
              />
            );
          }}
        />
      );
    }

    if (field?.type === "custom") {
      return (
        <Controller
          name={key}
          defaultValue={formValue?.[key]}
          rules={field.validation}
          control={control}
          render={(props) => (
            <field.customComponent
              selectLocality={(d) => props.onChange(d)}
              tenantId={formValue?.tenantId?.code || tenantId}
              selected={formValue?.[key]}
              {...field.customCompProps}
            />
          )}
        />
      );
    }

    if (field?.type === "number") {
      return (
        <MobileNumber
          name="mobileNumber"
          inputRef={register({ value: getValues(key), shouldUnregister: true, ...validation })}
          type="number"
          componentInFront={<div className="employee-card-input employee-card-input--front">+91</div>}
        />
      );
    }

    if (field?.type === "propertyType") {
      // Stored as the selected option object; Search.js reads propertyType.code on submit
      return (
        <Controller
          name={key}
          control={control}
          defaultValue={formValue?.[key]}
          rules={field.validation}
          render={({ onChange, value }) => (
            <Dropdown
              option={PROPERTY_TYPE_MENU}
              optionKey="i18nKey"
              selected={value}
              select={onChange}
              disable={false}
              t={t}
            />
          )}
        />
      );
    }

    return (
      <TextInput
        name={key}
        type={field?.type}
        placeholder={placeholder}
        inputRef={register({ value: getValues(key), shouldUnregister: true, ...validation })}
      />
    );
  };

  return (
    // Not "PropertySearchForm": that legacy class forces inner .field/.form-field to width 30% !important
    <form className="pt-property-search-form" onSubmit={handleSubmit(onSubmit)}>
      <div style={styles.body}>
        <h2 style={styles.sectionTitle}>{t("ES_COMMON_SEARCH")}</h2>
        <p style={styles.sectionHelp}>{t("Provide at least one parameter to search for an application")}</p>
        <div style={styles.grid}>
          {Object.keys(fields).map((key) => {
            const field = fields[key];
            return (
              <div key={key} style={styles.field}>
                <label style={styles.label}>
                  {t(field?.label)}
                  {field?.validation?.required ? <span style={styles.required}>*</span> : null}
                </label>
                {renderInput(key, field)}
                {formState?.errors?.[key]?.message ? (
                  <CardLabelError style={styles.error}>{t(formState.errors[key].message)}</CardLabelError>
                ) : null}
              </div>
            );
          })}
        </div>
      </div>
      <div style={styles.actions}>
        <button type="button" style={styles.secondaryButton} onClick={() => onReset({})}>
          {t("ES_COMMON_CLEAR_ALL")}
        </button>
        <SubmitBar label={t("ES_COMMON_SEARCH")} submit />
      </div>
    </form>
  );
};

export default SearchPTID;
