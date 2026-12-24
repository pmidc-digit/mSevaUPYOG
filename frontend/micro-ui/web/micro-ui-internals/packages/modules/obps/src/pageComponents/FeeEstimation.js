import React, { useEffect, useState, useMemo } from "react";
import { fromUnixTime, format } from "date-fns";
import {
    TextInput,
    Header,
    Toast,
    Card,
    StatusTable,
    Row,
    Loader,
    Menu,
    PDFSvg,
    SubmitBar,
    LinkButton,
    ActionBar,
    CheckBox,
    MultiLink,
    CardText,
    CardSubHeader,
    CardLabel,
    OTPInput,
    TextArea,
    UploadFile,
    CardHeader,
    Table
} from "@mseva/digit-ui-react-components";
import Timeline from "../components/Timeline";
import { useTranslation } from "react-i18next";
import { amountToWords, scrutinyDetailsData } from "../utils";
import { Controller, useForm, useWatch } from "react-hook-form";
import { Link, useHistory } from "react-router-dom";
import { PayTwoTable } from "./PayTwoTable";
import { FeeHistoryTable } from "./FeeHistoryTable";
import { buildFeeHistoryByTax } from "../utils";
import { PayTwoTableRegular } from "./PayTwoTableRegular";
import OBPSPaymentHistory from "../../../templates/ApplicationDetails/components/OBPSPaymentHistory";

const thStyle = {
    border: "1px solid #ddd",
    padding: "12px 16px",
    background: "#f4f4f4",
    textAlign: "left",
    verticalAlign: "top",
    fontWeight: "600",
};

const tdStyle = {
    borderTop: "1px solid #ddd",
    padding: "12px 16px",
    textAlign: "left",
    verticalAlign: "middle",
};

const FeeEstimation = ({
    currentStepData,
    edcrDetails,
    development = "0",
    otherCharges = "0",
    lessAdjusment = "0",
    labourCess,
    gaushalaFees,
    malbafees,
    waterCharges,
    adjustedAmounts,
    setAdjustedAmounts,
    disable = false,
    hidePayTwo = false,
    collectionData = null,
    actions = []
}) => {
    const [showToast, setShowToast] = useState(null);
    const [isDisabled, setIsDisabled] = useState();
    const { t } = useTranslation();
    const stateCode = Digit.ULBService.getStateId();
    const isMobile = window.Digit.Utils.browser.isMobile();

    const [isLoading, setIsLoading] = useState(false);
    const [BPA, setBPA] = useState({ ...(currentStepData?.createdResponse || {}) })
    // const [recalculate, setRecalculate] = useState(false);
    const [sanctionFeeData, setSanctionFeeData] = useState(adjustedAmounts || []);


    const closeToast = () => {
        setShowToast(null);
    };

    const isCitizen = window.location.href.includes("citizen");
    const isEmployee = window.location.href.includes("employee");
    const isNewConstructionPage = window.location.href.includes("bpa/building_plan_scrutiny/new_construction/");

    const enabledEmployee = isEmployee ? actions?.length > 0 : true

    const isEditable =
        (isCitizen && isNewConstructionPage) || isEmployee;

    const citizenHiddenStatuses = ["INITIATED", "INPROGRESS", "CITIZEN_APPROVAL_INPROCESS", "PENDING_APPL_FEE", "FIELDINSPECTION_INPROGRESS", "INSPECTION_REPORT_PENDING"];
    const shouldShowCitizenSanctionFee = !hidePayTwo && isCitizen && currentStepData?.createdResponse?.businessService != "BPA_LOW" && !citizenHiddenStatuses.includes(currentStepData?.createdResponse?.status);

    const employeeHiddenStatuses = ["INITIATED", "INPROGRESS", "CITIZEN_APPROVAL_INPROCESS", "PENDING_APPL_FEE", "FIELDINSPECTION_INPROGRESS"];
    const shouldShowEmployeeSanctionFee = !hidePayTwo && isEmployee && currentStepData?.createdResponse?.businessService != "BPA_LOW" && !employeeHiddenStatuses.includes(currentStepData?.createdResponse?.status);

    const resolvedEdcrDetails =
        edcrDetails ||
        currentStepData?.BasicDetails?.edcrDetails ||
        currentStepData?.edcrDetails;
    const resolvedBuiltUpArea = Digit?.Utils?.obps?.getTotalBuiltUpArea?.(resolvedEdcrDetails?.planDetail);
    const resolvedAdditionalDetails = {
        ...currentStepData?.createdResponse?.additionalDetails,
        ...(resolvedBuiltUpArea !== undefined ? { builtUpArea: resolvedBuiltUpArea.toString() } : {}),
    };

    const {
        isLoading: bpaCalculatorLoading,
        error,
        data,
        isSuccess
    } = Digit.Hooks.obps.useBPACalculation({
        payload: {
            CalulationCriteria: [{
                applicationNo: currentStepData?.createdResponse?.applicationNo,
                tenantId: currentStepData?.createdResponse?.tenantId,
                feeType: "ApplicationFee",
                isOnlyEstimates: "true",
                BPA: {
                    ...currentStepData?.createdResponse,
                    ...(resolvedBuiltUpArea !== undefined ? { additionalDetails: resolvedAdditionalDetails } : {}),
                    applicationType: currentStepData?.createdResponse?.additionalDetails?.applicationType || null
                }
            }]
        },
        queryKey: ["BPA_CALCULATION", currentStepData?.createdResponse?.applicationNo, "ApplicationFee", resolvedBuiltUpArea ?? ""],
        enabled: Boolean(currentStepData?.createdResponse?.applicationNo && currentStepData?.createdResponse?.tenantId),
    });

    const {
        isLoading: bpaCalculatorLoadingSan,
        error: errorSan,
        data: dataSan,
        isSuccess: isSuccessSan,
        refetch: refetchSanctionFee
    } = Digit.Hooks.obps.useBPACalculation({
        payload: {
            CalulationCriteria: [{
                applicationNo: currentStepData?.createdResponse?.applicationNo,
                tenantId: currentStepData?.createdResponse?.tenantId,
                feeType: "SanctionFee",
                isOnlyEstimates: "true",
                BPA: {
                    ...BPA,
                    additionalDetails: {
                        ...resolvedAdditionalDetails,
                        adjustedAmounts: [
                            ...(Array.isArray(sanctionFeeData) && sanctionFeeData.length > 0
                                ? sanctionFeeData
                                : Array.isArray(currentStepData?.createdResponse?.additionalDetails?.adjustedAmounts)
                                    ? currentStepData.createdResponse.additionalDetails.adjustedAmounts
                                    : [])
                        ],
                        selfCertificationCharges: {
                            BPA_MALBA_CHARGES: malbafees?.length > 0 ? malbafees : "0",
                            BPA_LABOUR_CESS: labourCess?.length > 0 ? labourCess : "0",
                            BPA_WATER_CHARGES: waterCharges?.length > 0 ? waterCharges : "0",
                            BPA_GAUSHALA_CHARGES_CESS: gaushalaFees?.length > 0 ? gaushalaFees : "0",
                            BPA_LESS_ADJUSMENT_PLOT: lessAdjusment?.length > 0 ? lessAdjusment : "0",
                            BPA_DEVELOPMENT_CHARGES: development?.length > 0 ? development : "0",
                            BPA_OTHER_CHARGES: otherCharges?.length > 0 ? otherCharges : "0"
                        }
                    }
                }
            }]
        },
        queryKey: ["BPA_CALCULATION", currentStepData?.createdResponse?.applicationNo, "SanctionFee", resolvedBuiltUpArea ?? ""],
        enabled: Boolean(currentStepData?.createdResponse?.applicationNo && currentStepData?.createdResponse?.tenantId),
    });

    const getOriginals = (taxHeadCode) => {
    const apiTax = data?.Calculation?.[0]?.taxHeadEstimates?.find((t) => t.taxHeadCode === taxHeadCode);
    const savedCalc = currentStepData?.createdResponse?.additionalDetails?.calculations?.find((c) => c.taxHeadCode === taxHeadCode);
    return {
      originalEstimate: apiTax?.estimateAmount || savedCalc?.estimateAmount || 0,
      originalRemark: apiTax?.remarks || savedCalc?.remarks || "",
    };
  };


    // Memoized Application Fee data
    const applicationFeeData = useMemo(() => {
        if (!data || !data?.Calculations?.[0]?.taxHeadEstimates || data?.Calculations?.[0].taxHeadEstimates.length === 0) return [];
        return data?.Calculations?.[0].taxHeadEstimates.map((tax, index) => ({
            id: t(`app-${index}`),
            title: t(tax.taxHeadCode) || t("CS_NA"),
            taxHeadCode: tax.taxHeadCode,
            amount: tax.estimateAmount !== undefined && tax.estimateAmount !== null ? tax.estimateAmount : t("CS_NA"),
            category: tax.category || t("CS_NA"),
            adjustedAmount: "",
            filestoreId: null,
        }));
    }, [data, t]);

    const applicationFeeDataWithTotal = useMemo(() => {
        if (!applicationFeeData || applicationFeeData.length === 0) return [];
        const totalAmount = applicationFeeData.reduce((acc, item) => acc + (item.amount || 0), 0);
        return [
            ...applicationFeeData,
            { id: "app-total", title: t("BPA_TOTAL"), amount: totalAmount, category: "" }
        ];
    }, [applicationFeeData, t]);

    // Memoized total for Sanction Fee
    // const sanctionFeeDataWithTotal = useMemo(() => {
    //     if (!sanctionFeeData || sanctionFeeData.length === 0) return [];
    //     const totalAmount = sanctionFeeData.reduce((acc, item) => acc + (item.amount || 0), 0);
    //     const totalDeduction = sanctionFeeData.reduce((acc, item) => acc + (item.adjustedAmount || 0), 0);
    //     const grandTotal = totalAmount - totalDeduction;
    //     return [
    //         ...sanctionFeeData,
    //         { id: "san-total", taxHeadCode:"BPA_TOTAL" ,title: t("BPA_TOTAL"), amount: totalAmount, category: "", adjustedAmount: totalDeduction , grandTotal: grandTotal },
    //     ];
    // }, [sanctionFeeData, t]);

    const sanctionFeeDataWithTotal = useMemo(() => {
        if (!adjustedAmounts || adjustedAmounts.length === 0) return [];
        const totalAmount = adjustedAmounts.reduce((acc, item) => acc + (item.amount || 0), 0);
        const totalDeduction = adjustedAmounts.reduce((acc, item) => acc + (item.adjustedAmount || 0), 0);
        const grandTotal = totalAmount + totalDeduction;
        return [
            ...adjustedAmounts,
            // { id: "san-total", taxHeadCode: "BPA_TOTAL", title: t("BPA_TOTAL"), amount: totalAmount, category: "", adjustedAmount: totalDeduction, grandTotal: grandTotal, remark: `₹ ${grandTotal.toLocaleString()}`  },
            { id: "san-total", taxHeadCode: "BPA_TOTAL", title: t("BPA_TOTAL"), amount: totalAmount, category: "", adjustedAmount: totalDeduction, grandTotal: grandTotal, remark: (<div>
                                                        <strong>{`₹ ${grandTotal.toLocaleString("en-IN")}`}</strong>
                                                        <div>{amountToWords(grandTotal)}</div>
                                                    </div>)  },
        ];
    }, [adjustedAmounts, t]);

    useEffect(() => {
        if (!adjustedAmounts || adjustedAmounts.length === 0) return;

        setSanctionFeeData(adjustedAmounts);

    }, [adjustedAmounts])


    useEffect(() => {
            if (!dataSan || !dataSan?.Calculations?.[0]?.taxHeadEstimates || dataSan?.Calculations?.[0].taxHeadEstimates.length === 0) {
                const savedAdjusted = currentStepData?.createdResponse?.additionalDetails?.adjustedAmounts;
                if (Array.isArray(savedAdjusted) && savedAdjusted.length > 0) {
                    setAdjustedAmounts((prev = []) => (Array.isArray(prev) && prev.length > 0 ? prev : savedAdjusted));
                }
                return;
            }

            // Merge new API tax estimates with any previous adjustments the user might have made
            setAdjustedAmounts((prev = []) => {
                const prevByTax = (prev || []).reduce((acc, it) => {
                    if (it?.taxHeadCode) acc[it.taxHeadCode] = it;
                    return acc;
                }, {});

                return dataSan.Calculations[0].taxHeadEstimates.map((tax, index) => {
                    const prevItem = prevByTax[tax.taxHeadCode] || {};
                    const isEdited = !!prevItem.edited || !!prevItem.userModified;

                    return {
                        index,
                        id: t(`app-${index}`),
                        title: t(tax.taxHeadCode) || t("CS_NA"),
                        taxHeadCode: tax.taxHeadCode,
                        amount: tax.estimateAmount !== undefined && tax.estimateAmount !== null ? tax.estimateAmount : t("CS_NA"),
                        category: tax.category || t("CS_NA"),
                        // if the user edited previously, preserve their adjustedAmount/remark/filestoreId
                        adjustedAmount: isEdited ? prevItem.adjustedAmount : (tax?.adjustedAmount || 0),
                        filestoreId: prevItem?.filestoreId !== undefined ? prevItem.filestoreId : (tax?.filestoreId || null),
                        onDocumentLoading: false,
                        remark: isEdited ? prevItem.remark || "" : (tax?.remark || ""),
                        documentError: null,
                        edited: prevItem.edited || false,
                        ...(prevItem.userModified ? { userModified: true } : {}),
                    };
                });
            });
    }, [dataSan, t]);

     const feeHistory = useMemo(() => {
      const allCalcs = currentStepData?.createdResponse?.additionalDetails?.calculations || [];
    
      // Discard any calculation where every taxHeadEstimate has estimateAmount = 0
      const filteredCalcs = allCalcs.filter(calc =>
        (calc?.taxHeadEstimates || []).some(tax => tax?.estimateAmount > 0)
      );
    
      return buildFeeHistoryByTax(filteredCalcs, { newestFirst: true });
    }, [currentStepData?.createdResponse?.additionalDetails?.calculations]);


    // useEffect(() => {
    //     if (recalculate) {
    //         setBPA({
    //             ...currentStepData?.createdResponse,
    //             additionalDetails: {
    //                 ...currentStepData?.createdResponse?.additionalDetails,
    //                 selfCertificationCharges: {
    //                     ...currentStepData?.createdResponse?.additionalDetails?.selfCertificationCharges,
    //                     BPA_LESS_ADJUSMENT_PLOT: lessAdjusment?.length > 0 ? lessAdjusment : "0",
    //                     BPA_DEVELOPMENT_CHARGES: development?.length > 0 ? development : "0",
    //                     BPA_OTHER_CHARGES: otherCharges?.length > 0 ? otherCharges : "0"
    //                 },

    //             }
    //         })
    //         setRecalculate(false);
    //     }
    // }, [recalculate])

    // useEffect(() => {
    //     if (recalculate) {
    //         refetchSanctionFee();
    //         setRecalculate(false);
    //     }
    // }, [recalculate, refetchSanctionFee]);

    const handleAdjustedAmountChange = (index, value, ammount) => {
        const normalizedValue = value === "" ? null : Number(value);
        const taxHeadCode = adjustedAmounts?.[index]?.taxHeadCode;
        const { originalEstimate, originalRemark } = getOriginals(taxHeadCode);
        if ((ammount + Number(value)) < 0) {
            setShowToast({ key: "error", message: "Adjusted_Amount_More_Than_Ammount" });
            return;
        }

        // Update local sanctionFeeData for immediate UI
        setSanctionFeeData((prev) =>
            prev.map((item) =>
                item.index === index
                    ? { ...item, adjustedAmount: normalizedValue === null ? 0 : normalizedValue, userModified: true }
                    : item
            )
        );

        // Update adjustedAmounts (the main state) and set edited flag accordingly
        setAdjustedAmounts((prev = []) =>
            (prev || []).map((item) => {
                if (item.index !== index) return item;
                const currentRemark = (item?.remark || originalRemark || "") + "";
                const isReverted = normalizedValue === null ? originalEstimate === 0 : normalizedValue === originalEstimate;
                if (isReverted) {
                    return { ...item, adjustedAmount: normalizedValue === null ? 0 : normalizedValue, edited: false, remark: originalRemark || "", userModified: true };
                }
                const adjustedDiffers = normalizedValue !== originalEstimate;
                const remarkEmpty = !currentRemark || currentRemark.trim() === "";
                return {
                    ...item,
                    adjustedAmount: normalizedValue === null ? 0 : normalizedValue,
                    remark: currentRemark,
                    edited: adjustedDiffers && remarkEmpty,
                    userModified: true,
                };
            })
        );
    };

    const handleAdjustedAmountChangeRegular = (index, value, ammount) => {
        const normalizedValue = value === "" ? null : Number(value);
        if (normalizedValue !== null && Number(normalizedValue) < 0) {
            setShowToast({ key: "error", message: "Amount_less_Than_Zero" });
            return;
        }

        setSanctionFeeData((prev) =>
            prev.map((item) =>
                item.index === index
                    ? { ...item, adjustedAmount: normalizedValue === null ? 0 : normalizedValue, userModified: true }
                    : item
            )
        );

        // Also update main adjustedAmounts state and edited flag
        const taxHeadCode = adjustedAmounts?.[index]?.taxHeadCode;
        const { originalEstimate, originalRemark } = getOriginals(taxHeadCode);
        setAdjustedAmounts((prev = []) =>
            (prev || []).map((item) => {
                if (item.index !== index) return item;
                const currentRemark = (item?.remark || originalRemark || "") + "";
                const isReverted = normalizedValue === null ? originalEstimate === 0 : normalizedValue === originalEstimate;
                if (isReverted) {
                    return { ...item, adjustedAmount: normalizedValue === null ? 0 : normalizedValue, edited: false, remark: originalRemark || "", userModified: true };
                }
                const adjustedDiffers = normalizedValue !== originalEstimate;
                const remarkEmpty = !currentRemark || currentRemark.trim() === "";
                return {
                    ...item,
                    adjustedAmount: normalizedValue === null ? 0 : normalizedValue,
                    remark: currentRemark,
                    edited: adjustedDiffers && remarkEmpty,
                    userModified: true,
                };
            })
        );
    };

    const handleRemarkChange = (index, value, ammount) => {
        const taxHeadCode = adjustedAmounts?.[index]?.taxHeadCode;
        const { originalEstimate } = getOriginals(taxHeadCode);
        const currentAdjusted = adjustedAmounts?.[index]?.adjustedAmount || 0;
        const adjustedDiffers = currentAdjusted !== originalEstimate;
        const remarkEmpty = (value || "").trim() === "";

        setAdjustedAmounts((prev) =>
            (prev || []).map((item) =>
                item.index === index ? { ...item, remark: value, edited: adjustedDiffers && remarkEmpty, userModified: true } : item
            )
        );

        // keep sanctionFeeData in sync for UI
        setSanctionFeeData((prev) =>
            (prev || []).map((item) =>
                item.index === index ? { ...item, remark: value, edited: adjustedDiffers && remarkEmpty, userModified: true } : item
            )
        );
    };


    const handleFileUpload = async (index, e) => {
        const file = e.target.files[0];
        try {
            setAdjustedAmounts((prev) => // For direct Upload of File use setAdjustedAmounts
                prev.map((item, i) =>
                    i === index ? { ...item, onDocumentLoading: true } : item
                ));
            const response = await Digit.UploadServices.Filestorage(
                "property-upload",
                file,
                stateCode,
            )
            if (response?.data?.files?.length > 0) {
                setAdjustedAmounts((prev) => // For direct Upload of File use setAdjustedAmounts
                    prev.map((item, i) =>
                        i === index ? { ...item, filestoreId: response?.data?.files[0]?.fileStoreId, onDocumentLoading: false, documentError: null, userModified: true } : item
                    ));
            } else {
                //   setErrors((prev) => ({ ...prev, ecbcElectricalLoadFile: t("PT_FILE_UPLOAD_ERROR") }))
                setAdjustedAmounts((prev) => // For direct Upload of File use setAdjustedAmounts
                    prev.map((item, i) =>
                        i === index ? { ...item, filestoreId: null, documentError: t("PT_FILE_UPLOAD_ERROR"), onDocumentLoading: false } : item
                    ));
                setShowToast({ key: "error", message: "PT_FILE_UPLOAD_ERROR" });
            }
        } catch (err) {
            setAdjustedAmounts((prev) => // For direct Upload of File use setAdjustedAmounts
                prev.map((item, i) =>
                    i === index ? { ...item, filestoreId: null, documentError: t("PT_FILE_UPLOAD_ERROR"), onDocumentLoading: false } : item
                ));
            setShowToast({ key: "error", message: "PT_FILE_UPLOAD_ERROR" });
        }
    };

    const handleFileDelete = (index) => {
        setAdjustedAmounts((prev) => // For direct Upload of File use setAdjustedAmounts
            prev.map((item, i) =>
                i === index ? { ...item, filestoreId: null, userModified: true } : item
            )
        );
    };


    // Table columns for Application Fee
    const applicationFeeColumns = [
        {
            Header: t("BPA_TAXHEAD_CODE"),
            accessor: "title",
            Cell: ({ value }) => value || t("CS_NA"),
        },
        {
            Header: t("BPA_AMOUNT"),
            accessor: "amount",
            Cell: ({ value }) => (value !== null && value !== undefined ? typeof value === "string" ? value : `₹ ${value.toLocaleString()}` : t("CS_NA")),
        },
    ];
    
    const sanctionFeeColumns = [
        {
            Header: t("BPA_TAXHEAD_CODE"),
            accessor: "title",
            Cell: ({ value }) => value || t("CS_NA"),
        },
        {
            Header: t("BPA_AMOUNT"),
            accessor: "amount",
            Cell: ({ value }) => (value !== null && value !== undefined ? `₹ ${value.toLocaleString()}` : t("CS_NA")),
        },
        {
            Header: t("BPA_ADJUSTED_AMOUNT"),
            accessor: "adjustedAmount",
            Cell: ({ value }) => (value !== null && value !== undefined ? `₹ ${value.toLocaleString()}` : t("CS_NA")),
        },
        {
            Header: t("BPA_REMARKS"),
            accessor: "remark",
            Cell: ({ value }) => value || t("CS_NA"),
        },
    ];


    const getUrlForDocumentView = async (filestoreId, index) => {
        if (filestoreId?.length === 0) return;

        try {
            setSanctionFeeData((prev) =>
                prev.map((item, i) =>
                    i === index ? { ...item, onDocumentLoading: true } : item
                ));

            // Call Digit service
            const result = await Digit.UploadServices.Filefetch([filestoreId], stateCode);
            if (result?.data) {
                const fileUrl = result.data[filestoreId];
                if (fileUrl) {
                    setSanctionFeeData((prev) =>
                        prev.map((item, i) =>
                            i === index ? { ...item, onDocumentLoading: false, documentError: null } : item
                        ));
                    return fileUrl;
                } else {
                    setSanctionFeeData((prev) =>
                        prev.map((item, i) =>
                            i === index ? { ...item, filestoreId: null, documentError: t("PT_FILE_LOAD_ERROR") } : item
                        ));
                    return null;
                }
            }
        } catch (error) {
            setSanctionFeeData((prev) =>
                prev.map((item, i) =>
                    i === index ? { ...item, filestoreId: null, documentError: t("PT_FILE_LOAD_ERROR") } : item
                ));
            return null;
        }
    }

    async function routeTo(filestoreId, index) {
        const jumpTo = await getUrlForDocumentView(filestoreId, index)
        if (jumpTo) window.open(jumpTo);
    }

    const onAdjustedAmountBlur = () => {
        if(JSON.stringify(sanctionFeeData) === JSON.stringify(adjustedAmounts)){
            return ;
        }
        refetchSanctionFee();
    }



    if (isLoading) return (<Loader />);

    return (
        <div>
            {/* Application Fee Table */}
            <CardSubHeader style={{ fontSize: "20px", marginTop: "20px" }}>{t("BPA_FEE_DETAILS")}</CardSubHeader>
            {bpaCalculatorLoading ? <Loader /> : <div><CardSubHeader style={{ fontSize: "20px", color: "#3f4351" }}>
                {t("BPA_APPLICATION_FEE")}
            </CardSubHeader>
                <Table
                    className="customTable table-border-style"
                    t={t}
                    data={applicationFeeDataWithTotal}
                    columns={applicationFeeColumns}
                    getCellProps={() => ({ style: {} })}
                    disableSort={true}
                    // autoSort={true}
                    manualPagination={false}
                    isPaginationRequired={false}
                />
            </div>}

            {collectionData?.length > 0 && <OBPSPaymentHistory payments={collectionData} t={t} />}

            {!hidePayTwo && currentStepData?.createdResponse?.businessService === "BPA_LOW" && ((bpaCalculatorLoadingSan && sanctionFeeDataWithTotal.length === 0) ? <Loader /> :<PayTwoTable {...{sanctionFeeDataWithTotal,disable,isEmployee,sanctionFeeData,handleAdjustedAmountChange,onAdjustedAmountBlur,handleFileUpload,handleFileDelete,routeTo, t, handleRemarkChange, enabledEmployee}}/>)}
            
            {shouldShowCitizenSanctionFee && (bpaCalculatorLoadingSan ? <Loader /> :<div><CardSubHeader style={{ fontSize: "20px", color: "#3f4351" }}>
                {t("BPA_SANCTION_FEE")}
            </CardSubHeader>
                <Table
                    className="customTable table-border-style"
                    t={t}
                    data={sanctionFeeDataWithTotal}
                    columns={sanctionFeeColumns}
                    getCellProps={() => ({ style: {} })}
                    disableSort={true}
                    // autoSort={true}
                    pageSizeLimit={30}
                    manualPagination={false}
                    isPaginationRequired={false}
                />
            </div>)}

            {/* {!hidePayTwo && isEmployee && currentStepData?.createdResponse?.businessService != "BPA_LOW" && (bpaCalculatorLoadingSan ? <Loader /> :<PayTwoTableRegular {...{sanctionFeeDataWithTotal,disable,isEmployee,sanctionFeeData,handleAdjustedAmountChange: handleAdjustedAmountChangeRegular,onAdjustedAmountBlur,handleFileUpload,handleFileDelete,routeTo, t, handleRemarkChange}}/>)} */}
            {shouldShowEmployeeSanctionFee && ((bpaCalculatorLoadingSan && sanctionFeeDataWithTotal.length === 0) ? <Loader /> :<PayTwoTable {...{sanctionFeeDataWithTotal,disable,isEmployee,sanctionFeeData,handleAdjustedAmountChange,onAdjustedAmountBlur,handleFileUpload,handleFileDelete,routeTo, t, handleRemarkChange, enabledEmployee}}/>)}

            <FeeHistoryTable feeHistory={feeHistory} t={t} />

            {showToast && <Toast error={true} label={t(`${showToast?.message}`)} onClose={closeToast} isDleteBtn={true} />}
        </div>
    );
};

export default FeeEstimation;
