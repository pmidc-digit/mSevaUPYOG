import TableHorizontalScrollbar from "./TableHorizontalScrollbar";
import React, { useEffect, useRef, useState } from "react";
import { useGlobalFilter, usePagination, useRowSelect, useSortBy, useTable } from "react-table";
import { ArrowBack, ArrowForward, ArrowToFirst, ArrowToLast, SortDown, SortUp } from "./svgindex";

const noop = () => {};

const getStatusClass = (status) => {
  const value = String(status || "").toLowerCase();
  if (value.includes("approved")) return "approved";
  if (value.includes("rejected")) return "rejected";
  if (value.includes("forward")) return "forwarded";
  if (value.includes("process")) return "in-progress";
  if (value.includes("pending")) return "pending";
  if (value.includes("new")) return "new";
  return "default";
};

const getStatusRowStyle = (statusClass) => {
  return {};
};

const getStatusPillStyle = (statusClass) => {
  if (statusClass === "approved") return { background: "#dcfce7", color: "#166534" };
  if (statusClass === "rejected") return { background: "#fee2e2", color: "#b91c1c" };
  if (statusClass === "forwarded") return { background: "#dbeafe", color: "#1d4ed8" };
  if (statusClass === "in-progress") return { background: "#cbd5e1", color: "#1e293b" };
  if (statusClass === "pending") return { background: "#ffedd5", color: "#c2410c" };
  if (statusClass === "new") return { background: "#e2e8f0", color: "#1e293b" };
  return { background: "#e2e8f0", color: "#1e293b" };
};

const getStatusDisplayText = (value) => String(value || "");

const extractTextValue = (value) => {
  if (value === null || value === undefined) return "";
  if (typeof value === "string" || typeof value === "number" || typeof value === "boolean") return String(value);
  if (Array.isArray(value))
    return value
      .map((item) => extractTextValue(item))
      .join(" ")
      .trim();
  if (React.isValidElement(value)) return extractTextValue(value.props?.children);
  return "";
};

const getSearchableRowText = (value, visited = new WeakSet()) => {
  if (value === null || value === undefined) return "";
  if (typeof value === "string" || typeof value === "number" || typeof value === "boolean") return String(value);
  if (typeof value !== "object") return "";
  if (visited.has(value)) return "";

  visited.add(value);
  if (Array.isArray(value)) return value.map((item) => getSearchableRowText(item, visited)).join(" ");
  return Object.values(value)
    .map((item) => getSearchableRowText(item, visited))
    .join(" ");
};

const allFieldsGlobalFilter = (rows, _columnIds, filterValue) => {
  const query = String(filterValue || "").trim().toLowerCase();
  if (!query) return rows;

  return rows.filter((row) => getSearchableRowText(row.original).toLowerCase().includes(query));
};

// up/down arrows after a sortable column's name: both grey when unsorted, the active one dark when sorted
const SortIndicator = ({ direction }) => (
  <svg width="10" height="14" viewBox="0 0 10 14" aria-hidden="true" style={{ flex: "0 0 auto", display: "inline-block" }}>
    <path d="M5 1 L9 5.5 H1 Z" fill={direction === "asc" ? "#1f2937" : "#c4c9d1"} />
    <path d="M5 13 L1 8.5 H9 Z" fill={direction === "desc" ? "#1f2937" : "#c4c9d1"} />
  </svg>
);

const Table = ({
  className = "table",
  t,
  translateStatus = true,
  data,
  columns,
  getCellProps = () => ({}),
  currentPage = 0,
  pageSizeLimit = 10,
  disableSort = true,
  autoSort = false,
  initSortId = "",
  onSearch = false,
  manualPagination = true,
  totalRecords,
  onNextPage,
  onPrevPage,
  globalSearch,
  searchAllFields = false,
  onSort = noop,
  onPageSizeChange,
  onLastPage,
  onFirstPage,
  isPaginationRequired = true,
  sortParams = [],
  showAutoSerialNo = false,
  customTableWrapperClassName = "",
  styles = {},
  tableTopComponent,
  tableRef,
  isReportTable = false,
  inboxStyles,
  getRowProps,
  stickyHeader = false,
  // optional summary row rendered as the last row (e.g. totals): { [columnId]: content }
  footerRow = null,
  // false = sort rows on the client (react-table sorts the data itself)
  manualSort = true,
}) => {
  const {
    getTableProps,
    getTableBodyProps,
    headerGroups,
    rows,
    prepareRow,
    page,
    canPreviousPage,
    canNextPage,
    pageOptions,
    pageCount,
    gotoPage,
    nextPage,
    previousPage,
    setPageSize,
    setGlobalFilter,
    state: { pageIndex, pageSize, sortBy, globalFilter },
  } = useTable(
    {
      columns,
      data,
      initialState: { pageIndex: currentPage, pageSize: pageSizeLimit, sortBy: autoSort ? [{ id: initSortId, desc: false }] : sortParams },
      pageCount: totalRecords > 0 ? Math.ceil(totalRecords / pageSizeLimit) : -1,
      manualPagination: manualPagination,
      disableMultiSort: false,
      disableSortBy: disableSort,
      manualSortBy: autoSort ? false : manualSort,
      autoResetPage: false,
      autoResetSortBy: false,
      disableSortRemove: true,
      disableGlobalFilter: onSearch === false ? true : false,
      globalFilter: searchAllFields ? "allFields" : globalSearch || "text",
      filterTypes: searchAllFields ? { allFields: allFieldsGlobalFilter } : undefined,
      useControlledState: (state) => {
        return React.useMemo(() => ({
          ...state,
          pageIndex: manualPagination ? currentPage : state.pageIndex,
        }));
      },
    },
    useGlobalFilter,
    useSortBy,
    usePagination,
    useRowSelect
  );

  useEffect(() => {
    onSort(sortBy);
  }, [onSort, sortBy]);

  useEffect(() => setGlobalFilter(onSearch), [onSearch, setGlobalFilter]);

  const isMobile = window.Digit.Utils.browser.isMobile();

  const tref = useRef();
  const tableClassName = `${className || "table"} ndc-new-table`.trim();
  const hasExternalScrollbars = customTableWrapperClassName.includes("inbox-table-top-scroll");
  const useInboxScrollbars = !hasExternalScrollbars && /inbox/i.test(window.location.pathname);
  const tableWrapperClassName = `${customTableWrapperClassName} ndc-new-table-wrapper${useInboxScrollbars ? " inbox-table-top-scroll" : ""}`.trim();
  const tableStyles = {
    width: "100%",
    borderCollapse: "collapse",
    borderRadius: "16px",
    overflow: "hidden",
    background: "#ffffff",
    ...styles,
  };

  if (isMobile) {
    return (
      <React.Fragment>
        {tableTopComponent ? tableTopComponent : null}
        <div className="digit-table-mobile-wrapper">
          {page.length === 0 ? (
            <div className="digit-table-mobile-no-data">{t ? t("CS_MYAPPLICATIONS_NO_APPLICATION") : "No data available"}</div>
          ) : (
            page.map((row, rowIndex) => {
              prepareRow(row);
              return (
                <div key={row.id || rowIndex} className="digit-table-mobile-card">
                  {showAutoSerialNo && (
                    <div className="digit-table-mobile-card-row">
                      <span className="digit-table-mobile-card-label">
                        {typeof showAutoSerialNo === "string" ? (t ? t(showAutoSerialNo) : showAutoSerialNo) : t ? t("TB_SNO") : "S.No"}
                      </span>
                      <span className="digit-table-mobile-card-value">{rowIndex + 1}</span>
                    </div>
                  )}
                  {row.cells.map((cell, cellIndex) => {
                    const columnMeta = [cell.column?.id, cell.column?.accessor, cell.column?.Header]
                      .map((field) => String(field || "").toLowerCase())
                      .join(" ");
                    const isStatusColumn = columnMeta.includes("status");
                    const cellValue = extractTextValue(cell.value) || extractTextValue(cell.render("Cell"));
                    const headerText =
                      typeof cell.column.Header === "string"
                        ? t
                          ? t(cell.column.Header)
                          : cell.column.Header
                        : t
                        ? t(cell.column.id || `Column ${cellIndex + 1}`)
                        : cell.column.id || `Column ${cellIndex + 1}`;

                    return (
                      <div key={cell.column.id || cellIndex} className="digit-table-mobile-card-row">
                        <span className="digit-table-mobile-card-label">{headerText}</span>
                        <span className="digit-table-mobile-card-value">
                          {isStatusColumn && cellValue ? (
                            <span className={`digit-table-mobile-status-pill ${getStatusClass(cellValue)}`}>{getStatusDisplayText(cellValue)}</span>
                          ) : (
                            cell.render("Cell")
                          )}
                        </span>
                      </div>
                    );
                  })}
                </div>
              );
            })
          )}
        </div>
        {isPaginationRequired && (
          <div className="digit-table-mobile-pagination">
            <div>
              {t ? t("CS_COMMON_ROWS_PER_PAGE") : "Rows per page"}:
              <select
                value={pageSize}
                style={{ marginLeft: "8px" }}
                onChange={manualPagination ? onPageSizeChange : (e) => setPageSize(Number(e.target.value))}
              >
                {[10, 20, 30, 40, 50].map((size) => (
                  <option key={size} value={size}>
                    {size}
                  </option>
                ))}
              </select>
            </div>
            <span>
              {pageIndex * pageSize + 1}-
              {manualPagination
                ? (currentPage + 1) * pageSizeLimit > totalRecords
                  ? totalRecords
                  : (currentPage + 1) * pageSizeLimit
                : pageIndex * pageSize + page?.length}{" "}
              {totalRecords ? `of ${manualPagination ? totalRecords : rows.length}` : ""}
            </span>
            <div className="pagination-controls">
              {!manualPagination && pageIndex !== 0 && <ArrowToFirst onClick={() => gotoPage(0)} />}
              {canPreviousPage && manualPagination && onFirstPage && <ArrowToFirst onClick={() => onFirstPage()} />}
              {canPreviousPage && <ArrowBack onClick={() => (manualPagination ? onPrevPage() : previousPage())} />}
              {canNextPage && <ArrowForward onClick={() => (manualPagination ? onNextPage() : nextPage())} />}
              {!manualPagination && pageIndex !== pageCount - 1 && <ArrowToLast onClick={() => gotoPage(pageCount - 1)} />}
              {rows.length === pageSizeLimit && canNextPage && manualPagination && onLastPage && <ArrowToLast onClick={() => onLastPage()} />}
            </div>
          </div>
        )}
      </React.Fragment>
    );
  }

  return (
    <React.Fragment>
      <div ref={tref} style={tref.current && tref.current.offsetWidth < tref.current.scrollWidth ? { ...inboxStyles } : {}}>
        <TableHorizontalScrollbar containerRef={tref} enabled={useInboxScrollbars} tableData={page} />
        <div className={tableWrapperClassName}>
          {tableTopComponent ? tableTopComponent : null}
          <table className={tableClassName} {...getTableProps()} style={tableStyles} ref={tableRef}>
            <thead>
              {headerGroups.map((headerGroup) => (
                <tr {...headerGroup.getHeaderGroupProps()}>
                  {showAutoSerialNo && (
                    <th
                      style={{
                        verticalAlign: "top",
                        textTransform: "uppercase",
                        letterSpacing: "0.08em",
                        fontSize: "12px",
                        color: "#6b7280",
                        padding: "14px 20px",
                        background: "#f3f4f6",
                        borderBottom: "1px solid #e5e7eb",
                      }}
                    >
                      {showAutoSerialNo && typeof showAutoSerialNo == "string" ? t(showAutoSerialNo) : t("TB_SNO")}
                    </th>
                  )}
                  {headerGroup.headers.map((column) => (
                    <th
                      {...column.getHeaderProps({
                        ...column.getSortByToggleProps(),
                        className: [column.id === "serialNumber" ? "digit-table-serial-number" : "", column.getSortByToggleProps()?.className]
                          .filter(Boolean)
                          .join(" "),
                      })}
                      style={{
                        verticalAlign: "top",
                        textTransform: "uppercase",
                        letterSpacing: "0.08em",
                        fontSize: "12px",
                        color: "#6b7280",
                        padding: "14px 20px",
                        background: "#f3f4f6",
                        borderBottom: "1px solid #e5e7eb",
                        fontWeight: 700,
                        cursor: column.canSort ? "pointer" : undefined,
                        userSelect: column.canSort ? "none" : undefined,
                      }}
                    >
                      {column.canSort ? (
                        <span className="digit-th-sort" style={{ display: "flex", alignItems: "center", gap: "6px" }}>
                          {column.render("Header")}
                          <SortIndicator direction={column.isSorted ? (column.isSortedDesc ? "desc" : "asc") : null} />
                        </span>
                      ) : (
                        <React.Fragment>
                          {column.render("Header")}
                          <span>{column.isSorted ? column.isSortedDesc ? <SortDown /> : <SortUp /> : ""}</span>
                        </React.Fragment>
                      )}
                    </th>
                  ))}
                </tr>
              ))}
            </thead>
            <tbody {...getTableBodyProps()}>
              {page.map((row, i) => {
                // rows.slice(0, 10).map((row, i) => {
                prepareRow(row);
                const statusCell = row?.cells?.find((cell) =>
                  [cell.column?.id, cell.column?.accessor, cell.column?.Header]
                    .map((field) => String(field || "").toLowerCase())
                    .join(" ")
                    .includes("status")
                );
                const statusValue = String(
                  row?.original?.status ||
                    row?.original?.applicationStatus ||
                    extractTextValue(statusCell?.value) ||
                    extractTextValue(statusCell?.render?.("Cell")) ||
                    ""
                );
                const normalizedStatusValue = statusValue.toLowerCase();
                const statusClass = getStatusClass(normalizedStatusValue);
                const statusStyle = getStatusRowStyle(statusClass);
                const rowProps = getRowProps ? getRowProps(row) : {};
                return (
                  <tr
                    {...row.getRowProps({
                      ...rowProps,
                      "data-status": normalizedStatusValue,
                      className: [rowProps?.className, statusClass].filter(Boolean).join(" "),
                      style: {
                        ...statusStyle,
                        ...(rowProps?.style || {}),
                      },
                    })}
                  >
                    {showAutoSerialNo && <td>{i + 1}</td>}
                    {row.cells.map((cell) => {
                      return (
                        <td
                          // style={{ padding: "20px 18px", fontSize: "16px", borderTop: "1px solid grey", textAlign: "left", verticalAlign: "middle" }}
                          {...cell.getCellProps([
                            // {
                            //   className: cell.column.className,
                            //   style: cell.column.style,
                            // },
                            // getColumnProps(cell.column),
                            (() => {
                              const cellProps = getCellProps(cell) || {};
                              const isActionColumn = String(cell.column?.id || cell.column?.accessor || "")
                                .toLowerCase()
                                .includes("action");
                              return {
                                ...cellProps,
                                className: [cellProps.className, "ndc-new-cell", cell.column?.id === "serialNumber" ? "digit-table-serial-number" : ""]
                                  .filter(Boolean)
                                  .join(" "),
                                style: {
                                  padding: "16px 20px",
                                  fontSize: "14px",
                                  color: "#334155",
                                  borderBottom: "1px solid #e5e7eb",
                                  textAlign: isActionColumn ? "center" : "left",
                                  verticalAlign: "middle",
                                  ...(cellProps.style || {}),
                                },
                              };
                            })(),
                          ])}
                        >
                          {cell.attachment_link ? (
                            <a style={{ color: "#2563eb", fontWeight: 600 }} href={cell.attachment_link}>
                              {cell.render("Cell")}
                            </a>
                          ) : (
                            (() => {
                              const columnMeta = [cell.column?.id, cell.column?.accessor, cell.column?.Header]
                                .map((field) => String(field || "").toLowerCase())
                                .join(" ");
                              const isStatusColumn = columnMeta.includes("status");
                              const cellValue = extractTextValue(cell.value) || extractTextValue(cell.render("Cell"));
                              const canPill = isStatusColumn && !!String(cellValue || "").trim();
                              if (!canPill) return <React.Fragment> {cell.render("Cell")} </React.Fragment>;
                              const cellStatusClass = getStatusClass(cellValue);
                              const pillStyle = getStatusPillStyle(cellStatusClass);
                              return (
                                <span
                                  style={{
                                    display: "inline-flex",
                                    alignItems: "center",
                                    gap: "6px",
                                    padding: "6px 12px",
                                    borderRadius: "999px",
                                    fontSize: "13px",
                                    fontWeight: 700,
                                    ...pillStyle,
                                  }}
                                >
                                  {t && translateStatus ? getStatusDisplayText(t(cellValue)) : getStatusDisplayText(cellValue)}
                                </span>
                              );
                            })()
                          )}
                        </td>
                      );
                    })}
                  </tr>
                );
              })}
            </tbody>
            {footerRow && headerGroups.length > 0 && (
              <tfoot>
                <tr style={{ background: "#f3f4f6" }}>
                  {showAutoSerialNo && <td style={{ padding: "14px 20px", borderTop: "2px solid #cbd5e1" }} />}
                  {headerGroups[headerGroups.length - 1].headers.map((column) => (
                    <td
                      key={column.id}
                      style={{
                        ...(getCellProps({ column, isFooter: true })?.style || {}),
                        fontWeight: 700,
                        color: "#0f172a",
                        borderTop: "2px solid #cbd5e1",
                      }}
                    >
                      {footerRow[column.id] !== undefined && footerRow[column.id] !== null ? footerRow[column.id] : ""}
                    </td>
                  ))}
                </tr>
              </tfoot>
            )}
          </table>
        </div>
        <TableHorizontalScrollbar containerRef={tref} enabled={useInboxScrollbars} tableData={page} position="bottom" />
      </div>
      {isPaginationRequired && (
        <div className="pagination dss-white-pre">
          {`${t("CS_COMMON_ROWS_PER_PAGE")} :`}
          <select
            className="cp"
            value={pageSize}
            style={{ marginRight: "15px" }}
            onChange={manualPagination ? onPageSizeChange : (e) => setPageSize(Number(e.target.value))}
          >
            {[10, 20, 30, 40, 50].map((pageSize) => (
              <option key={pageSize} value={pageSize}>
                {pageSize}
              </option>
            ))}
          </select>
          <span>
            <span>
              {pageIndex * pageSize + 1}
              {"-"}
              {manualPagination
                ? (currentPage + 1) * pageSizeLimit > totalRecords
                  ? totalRecords
                  : (currentPage + 1) * pageSizeLimit
                : pageIndex * pageSize + page?.length}{" "}
              {/* {(pageIndex + 1) * pageSizeLimit > rows.length ? rows.length : (pageIndex + 1) * pageSizeLimit}{" "} */}
              {totalRecords ? `of ${manualPagination ? totalRecords : rows.length}` : ""}
            </span>{" "}
          </span>
          {/* to go to first and last page we need to do a manual pagination , it can be updated later*/}
          {!manualPagination && pageIndex != 0 && <ArrowToFirst onClick={() => gotoPage(0)} className={"cp"} />}
          {canPreviousPage && manualPagination && onFirstPage && <ArrowToFirst onClick={() => manualPagination && onFirstPage()} className={"cp"} />}
          {canPreviousPage && <ArrowBack onClick={() => (manualPagination ? onPrevPage() : previousPage())} className={"cp"} />}
          {canNextPage && <ArrowForward onClick={() => (manualPagination ? onNextPage() : nextPage())} className={"cp"} />}
          {!manualPagination && pageIndex != pageCount - 1 && <ArrowToLast onClick={() => gotoPage(pageCount - 1)} className={"cp"} />}
          {rows.length == pageSizeLimit && canNextPage && manualPagination && onLastPage && (
            <ArrowToLast onClick={() => manualPagination && onLastPage()} className={"cp"} />
          )}
          {/* to go to first and last page we need to do a manual pagination , it can be updated later*/}
        </div>
      )}
    </React.Fragment>
  );
};

export default Table;
