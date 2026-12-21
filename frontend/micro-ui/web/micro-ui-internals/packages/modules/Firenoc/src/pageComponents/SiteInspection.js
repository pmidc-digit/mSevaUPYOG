import React, { useState, useEffect } from "react";
import { CardLabel, LabelFieldPair, Dropdown, TextInput, DatePicker, CardSectionHeader, CardSubHeader , DeleteIcon, ImageUploadHandler, SubmitBar } from "@mseva/digit-ui-react-components";
import { useForm, Controller } from "react-hook-form";
import { useTranslation } from "react-i18next";
import _ from "lodash";
import { useLocation } from "react-router-dom";
import SelectNDCDocuments from "../components/ChallanDocuments";


const createUnitDetails = () => ({
    InspectionDate: "",
    InspectionTime: "",
    Checklist: [],
    Documents: [],
    key: Date.now(),
});

export const SiteInspection = ({ siteImages, setSiteImages, customOpen }) => {
    const { t } = useTranslation();
    const { pathname } = useLocation();
    const isEditScreen = pathname.includes("/modify-application/");
    const tenantId = Digit.ULBService.getCurrentTenantId();
    const stateId = Digit.ULBService.getStateId();
    const [error, setError] = useState(null);
    const { data: docData, isLoading } = Digit.Hooks.useCustomMDMS(stateId, "FieldInspection", [{ name: "Documents" }]);
    
    const handleUpload = (key, ids) => {
        setSiteImages(ids)
    }

    return (
        <div>
            <React.Fragment>
                <CardSubHeader style={{ marginBottom: "16px", marginTop: "32px" }}>{t("SITE_INPECTION_IMAGES")}</CardSubHeader>                               
                <div style={{ marginTop: "20px" }}>
                    <SelectNDCDocuments
                        t={t}
                        config={{ key: "documents" }}
                        onSelect={handleUpload}
                        userType="CITIZEN"
                        formData={{ documents: siteImages }}
                        setError={setError}
                        error={error}
                        clearErrors={() => { }}
                        formState={{}}
                        data={docData}
                        isLoading={isLoading}
                        customOpen={customOpen}
                    />
                </div>

            </React.Fragment>            
        </div>
    );
};