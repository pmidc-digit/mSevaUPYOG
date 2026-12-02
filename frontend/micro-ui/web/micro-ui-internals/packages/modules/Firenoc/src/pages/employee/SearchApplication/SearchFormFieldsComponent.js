import React from "react";
import { DatePicker, Dropdown } from "@mseva/digit-ui-react-components";
import { Controller, useFormContext } from "react-hook-form";
import { useTranslation } from "react-i18next";

const statusOptions = [
  { code: "INITIATED", i18nKey: "FIRENOC_INITIATED" },
  { code: "APPLIED", i18nKey: "FIRENOC_APPLIED" },
  { code: "APPROVED", i18nKey: "FIRENOC_APPROVED" },
  { code: "PENDINGPAYMENT", i18nKey: "FIRENOC_PENDINGPAYMENT" },
  { code: "DOCUMENTVERIFY", i18nKey: "FIRENOC_DOCUMENTVERIFY" },
  { code: "FIELDINSPECTION", i18nKey: "FIRENOC_FIELDINSPECTION" },
  { code: "PENDINGAPPROVAL", i18nKey: "FIRENOC_PENDINGAPPROVAL" },
  { code: "REJECTED", i18nKey: "FIRENOC_REJECTED" },
  { code: "CANCELLED", i18nKey: "FIRENOC_CANCELLED" },
  { code: "CITIZENACTIONREQUIRED", i18nKey: "FIRENOC_CITIZENACTIONREQUIRED" },
];

const areaTypeOptions = [
  { code: "Urban", i18nKey: "Urban" },
  { code: "Rural", i18nKey: "Rural" },
];

const nocTypeOptions = [
  { code: "NEW", i18nKey: "New" },
  { code: "RENEWAL", i18nKey: "Renewal" },
];

/* Same look as the HRMS "unified card" search form (hrms/src/components/inbox/DesktopInbox.js). */
const formStyles = `
  .fnoc-unified-card {
    display: flex;
    flex-direction: column;
    gap: 14px;
    width: 100%;
    box-sizing: border-box;
  }
  .fnoc-unified-row {
    display: grid;
    gap: 12px;
    align-items: start;
    width: 100%;
  }
  .fnoc-unified-row--filters {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    padding-bottom: 14px;
    border-bottom: 1px solid #eef2f7;
  }
  .fnoc-unified-row--search {
    grid-template-columns: repeat(4, minmax(0, 1fr)) auto;
  }
  .fnoc-unified-field {
    display: flex;
    flex-direction: column;
    min-width: 0;
  }
  .fnoc-unified-label {
    margin: 0 0 6px 0;
    font-size: 0.8rem;
    font-weight: 700;
    line-height: 18px;
    color: #1e3a8a;
  }
  .fnoc-unified-error {
    margin-top: 4px;
    font-size: 0.75rem;
    color: #b91c1c;
  }

  /* Text inputs + date inputs */
  .fnoc-unified-card .fnoc-unified-input,
  .fnoc-unified-card .employee-card-input {
    box-sizing: border-box !important;
    width: 100% !important;
    height: 42px !important;
    min-height: 42px !important;
    max-height: 42px !important;
    margin: 0 !important;
    padding: 0 12px !important;
    border: 1px solid #c6d4e5 !important;
    border-radius: 8px !important;
    background: #ffffff !important;
    color: #0b0c0c !important;
    font: inherit;
    font-size: 0.88rem !important;
    outline: none !important;
  }
  .fnoc-unified-card .fnoc-unified-input:focus,
  .fnoc-unified-card .employee-card-input:focus {
    border-color: #1d4ed8 !important;
  }
  .fnoc-unified-card .fnoc-unified-input::placeholder { color: #64748b; }

  /* +91 mobile prefix */
  .fnoc-unified-phone-wrap {
    display: flex;
    align-items: center;
    width: 100%;
    height: 42px;
  }
  .fnoc-unified-phone-prefix {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    box-sizing: border-box;
    height: 42px;
    padding: 0 10px;
    border: 1px solid #c6d4e5;
    border-right: none;
    border-radius: 8px 0 0 8px;
    background: #f8fafc;
    color: #475569;
    font-size: 0.84rem;
    font-weight: 600;
  }
  .fnoc-unified-card .fnoc-unified-phone-input { border-radius: 0 8px 8px 0 !important; }

  /* Dropdowns */
  .fnoc-unified-card .select-wrap {
    width: 100% !important;
    margin: 0 !important;
    padding: 0 !important;
  }
  .fnoc-unified-card .select,
  .fnoc-unified-card .select-active {
    display: flex !important;
    align-items: center !important;
    box-sizing: border-box !important;
    width: 100% !important;
    min-width: 0 !important;
    height: 42px !important;
    min-height: 42px !important;
    max-height: 42px !important;
    margin: 0 !important;
    padding-top: 0 !important;
    padding-bottom: 0 !important;
    border: 1px solid #c6d4e5 !important;
    border-radius: 8px !important;
    background: #ffffff !important;
  }
  .fnoc-unified-card .select-active { border-color: #1d4ed8 !important; }
  .fnoc-unified-card .select input,
  .fnoc-unified-card .select-active input {
    height: 100% !important;
    min-height: 0 !important;
    margin: 0 !important;
    padding-top: 0 !important;
    padding-bottom: 0 !important;
    border: none !important;
    box-shadow: none !important;
    background: transparent !important;
  }

  /* Search / Clear */
  .fnoc-unified-actions {
    display: flex;
    flex: 0 0 auto;
    align-items: center;
    gap: 8px;
    padding-top: 24px;
  }
  .fnoc-unified-actions .pt-new-inbox-search-button,
  .fnoc-unified-actions .pt-new-inbox-clear-button {
    height: 42px !important;
    min-height: 42px !important;
    white-space: nowrap;
  }

  @media (max-width: 1100px) {
    .fnoc-unified-row--filters,
    .fnoc-unified-row--search { grid-template-columns: repeat(2, minmax(0, 1fr)); }
    .fnoc-unified-actions { grid-column: 1 / -1; justify-content: flex-end; padding-top: 0; }
  }
  @media (max-width: 640px) {
    .fnoc-unified-row--filters,
    .fnoc-unified-row--search { grid-template-columns: minmax(0, 1fr); }
    .fnoc-unified-actions { flex-direction: column-reverse; align-items: stretch; }
  }
`;

const SearchFormFieldsComponent = (props) => {
  const { register, control, getValues, setValue, reset, formState } = useFormContext();
  const { t } = useTranslation();
  const user = Digit.UserService.getUser().info;

  const tr = (key, fallback) => {
    const value = t(key);
    return value && value !== key ? value : fallback;
  };

  const clearAll = () => {
    reset({
      applicationNo: "",
      mobileNumber: "",
      fireNOCNumber: "",
      status: "",
      fromDate: "",
      toDate: "",
      areaType: "",
      fireNOCType: "",
      offset: 0,
      limit: 10,
      sortBy: "createdTime",
      sortOrder: "DESC",
      isSubmitSuccessful: "false",
    });
    setValue("offset", getValues("offset") - getValues("limit"));
    props?.onSubmit(
      {
        offset: 0,
        limit: 10,
        sortBy: "createdTime",
        sortOrder: "DESC",
        mobileNumber: user?.mobileNumber,
      },
      true
    );
    if (props?.isMobileView) props.closeMobilePopupModal();
  };

  const renderDropdown = (name, options, placeholderKey, placeholderFallback) => (
    <Controller
      control={control}
      name={name}
      render={(field) => (
        <Dropdown
          selected={field.value}
          select={field.onChange}
          onBlur={field.onBlur}
          option={options}
          optionKey="i18nKey"
          t={t}
          placeholder={tr(placeholderKey, placeholderFallback)}
        />
      )}
    />
  );

  return (
    <div className="fnoc-unified-card">
      <style>{formStyles}</style>

      <div className="fnoc-unified-row fnoc-unified-row--filters">
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_APPLICATION_STATUS")}</label>
          {renderDropdown("status", statusOptions, "NOC_SELECT_STATUS_PLACEHOLDER", "Select Status")}
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_TYPE")}</label>
          {renderDropdown("fireNOCType", nocTypeOptions, "NOC_SELECT_NOC_TYPE_PLACEHOLDER", "Select NOC Type")}
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_AREA_TYPE")}</label>
          {renderDropdown("areaType", areaTypeOptions, "NOC_SELECT_AREA_TYPE_PLACEHOLDER", "Select Area Type")}
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_FROM_DATE_LABEL")}</label>
          <Controller render={(field) => <DatePicker date={field.value} onChange={field.onChange} />} name="fromDate" control={control} />
        </div>
      </div>

      <div className="fnoc-unified-row fnoc-unified-row--search">
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_TO_DATE_LABEL")}</label>
          <Controller render={(field) => <DatePicker date={field.value} onChange={field.onChange} />} name="toDate" control={control} />
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_APPLICATION_NUMBER")}</label>
          <input
            type="text"
            name="applicationNo"
            ref={register({})}
            className="fnoc-unified-input"
            placeholder={tr("NOC_ENTER_APPLICATION_NO_PLACEHOLDER", "Enter Application No.")}
          />
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_FIRENOC_NO_LABEL")}</label>
          <input
            type="text"
            name="fireNOCNumber"
            ref={register({})}
            className="fnoc-unified-input"
            placeholder={tr("NOC_ENTER_FIRENOC_NO_PLACEHOLDER", "Enter Fire NOC No.")}
          />
        </div>
        <div className="fnoc-unified-field">
          <label className="fnoc-unified-label">{t("NOC_APPLICANT_MOBILE_NO_LABEL")}</label>
          <div className="fnoc-unified-phone-wrap">
            <span className="fnoc-unified-phone-prefix">+91</span>
            <input
              type="tel"
              inputMode="numeric"
              maxLength={10}
              name="mobileNumber"
              ref={register({
                pattern: { value: /^[6-9][0-9]{9}$/, message: t("CORE_COMMON_MOBILE_ERROR") },
              })}
              onInput={(e) => {
                e.target.value = e.target.value.replace(/\D/g, "");
              }}
              className="fnoc-unified-input fnoc-unified-phone-input"
              placeholder={tr("NOC_ENTER_MOBILE_NO_PLACEHOLDER", "Enter Phone Number")}
            />
          </div>
          {formState?.errors?.mobileNumber?.message && <span className="fnoc-unified-error">{formState.errors.mobileNumber.message}</span>}
        </div>

        <div className="fnoc-unified-actions">
          <button type="submit" className="pt-new-inbox-search-button">
            {t("ES_COMMON_SEARCH")}
          </button>
          <button type="button" className="pt-new-inbox-clear-button" onClick={clearAll}>
            {tr("HR_COMMON_CLEAR_SEARCH", "Clear Search")}
          </button>
        </div>
      </div>
    </div>
  );
};

export default SearchFormFieldsComponent;
