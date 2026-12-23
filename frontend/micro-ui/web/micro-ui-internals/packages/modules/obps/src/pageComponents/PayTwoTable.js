import React from "react";
import {
    TextInput,
    Loader,
    LinkButton,
    CardSubHeader,
    UploadFile,
} from "@mseva/digit-ui-react-components";
import CustomUploadFile from "../components/CustomUploadFile";
import { amountToWords } from "../utils";

export const PayTwoTable = ({
    sanctionFeeDataWithTotal,
    disable,
    isEmployee,
    sanctionFeeData,
    handleAdjustedAmountChange,
    onAdjustedAmountBlur,
    handleFileUpload,
    handleFileDelete,
    routeTo,
    t,
    handleRemarkChange,
    enabledEmployee
}) => {
    return (
        <div className="bpa-table-container">
            <CardSubHeader className="bpa-block-header obps-page-components-pay-two-table--style-1" >
                {t("BPA_SANCTION_FEE")}
            </CardSubHeader>

            <table className="customTable table-border-style">
                <thead>
                    <tr>
                        <th>{t("BPA_TAXHEAD_CODE")}</th>
                        <th>{t("BPA_AMOUNT")}</th>
                        <th>{t("BPA_ADJUSTED_AMOUNT")}</th>
                        <th>{t("BPA_FILE_UPLOAD")}</th>
                        <th>{t("BPA_REMARKS")}</th>
                    </tr>
                </thead>
                <tbody>
                    {sanctionFeeDataWithTotal.map((row, i) => (
                        <tr key={row.index || i}>
                            <td>{row.title || t("CS_NA")}</td>
                            <td>
                                {row.amount !== null && row.amount !== undefined
                                    ? `₹ ${row.amount.toLocaleString()}`
                                    : t("CS_NA")}
                            </td>
                            <td>
                                {row?.taxHeadCode === "BPA_TOTAL" ? (
                                    row.adjustedAmount !== null && row.adjustedAmount !== undefined
                                        ? `₹ ${row.adjustedAmount.toLocaleString()}`
                                        : t("CS_NA")
                                ) : (
                                    <div
                                        onWheel={(e) => {
                                            const inputEl = e.currentTarget.querySelector("input");
                                            if (inputEl && document.activeElement === inputEl) {
                                                inputEl.blur();
                                            }
                                        }}
                                    >
                                        <TextInput
                                            t={t}
                                            type="number"
                                            isMandatory={false}
                                            value={sanctionFeeData[row.index]?.adjustedAmount || ""}
                                            onChange={(e) =>
                                                handleAdjustedAmountChange(row.index, e.target.value, row.amount)
                                            }
                                            onBlur={onAdjustedAmountBlur}
                                            disable={disable || (isEmployee ? !enabledEmployee : false)}
                                            step={1}
                                        />
                                    </div>
                                )}
                            </td>
                            { (
                                <td>
                                    {row?.taxHeadCode === "BPA_TOTAL" ? null : (
                                        <CustomUploadFile
                                            key={row.index}
                                            id={`file-${row.id}`}
                                            onUpload={(file) => handleFileUpload(row.index, file || null)}
                                            onDelete={() => handleFileDelete(row.index)}
                                            message={
                                                row.filestoreId
                                                    ? `1 ${t("FILEUPLOADED")}`
                                                    : t("ES_NO_FILE_SELECTED_LABEL")
                                            }
                                            uploadedFile={row.filestoreId}
                                            disabled={disable || (isEmployee ? !enabledEmployee : false)}
                                        />
                                    )}
                                </td>
                            )}
                            <td>
                                {row?.taxHeadCode === "BPA_TOTAL" ? (
                                    row?.grandTotal !== null && row?.grandTotal !== undefined
                                        ? <div>
                                            <strong>{`₹ ${row.grandTotal.toLocaleString("en-IN")}`}</strong>
                                            <div className="obps-page-components-pay-two-table--style-2">{amountToWords(row.grandTotal)}</div>
                                        </div>
                                        : t("CS_NA")
                                ) : <TextInput
                                    t={t}
                                    type="text"
                                    isMandatory={false}
                                    // className="hide-number-spinner"
                                    value={sanctionFeeData[row.index]?.remark || ""}
                                    onChange={(e) =>
                                        handleRemarkChange(row.index, e.target.value, row.amount)
                                    }
                                    // onBlur={onAdjustedAmountBlur}
                                    disable={disable || (isEmployee ? !enabledEmployee : false)}
                                    // step={1}
                                    className="obps-page-components-pay-two-table--style-3"
                                />}
                            </td>
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    );
};
