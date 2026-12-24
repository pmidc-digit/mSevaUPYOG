import Axios from "axios";
import Urls from "./urls";

/*
 * Upload safety check
 * -------------------
 * Filestore can return 200 with a fileStoreId even when the object is missing from the
 * bucket. After a successful upload we ask /filestore/v1/files/url for the file's URL and
 * open that URL once. If the file is there, the upload response is returned as usual.
 * If not, we throw, so the calling screen shows its upload error and the user uploads again.
 * No retries and no automatic re-upload.
 *
 * Can be switched off with globalConfigs "DISABLE_UPLOAD_VERIFICATION" = true.
 */
const FILE_NOT_AVAILABLE_MESSAGE = "File not available after upload. Please upload the file again.";

const isVerificationEnabled = () => !window?.globalConfigs?.getConfig?.("DISABLE_UPLOAD_VERIFICATION");

const getTenantInfo = (tenantId) => (window?.globalConfigs?.getConfig("ENABLE_SINGLEINSTANCE") ? `?tenantId=${tenantId}` : "");

const getFileStoreIds = (response) => (response?.data?.files || []).map((file) => file?.fileStoreId).filter(Boolean);

// Opens the URL and returns true if it answers with a 2xx status.
// The request is aborted as soon as the status is known, so the file body is not downloaded.
const isUrlAvailable = async (url) => {
  if (!url) return false;
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  try {
    const res = await fetch(url, { method: "GET", cache: "no-store", signal: controller?.signal });
    const ok = res.ok;
    controller?.abort();
    return ok;
  } catch (e) {
    return false;
  }
};

// Gets the URL of each fileStoreId from /files/url and checks it once. Returns the ids that are not available.
const findUnavailableFiles = async (fileStoreIds, tenantId) => {
  let urlResponse;
  try {
    urlResponse = await UploadServices.Filefetch(fileStoreIds, tenantId);
  } catch (e) {
    return fileStoreIds;
  }
  const urlById = {};
  (urlResponse?.data?.fileStoreIds || []).forEach((item) => {
    // Images come back as a comma-separated list of sizes; the first one is the original.
    if (item?.id) urlById[item.id] = (item?.url || "").split(",")[0];
  });
  const results = await Promise.all(fileStoreIds.map((id) => isUrlAvailable(urlById[id] || urlResponse?.data?.[id]?.split?.(",")?.[0])));
  return fileStoreIds.filter((_, index) => !results[index]);
};

// Runs upload() once. If it succeeds, checks that the uploaded files can be opened; throws if not.
const uploadWithVerification = async (upload, expectedCount, tenantId) => {
  const response = await upload();
  const fileStoreIds = getFileStoreIds(response);

  if (fileStoreIds.length < expectedCount) {
    throw new Error(FILE_NOT_AVAILABLE_MESSAGE);
  }
  if (!isVerificationEnabled()) return response;

  const unavailable = await findUnavailableFiles(fileStoreIds, tenantId);
  if (unavailable.length > 0) {
    console.error(`[UploadServices] uploaded file not available: ${unavailable.join(",")}`);
    throw new Error(FILE_NOT_AVAILABLE_MESSAGE);
  }
  return response;
};

export const UploadServices = {
  Filestorage: async (module, filedata, tenantId) => {
    const upload = () => {
      const formData = new FormData();
      formData.append("file", filedata, filedata.name);
      formData.append("tenantId", tenantId);
      formData.append("module", module);
      return Axios({
        method: "post",
        url: `${Urls.FileStore}${getTenantInfo(tenantId)}`,
        data: formData,
        //headers: { "auth-token": Digit.UserService.getUser() ? Digit.UserService.getUser()?.access_token : null},
      });
    };

    return uploadWithVerification(upload, 1, tenantId);
  },

  MultipleFilesStorage: async (module, filesData, tenantId) => {
    const filesArray = Array.from(filesData || []).filter(Boolean);
    const upload = () => {
      const formData = new FormData();
      filesArray.forEach((fileData) => formData.append("file", fileData, fileData.name));
      formData.append("tenantId", tenantId);
      formData.append("module", module);
      return Axios({
        method: "post",
        url: `${Urls.FileStore}${getTenantInfo(tenantId)}`,
        data: formData,
        // headers: { 'Content-Type': 'multipart/form-data',"auth-token": Digit.UserService.getUser().access_token },
        headers: { "Content-Type": "multipart/form-data" },
      });
    };

    return uploadWithVerification(upload, filesArray.length, tenantId);
  },

  Filefetch: async (filesArray, tenantId) => {
    var config = {
      method: "get",
      url: `${Urls.FileFetch}${getTenantInfo(tenantId)}`,
      params: {
        tenantId: tenantId,
        fileStoreIds: filesArray?.join(","),
      },
    };
    const res = await Axios(config);
    return res;
  },
};
