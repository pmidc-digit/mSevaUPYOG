import React, { Fragment, useMemo } from "react";
import { Table, StatusTable, Row, CardSubHeader, CardSectionHeader } from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";


export const getFloorData = (block, t) => {
  return window.Digit.Utils.obps.getBlockFloorOccupancyRows(block, t, { includeDeduction: true, includeTotal: true });
};

export const stringReplaceAll = (str = "", searcher = "", replaceWith = "") => {
  if (searcher == "") return str;
  while (str.includes(searcher)) {
    str = str.replace(searcher, replaceWith);
  }
  return str;
};

export const getSubOccupancyValues = (index, applicationData, t, block) => {
  if (block?.building) {
    const buildingSubTypeNames = (block.building.occupancies || [])
      .map((occ) => occ?.typeHelper?.subtype?.name)
      .filter(Boolean);
    const subTypeNames =
      buildingSubTypeNames.length > 0
        ? buildingSubTypeNames
        : (block.building.floors || [])
            .flatMap((fl) => (fl?.occupancies || []).map((occ) => occ?.typeHelper?.subtype?.name))
            .filter(Boolean);
    const uniqueNames = [...new Set(subTypeNames)];
    if (uniqueNames.length > 0) {
      return uniqueNames.map((name) => t(name)).join(", ");
    }
  }

  let values = applicationData?.landInfo?.unit;
  let returnValue = "";
  if (values?.length > 0 && values[index]?.usageCategory) {
    let splitArray = values[index]?.usageCategory?.split(",");
    if (splitArray?.length) {
      const returnValueArray = splitArray.map((data) =>
        data ? `${t(`BPA_SUBOCCUPANCYTYPE_${stringReplaceAll(data?.toUpperCase(), "-", "_")}`)}` : "NA"
      );
      returnValue = returnValueArray.join(", ");
    }
  }
  if (!returnValue && block?.building?.occupancies?.length > 0) {
    const edcrSubTypes = block.building.occupancies
      .map((occ) => occ?.typeHelper?.subtype?.code)
      .filter(Boolean);
    const uniqueSubTypes = [...new Set(edcrSubTypes)];
    if (uniqueSubTypes.length > 0) {
      returnValue = uniqueSubTypes
        .map((code) => `${t(`BPA_SUBOCCUPANCYTYPE_${stringReplaceAll(code.toUpperCase(), "-", "_")}`)}`)
        .join(", ");
    }
  }
  return returnValue ? returnValue : "NA";
};

export const tableHeader = [
  {
    name: "BPA_TABLE_COL_FLOOR",
    id: "Floor",
  },
  {
    name: "BPA_TABLE_COL_LEVEL",
    id: "Level",
  },
  {
    name: "BPA_TABLE_COL_OCCUPANCY",
    id: "Occupancy",
  },
  {
    name: "BPA_TABLE_COL_BUILDUPAREA",
    id: "BuildupArea",
  },
  {
    name: "BPA_TABLE_COL_DEDUCTION",
    id: "Deduction",
  },
  {
    name: "BPA_TABLE_COL_FLOORAREA",
    id: "FloorArea",
  },
  // {
  //   name: "BPA_TABLE_COL_CARPETAREA",
  //   id: "CarpetArea",
  // }
]

const SubOccupancyTable = ({ edcrDetails, applicationData }) => {
  const { t } = useTranslation();
  const isMobile = window.Digit.Utils.browser.isMobile();



  const accessData = (plot) => {
    const name = plot;
    return (originalRow, rowIndex, columns) => {
      return <div style={{ overflowWrap: "break-word" }}>{originalRow[name]}</div>;
    }
  }


  const tableColumns = useMemo(
    () => {
      return tableHeader.map((ob) => ({
        Header: t(`${ob.name}`),
        accessor: accessData(ob.id),
        id: ob.id
      }));
    });



  return (
    <Fragment>
      <div style={{ background: "#FAFAFA", border: "1px solid #D6D5D4", padding: "8px", borderRadius: "4px", maxWidth: "950px", minWidth: "280px" }}>
        {/* <StatusTable> */}
        {edcrDetails?.values?.map((value, index) => {
          if (value?.isHeader) return <CardSubHeader style={{ fontSize: "20px", paddingBottom: "10px" }}>{t(value?.title)}</CardSubHeader>
          else return <Row className="border-none" labelStyle={{ width: "100%", fontSize: "20px" }} key={`${value.title}`} label={`${t(`${value.title}`)}`} text={value?.value ? value?.value : ""} />
        })}
        {/* </StatusTable> */}

        {edcrDetails?.subOccupancyTableDetails?.[0]?.value?.planDetail?.blocks?.map((block, index) => {
          const floorRows = getFloorData(block, t);
          return (
          <div key={index} style={edcrDetails?.subOccupancyTableDetails?.[0]?.value?.planDetail?.blocks?.length > 0 ? { marginBottom: "30px", background: "#FAFAFA", border: "1px solid #D6D5D4", padding: "8px", borderRadius: "4px", maxWidth: "950px", minWidth: "280px" } : { marginBottom: "30px" }}>
            <CardSubHeader style={{ marginBottom: "8px", paddingBottom: "9px", color: "#0B0C0C", fontSize: "18px", lineHeight: "19px" }}>{t("BPA_BLOCK_SUBHEADER")} {index + 1}</CardSubHeader>
            <StatusTable>
              <Row className="border-none" textStyle={{ wordBreak: "break-word" }} label={`${t("BPA_SUB_OCCUPANCY_LABEL")}`} text={getSubOccupancyValues(index, applicationData, t, block)}></Row>
            </StatusTable>
            <div style={window.location.href.includes("citizen") || isMobile ? { overflow: "scroll" } : { maxWidth: "950px", maxHeight: "280px", overflow: "auto" }}>
              <Table
                key={`sub-occ-${index}-${floorRows.length}`}
                className="customTable table-fixed-first-column table-border-style"
                t={t}
                disableSort={true}
                autoSort={false}
                manualPagination={false}
                isPaginationRequired={false}
                pageSizeLimit={Math.max(floorRows.length, 10)}
                initSortId="S N "
                data={floorRows}
                columns={tableColumns}
                getCellProps={(cellInfo) => { return { style: {} } }}
              />
            </div>
          </div>
          );
        })}
      </div>
    </Fragment>
  )
}

export default SubOccupancyTable;