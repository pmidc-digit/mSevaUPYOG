import React from "react";
import { useTranslation } from "react-i18next";
import { EmployeeModuleCard, PersonIcon } from "@mseva/digit-ui-react-components";

/**
 * Transfer & Appointment Employee Dashboard Card
 */
const TransferAppointmentCard = () => {
  const { t } = useTranslation();

  const propsForModuleCard = {
    Icon: <PersonIcon />,
    moduleName: t("MODULE_TRANSFER_APPOINTMENT") || "Transfer & Appointment",
    kpis: [],
    links: [
      {
        label: t("JUR_MANAGEMENT_TITLE") || "Jurisdiction Management",
        link: "/digit-ui/employee/transferAppointment/jurisdiction",
      },
      {
        label: t("HR_POWER_DELEGATION") !== "HR_POWER_DELEGATION" ? t("HR_POWER_DELEGATION") : "Power Delegation",
        link: "/digit-ui/employee/transferAppointment/powerDelegation",
      },
      {
        label: t("TA_WORKFLOW_CUSTOMIZATION") !== "TA_WORKFLOW_CUSTOMIZATION" ? t("TA_WORKFLOW_CUSTOMIZATION") : "Workflow Customization",
        link: "/digit-ui/employee/transferAppointment/workflowCustomization",
      },
    ],
  };

  return <EmployeeModuleCard {...propsForModuleCard} />;
};

export default TransferAppointmentCard;

