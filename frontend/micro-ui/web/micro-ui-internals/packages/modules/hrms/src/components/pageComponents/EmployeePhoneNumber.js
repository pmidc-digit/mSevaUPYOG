import React, { useEffect, useState } from "react";
import { LabelFieldPair, CardLabel, TextInput, CardLabelError } from "@mseva/digit-ui-react-components";
import { useLocation } from "react-router-dom";

const SelectEmployeePhoneNumber = ({ t, config, onSelect, formData = {}, userType, register, errors }) => {
  const { pathname: url } = useLocation();
  const [iserror, setError] = useState(false);
  const tenantId = Digit.ULBService.getCurrentTenantId();
  const isEdit = url.includes("/edit/");
  const isStateLevelTenant = tenantId === "pb.punjab";
  const isPhoneDisabled = !isEdit && isStateLevelTenant && !formData?.SelectEmployeeUlb?.code;
  const mobileVal = formData?.[config.key]?.mobileNumber || "";

  useEffect(() => {
    if (!mobileVal) {
      setError(false);
    }
  }, [mobileVal]);
  let isMobile = window.Digit.Utils.browser.isMobile();
  const inputs = [
    {
      label: t("HR_MOB_NO_LABEL"),
      isMandatory: true,
      type: "text",
      name: "mobileNumber",
      placeHolder: "HR_MOB_NO_PLACEHOLDER",
      populators: {
        validation: {
          required: true,
          pattern: /^[6-9]\d{9}$/,
        },
        componentInFront: <div className="employee-card-input employee-card-input--front">+91</div>,
        error: t("CORE_COMMON_MOBILE_ERROR"),
      },
    },
  ];

  function setValue(value, input) {
    onSelect(config.key, { ...formData[config.key], [input]: value });
  }
  function validate(value, input) {
    setError(!input.populators.validation.pattern.test(value));
  }

  return (
    <div>
      {inputs?.map((input, index) => (
        <React.Fragment key={index}>
          <LabelFieldPair>
            <CardLabel className="card-label-smaller hrms-text-transform-none">
              {t(input.label)}
              {input.isMandatory ? <span className="hrms-emp-mapping__required-asterisk"> * </span> : null}
            </CardLabel>

            <div className="field hrms-flex hrms-flex--center">
              {/* <div className="employee-card-input employee-card-input--front">+91</div> */}
              <TextInput
                key={input.name}
                value={formData?.[config.key]?.[input.name] || ""}
                onChange={(e) => setValue(e.target.value, input.name, validate(e.target.value, input))}
                disabled={isPhoneDisabled}
                disable={isPhoneDisabled}
                placeholder={t(input.placeHolder)}
                defaultValue={undefined}
                onBlur={(e) => {
                  if (!isPhoneDisabled) validate(e.target.value, input);
                }}
                {...input.validation}
              />
            </div>

           
          </LabelFieldPair>
           {iserror ? (
              <CardLabelError className="error-label">{t(input.populators.error)}</CardLabelError>
            ) : (
              <span className="hint-label">{/* {t("ERR_HRMS_INVALID_MOB_NO")} */}</span>
            )}
        </React.Fragment>
      ))}
    </div>
  );
};

export default SelectEmployeePhoneNumber;
