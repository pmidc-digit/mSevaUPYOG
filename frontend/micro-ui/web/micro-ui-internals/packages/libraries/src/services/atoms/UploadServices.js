import Axios from "axios";
import Urls from "./urls";

/*
 * Upload safety check
 * -------------------
 * Filestore can return a fileStoreId even when the object is later missing from the
 * MinIO bucket. After every upload we read the file back through
 * GET /filestore/v1/files/id, which streams the object from MinIO (unlike /files/url,
 * which only signs a URL and never checks existence). If the read fails we retry the
 * check, then re-upload, and finally throw so the caller shows its upload error
 * instead of saving a broken fileStoreId.
 *
 * Can be switched off with globalConfigs "DISABLE_UPLOAD_VERIFICATION" = true.
 */
const MAX_UPLOAD_ATTEMPTS = 2; // first upload + 1 re-upload
const MAX_VERIFY_ATTEMPTS = 3; // per upload
const VERIFY_RETRY_DELAY_MS = 1000;

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const isVerificationEnabled = () => !window?.globalConfigs?.getConfig?.("DISABLE_UPLOAD_VERIFICATION");

const getTenantInfo = (tenantId) => (window?.globalConfigs?.getConfig("ENABLE_SINGLEINSTANCE") ? `?tenantId=${tenantId}` : "");

const getFileStoreIds = (response) => (response?.data?.files || []).map((file) => file?.fileStoreId).filter(Boolean);

// Returns true only if filestore can actually read the object back from the bucket.
// The request is aborted as soon as the status is known, so the file body is not downloaded.
const isFileReadable = async (fileStoreId, tenantId) => {
  const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
  try {
    const url = `${Urls.FileStore}/id?tenantId=${encodeURIComponent(tenantId)}&fileStoreId=${encodeURIComponent(fileStoreId)}`;
    const res = await fetch(url, { method: "GET", cache: "no-store", credentials: "same-origin", signal: controller?.signal });
    const ok = res.ok;
    controller?.abort();
    return ok;
  } catch (e) {
    return false;
  }
};

const verifyFilesStored = async (fileStoreIds, tenantId) => {
  let pending = [...fileStoreIds];
  for (let attempt = 1; attempt <= MAX_VERIFY_ATTEMPTS && pending.length > 0; attempt++) {
    if (attempt > 1) await wait(VERIFY_RETRY_DELAY_MS);
    const results = await Promise.all(pending.map((id) => isFileReadable(id, tenantId)));
    pending = pending.filter((_, index) => !results[index]);
  }
  return pending; // ids that could not be verified
};

// Runs upload(), checks the response and the stored files; re-uploads once on failure.
const uploadWithVerification = async (upload, expectedCount, tenantId) => {
  let lastError = null;
  for (let attempt = 1; attempt <= MAX_UPLOAD_ATTEMPTS; attempt++) {
    try {
      const response = await upload();
      const fileStoreIds = getFileStoreIds(response);

      if (fileStoreIds.length < expectedCount) {
        throw new Error(`File upload failed: expected ${expectedCount} fileStoreId(s), received ${fileStoreIds.length}`);
      }
      if (!isVerificationEnabled()) return response;

      const missing = await verifyFilesStored(fileStoreIds, tenantId);
      if (missing.length === 0) return response;

      throw new Error(`File upload failed: file not found in storage (${missing.join(",")})`);
    } catch (error) {
      lastError = error;
      console.error(`[UploadServices] upload attempt ${attempt}/${MAX_UPLOAD_ATTEMPTS} failed:`, error?.message || error);
    }
  }
  throw lastError;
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
