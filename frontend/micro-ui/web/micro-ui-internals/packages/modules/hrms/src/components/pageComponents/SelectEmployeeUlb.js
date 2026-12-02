import React, { useEffect, useMemo, useState } from "react";
import { CardLabel, Dropdown, LabelFieldPair } from "@mseva/digit-ui-react-components";

const SelectEmployeeUlb = ({ t, config, onSelect, formData = {} }) => {
  const currentTenantId = Digit.ULBService.getCurrentTenantId();
  const isStateLevelTenant = currentTenantId === "pb.punjab";
  const storedTenantIds = useMemo(() => Digit.SessionStorage.get("HRMS_TENANTS"), []);
  const { data: tenantsData } = Digit.Hooks.useTenants();

  const mappedTenantOptions = useMemo(() => {
    const list = tenantsData && tenantsData.length > 0 ? tenantsData : storedTenantIds || [];
    return [...list]
      .sort((x, y) => x?.name?.localeCompare(y?.name))
      .map((city) => ({
        ...city,
        i18text: Digit.Utils.locale.getCityLocale(city.code) || city.name || city.code,
      }));
  }, [tenantsData, storedTenantIds]);

  const [selectedUlb, setSelectedUlb] = useState(() => {
    if (formData?.SelectEmployeeUlb?.code) return formData.SelectEmployeeUlb;
    if (!isStateLevelTenant && currentTenantId) {
      return {
        code: currentTenantId,
        i18text: Digit.Utils.locale.getCityLocale(currentTenantId) || currentTenantId,
      };
    }
    return null;
  });

  useEffect(() => {
    if (!isStateLevelTenant && currentTenantId && mappedTenantOptions.length > 0) {
      const matching = mappedTenantOptions.find((ele) => ele.code === currentTenantId);
      if (matching && (!selectedUlb || selectedUlb.code !== matching.code || !selectedUlb.name)) {
        setSelectedUlb(matching);
      }
    }
  }, [isStateLevelTenant, currentTenantId, mappedTenantOptions]);

  useEffect(() => {
    onSelect(config.key, selectedUlb || null);
  }, [selectedUlb]);

  const ulbLabel =
    t("HR_ULB_LABEL") !== "HR_ULB_LABEL"
      ? t("HR_ULB_LABEL")
      : t("HR_CITY_LABEL") !== "HR_CITY_LABEL"
      ? t("HR_CITY_LABEL")
      : "ULB";

  const handleSelectUlb = (val) => {
    const prevCode = selectedUlb?.code;
    setSelectedUlb(val);
    if (isStateLevelTenant && val?.code !== prevCode) {
      onSelect("SelectEmployeePhoneNumber", {
        ...(formData?.SelectEmployeePhoneNumber || {}),
        mobileNumber: "",
      });
    }
  };

  return (
    <LabelFieldPair>
      <CardLabel className="card-label-smaller hrms-text-transform-none">
        {ulbLabel}
        <span className="hrms-emp-mapping__required-asterisk"> * </span>
      </CardLabel>
      <Dropdown
        className="form-field"
        selected={selectedUlb}
        option={mappedTenantOptions}
        select={handleSelectUlb}
        optionKey="i18text"
        placeholder={t("Select")}
        disable={!isStateLevelTenant}
        t={t}
      />
    </LabelFieldPair>
  );
};

export default SelectEmployeeUlb;
