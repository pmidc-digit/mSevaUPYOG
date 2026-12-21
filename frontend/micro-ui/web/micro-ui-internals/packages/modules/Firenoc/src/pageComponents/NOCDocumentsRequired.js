import React, { use, useEffect, useState, useMemo } from "react";
import {
  CardLabel,
  Dropdown,
  UploadFile,
  Toast,
  Loader,
  FormStep,
  LabelFieldPair,
  MultiUploadWrapper,
  CitizenInfoLabel,
  ViewsIcon,
  CardSectionSubText,
  CardSectionHeader,
  CardSubHeader
} from "@mseva/digit-ui-react-components";
import { useSelector } from "react-redux";
import { pdfDownloadLink } from "../utils";
import NOCCustomUploadFile from "./NOCCustomUploadFile";

const NOCDocumentsRequired = ({ t, config, onSelect, userType, formData, setError: setFormError, clearErrors: clearFormErrors, formState }) => {
  const tenantId = Digit.ULBService.getStateId();
  const [documents, setDocuments] = useState(formData?.documents?.documents);
 
  const [error, setError] = useState(null);
  const [enableSubmit, setEnableSubmit] = useState(true);
  const [checkRequiredFields, setCheckRequiredFields] = useState(false);

  const stateId = Digit.ULBService.getStateId();

  const { isLoading, data } = Digit.Hooks.pt.usePropertyMDMS(stateId, "NOC", ["Documents"]);


  const currentStepData= useSelector((state)=>state?.noc?.NOCNewApplicationFormReducer?.formData)|| {};

const isFirm = currentStepData?.applicationDetails?.owners?.some((owner) => {
  const code = owner?.ownerType?.code != null ? owner.ownerType.code : owner?.ownerType;

  return String(code).toLowerCase() === "firm";
});
  const isVacant=currentStepData?.siteDetails?.buildingStatus?.code === "VACANT" || false;
  

  let filteredDocuments = isVacant ? data?.NOC?.Documents?.filter((doc)=> doc.code !== "OWNER.BUILDINGDRAWING") : data?.NOC?.Documents;
  if (isFirm) {
    filteredDocuments = filteredDocuments?.map(doc => doc.code === "OWNER.AUTHORIZATIONLETTER" ? { ...doc, required: true } : doc);
  }
  filteredDocuments = filteredDocuments?.sort((a, b) => (a.order || 0) - (b.order || 0));


  useEffect(() => {
    setDocuments((prev) => {
      const arr = Array.isArray(prev) ? prev : [];
      const hasAuth = arr.some((d) => d.documentType === "OWNER.AUTHORIZATIONLETTER");
      if (isFirm && !hasAuth) {
        return [...arr, { documentType: "OWNER.AUTHORIZATIONLETTER", filestoreId: "", documentUid: "", documentAttachment: "" }];
      } else if (!isFirm && hasAuth) {
        return arr.filter((d) => d.documentType !== "OWNER.AUTHORIZATIONLETTER");
      }

      return arr;
    });
  }, [isFirm]);


  const handleSubmit = () => {
    let document = formData.documents;
    let documentStep;
    documentStep = { ...document, documents: documents };
    onSelect(config.key, documentStep);
  };
  const onSkip = () => onSelect();
  function onAdd() {}

  useEffect(() => {
    let count = 0;
    data?.PetService?.Documents?.map((doc) => {
      doc.hasDropdown = true;

      let isRequired = false;

      documents?.map((data) => {
        if (doc.required && data?.documentType.includes(doc.code)) isRequired = true;
      });
      if (!isRequired && doc.required) count = count + 1;
    });
    if ((count == "0" || count == 0) && documents?.length > 0) setEnableSubmit(false);
    else setEnableSubmit(true);
  }, [documents, checkRequiredFields]);

  //logic for buildingStatus
  useEffect(() => {
  const currentStatus = currentStepData?.siteDetails?.buildingStatus?.code;

  if (currentStatus === "VACANT") {
    // Remove OWNER.BUILDINGDRAWING from documents state so that it can be updated in redux accoordingly
    setDocuments((prevDocs) =>
      prevDocs?.filter((doc) => doc.documentType !== "OWNER.BUILDINGDRAWING")
    );
  }
}, [currentStepData?.siteDetails?.buildingStatus?.code]);

  //logic for preview image feature
  const documentObj = {
  value: {
    workflowDocs: documents?.map(doc => ({
      documentType: doc.documentType,
      filestoreId: doc.filestoreId,
      documentUid: doc.documentUid,
      documentAttachment: doc.documentAttachment,
      order:doc?.order
    }))
   }
 };

 const { isLoading: isDocLoading, data: docPreviewData } = Digit.Hooks.noc.useNOCDocumentSearch(documentObj);

 const documentLinks = documents?.map(doc => ({
  code: doc.documentType,
  link: pdfDownloadLink(docPreviewData?.pdfFiles, doc.filestoreId)
 }));


  return (
    <div>
      {/* <Timeline currentStep={4} /> */}
      {!isLoading ? (
        <FormStep t={t} config={config} onSelect={handleSubmit} onSkip={onSkip} isDisabled={enableSubmit} onAdd={onAdd}>
          {filteredDocuments?.map((document, index) => {
            return (
              <div className="bpa-doc-required-card">
              <PTRSelectDocument
                key={index}
                document={document}
                t={t}
                error={error}
                setError={setError}
                setDocuments={setDocuments}
                documents={documents}
                setCheckRequiredFields={setCheckRequiredFields}
                handleSubmit={handleSubmit}
                previewLink={documentLinks?.find(link => link.code === document.code)?.link}
              />
              </div>
            );
          })}
          {error && <Toast label={error} isDleteBtn={true} onClose={() => setError(null)} error />}
        </FormStep>
      ) : (
        <Loader />
      )}
    </div>
  );
};

function PTRSelectDocument({ t, document: doc, setDocuments, setError, documents, action, formData, handleSubmit, id, previewLink }) {
  const filteredDocument = documents?.filter((item) => item?.documentType?.includes(doc?.code))[0];


  const tenantId = Digit.ULBService.getCurrentTenantId();
  const [selectedDocument, setSelectedDocument] = useState(
    filteredDocument
      ? { ...filteredDocument, active: doc?.active === true, code: filteredDocument?.documentType , order: doc?.order }
      : doc?.dropdownData?.length === 1
      ? doc?.dropdownData[0]
      : {}
  );

  const [file, setFile] = useState(null);
  const [uploadedFile, setUploadedFile] = useState(() => filteredDocument?.filestoreId || null);

  const handlePTRSelectDocument = (value) => setSelectedDocument(value);

  function selectfile(e) {
    const selectedFile = e.target.files[0];

    if (!selectedFile) return;

    setFile(selectedFile);
  }

  const { dropdownData } = doc;

  var dropDownData = dropdownData;

  const [isHidden, setHidden] = useState(false);
  const [getLoading, setLoading] = useState(false);

  useEffect(() => {
    if (selectedDocument?.code) {
      setDocuments((prev) => {
        const filteredDocumentsByDocumentType = prev?.filter((item) => item?.documentType !== selectedDocument?.code);

        if (uploadedFile?.length === 0 || uploadedFile === null) {
          return filteredDocumentsByDocumentType;
        }

        const filteredDocumentsByFileStoreId = filteredDocumentsByDocumentType?.filter((item) => item?.fileStoreId !== uploadedFile) || [];
        return [
          ...filteredDocumentsByFileStoreId,
          {
            documentType: selectedDocument?.code,
            filestoreId: uploadedFile,
            documentUid: uploadedFile,
            documentAttachment: uploadedFile,
            order: doc?.order
          },
        ];
      });
    }
  }, [uploadedFile, selectedDocument]);

  useEffect(() => {
    if (documents?.length > 0) {
      handleSubmit();
    }
  }, [documents]);

  useEffect(() => {
    if (action === "update") {
      const originalDoc = formData?.originalData?.documents?.filter((e) => e.documentType.includes(doc?.code))[0];
      const docType = dropDownData
        .filter((e) => e.code === originalDoc?.documentType)
        .map((e) => ({ ...e, i18nKey: e?.code?.replaceAll(".", "_") }))[0];
      if (!docType) setHidden(true);
      else {
        setSelectedDocument(docType);
        setUploadedFile(originalDoc?.fileStoreId);
      }
    } else if (action === "create") {
    }
  }, []);

  useEffect(() => {
    if (!doc?.hasDropdown) {
      setSelectedDocument({ code: doc?.code, i18nKey: doc?.code?.replaceAll(".", "_") });
      // setHidden(true);
    }
  }, []);

  useEffect(() => {
    (async () => {
      setError(null);
      if (file) {
        setLoading(true);
        if (file.size >= 5242880) {
          setLoading(false);
          setError(t("CS_MAXIMUM_UPLOAD_SIZE_EXCEEDED"));
          // if (!formState.errors[config.key]) setFormError(config.key, { type: doc?.code });
        } else {
          try {
            setUploadedFile(null);
            const response = await Digit.UploadServices.Filestorage("NOC", file, Digit.ULBService.getStateId());
            setLoading(false);
            if (response?.data?.files?.length > 0) {
              setUploadedFile(response?.data?.files[0]?.fileStoreId);
            } else {
              setError(t("CS_FILE_UPLOAD_ERROR"));
            }
          } catch (err) {
            setLoading(false);
            setError(t("CS_FILE_UPLOAD_ERROR"));
          }
        }
      }
    })();
  }, [file]);

  useEffect(() => {
    if (isHidden) setUploadedFile(null);
  }, [isHidden]);

  return (
      <div className="bpa-doc-required-wrapper">
      {getLoading && <Loader />}

        <LabelFieldPair>
          <CardLabel className="bpa-doc-required-label">
            {t(doc?.code.replaceAll(".", "_"))} {doc?.required && <span className="requiredField">*</span>} 
          </CardLabel>

      <div className="bpa-doc-required-field">
        {(doc?.code === "OWNER.OWNERPHOTO" || doc?.code === "OWNER.SITEPHOTOGRAPHONE" || doc?.code === "OWNER.SITEPHOTOGRAPHTWO") ? (
         <NOCCustomUploadFile
            id={"noc-doc"}
            onUpload={selectfile}
            onDelete={() => {
              setUploadedFile(null);
            }}
            uploadedFile={uploadedFile}
            message={uploadedFile ? `1 ${t(`CS_ACTION_FILEUPLOADED`)}` : t(`CS_ACTION_NO_FILEUPLOADED`)}
            textStyles={{ width: "100%" }}
            accept=".jpg, .jpeg, .png"
          />
        ):(
          <NOCCustomUploadFile
            id={"noc-doc"}
            onUpload={selectfile}
            onDelete={() => {
              setUploadedFile(null);
            }}
            uploadedFile={uploadedFile}
            message={uploadedFile ? `1 ${t(`CS_ACTION_FILEUPLOADED`)}` : t(`CS_ACTION_NO_FILEUPLOADED`)}
            textStyles={{ width: "100%" }}
            accept=".pdf, .jpeg, .jpg, .png"
          />
        )}
      </div>
     
      {doc?.code === "OWNER.OWNERPHOTO" || doc?.code === "OWNER.SITEPHOTOGRAPHONE" || doc?.code === "OWNER.SITEPHOTOGRAPHTWO"  ? (<p style={{ padding: "10px", fontSize: "14px" }}>{t("Only .png, .jpeg, .jpg files are accepted with maximum size of 5 MB")}</p>) : (<p style={{ padding: "10px", fontSize: "14px" }}>{t("Only .pdf, .png, .jpeg, .jpg files are accepted with maximum size of 5 MB")}</p>)}
     

      </LabelFieldPair>
    </div>
  );
}

export default NOCDocumentsRequired;
