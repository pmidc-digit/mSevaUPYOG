import { useCallback, useState } from "react";

/**
 * Shared state and handlers for the OBPAS/NOC InboxTopBar API search
 * with separate Mobile Number and Application Number fields.
 */
const useInboxApiSearch = ({ dispatch, tableForm, searchForm }) => {
  const [apiMobileValue, setApiMobileValue] = useState(() => String(searchForm?.mobileNumber || ""));
  const [apiAppNoValue, setApiAppNoValue] = useState(() =>
    String(searchForm?.applicationNo || searchForm?.applicationNumber || "")
  );

  const handleApiMobileChange = useCallback((event) => {
    const nextValue = event?.target?.value || "";
    setApiMobileValue(nextValue.replace(/\D/g, ""));
  }, []);

  const handleApiAppNoChange = useCallback((event) => {
    setApiAppNoValue(event?.target?.value || "");
  }, []);

  const onApiSearch = useCallback(
    ({ mobileNumber, applicationNumber } = {}) => {
      const trimmedMobile = String(mobileNumber ?? apiMobileValue ?? "").trim();
      const trimmedAppNo = String(applicationNumber ?? apiAppNoValue ?? "").trim();
      const prevMobile = String(searchForm?.mobileNumber || "").trim();
      const prevAppNo = String(searchForm?.applicationNo || searchForm?.applicationNumber || "").trim();

      if (!trimmedMobile && !trimmedAppNo && !prevMobile && !prevAppNo) {
        return;
      }

      dispatch({ action: "mutateTableForm", data: { ...tableForm, offset: 0 } });
      dispatch({
        action: "mutateSearchForm",
        data: {
          mobileNumber: trimmedMobile,
          applicationNo: trimmedAppNo,
          applicationNumber: trimmedAppNo,
        },
      });
    },
    [apiAppNoValue, apiMobileValue, dispatch, searchForm, tableForm]
  );

  const onApiClear = useCallback(() => {
    setApiMobileValue("");
    setApiAppNoValue("");
    dispatch({ action: "mutateTableForm", data: { ...tableForm, offset: 0 } });
    dispatch({
      action: "mutateSearchForm",
      data: { mobileNumber: "", applicationNo: "", applicationNumber: "" },
    });
  }, [dispatch, tableForm]);

  return {
    apiMobileValue,
    apiAppNoValue,
    handleApiMobileChange,
    handleApiAppNoChange,
    onApiSearch,
    onApiClear,
  };
};

export default useInboxApiSearch;
