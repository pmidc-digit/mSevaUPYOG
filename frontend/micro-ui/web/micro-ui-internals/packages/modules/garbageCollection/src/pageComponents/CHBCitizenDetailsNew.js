import React, { useCallback, useEffect, useState } from "react";
import {
  TextInput,
  CardLabel,
  MobileNumber,
  TextArea,
  ActionBar,
  SubmitBar,
  LabelFieldPair,
  ProfileSelectPopup,
  getDefaultProfile,
} from "@mseva/digit-ui-react-components";
import { Controller, useForm } from "react-hook-form";
import { useDispatch } from "react-redux";
import { useHistory } from "react-router-dom";
import { UPDATE_GarbageApplication_FORM } from "../../redux/action/GarbageApplicationActions";
import { Loader } from "../components/Loader";

const CHBCitizenDetailsNew = ({ t, goNext, currentStepData, onGoBack }) => {
  const dispatch = useDispatch();
  const isCitizen = window.location.href.includes("citizen");
  const user = Digit.UserService.getUser();
  const tenantId = window.location.href.includes("citizen")
    ? window.localStorage.getItem("CITIZEN.CITY")
    : window.localStorage.getItem("Employee.tenant-id");
  const userInfoData = JSON.parse(sessionStorage.getItem("userInfoData") || "{}");

  const history = useHistory();
  const [loader, setLoader] = useState(false);
  const [profiles, setProfiles] = useState([]);
  const [selectedProfile, setSelectedProfile] = useState(null);
  const [defaultProfileId, setDefaultProfileId] = useState(null);
  const [profileMobile, setProfileMobile] = useState("");
  const [showProfilePopup, setShowProfilePopup] = useState(false);

  const pathname = history?.location?.pathname || "";
  const applicationNumber = pathname?.split("/").pop(); // ✅ Extracts the last segment


  const {
    control,
    handleSubmit,
    setValue,
    formState: { errors },
    getValues,
    clearErrors,
  } = useForm({
    defaultValues: {
      name: (isCitizen && userInfoData?.name) || "",
      emailId: (isCitizen && userInfoData?.emailId) || "",
      mobileNumber: (isCitizen && userInfoData?.mobileNumber) || "",
      address: (isCitizen && userInfoData?.permanentAddress) || "",
    },
  });

  const fetchChallans = async (filters) => {
    setLoader(true);
    try {
      const responseData = await Digit.GCService.search({ tenantId, filters });

      dispatch(UPDATE_GarbageApplication_FORM("apiResponseData", responseData?.GarbageConnection?.[0]));
      // setChallanData(responseData?.GarbageConnection?.[0]);
      setLoader(false);
    } catch (error) {

      setLoader(false);
    }
  };

  useEffect(() => {

    if (applicationNumber) {

      const filters = {};
      filters.applicationNumber = applicationNumber;
      fetchChallans(filters);
    }
  }, [applicationNumber]);

  const onSubmit = async (data) => {

    goNext(data);
  };

  useEffect(() => {

    const formattedData = currentStepData?.ownerDetails;
    const apiRes = currentStepData?.apiResponseData;
    if (formattedData) {
      setValue("address", formattedData?.address);
      setValue("emailId", formattedData?.emailId);
      setValue("mobileNumber", formattedData?.mobileNumber);
      setValue("name", formattedData?.name);
    }
    if (apiRes) {
      setValue("address", apiRes?.connectionHolders?.[0]?.permanentAddress);
      setValue("emailId", apiRes?.connectionHolders?.[0]?.emailId);
      setValue("mobileNumber", apiRes?.connectionHolders?.[0]?.mobileNumber);
      setValue("name", apiRes?.connectionHolders?.[0]?.name);
    }
  }, [currentStepData, setValue]);

  const fillFromProfile = (profile) => {
    if (!profile) return;
    setValue("name", profile.name || "");
    setValue("emailId", profile.emailId || "");
    setValue("address", profile.permanentAddress || "");
    clearErrors(["name", "emailId", "address"]);
  };

  const handleMobileChange = async (value) => {
    setLoader(true);
    try {
      // Search by mobile number only, so every profile linked to it is returned
      const userData = await Digit.UserService.userSearch(tenantId, { mobileNumber: value, userType: "CITIZEN" }, {});
      const users = userData?.user || [];

      if (users.length === 1) {
        fillFromProfile(users[0]);
      } else if (users.length > 1) {
        // Default = the profile whose userName is the mobile number; show it first
        const defaultProfile = getDefaultProfile(users, value);
        setProfiles(defaultProfile ? [defaultProfile, ...users.filter((u) => u !== defaultProfile)] : users);
        setSelectedProfile(defaultProfile);
        setDefaultProfileId(defaultProfile?.uuid || null);
        setProfileMobile(value);
        setShowProfilePopup(true);
      }
      setLoader(false);
    } catch (error) {
      setLoader(false);
    }
  };

  const closeProfilePopup = useCallback(() => setShowProfilePopup(false), []);

  const onProfileContinue = () => {
    fillFromProfile(selectedProfile);
    setShowProfilePopup(false);
  };

  // const isCitizen = window.location.href.includes("citizen");

  return (
    <React.Fragment>
      <form className="employeeCard" onSubmit={handleSubmit(onSubmit)}>
        <div className="gc-citizen-details-form">
          {/* Mobile Number */}
          <LabelFieldPair>
            <CardLabel className="card-label-smaller">
              {`${t("NOC_APPLICANT_MOBILE_NO_LABEL")}`} <span className="gc-style-31981a7d51">*</span>
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="mobileNumber"
                rules={{
                  required: "Mobile number is required",
                  pattern: {
                    value: /^[6-9]\d{9}$/,
                    message: "Enter a valid 10-digit mobile number",
                  },
                }}
                render={(props) => (
                  <MobileNumber
                    fullWidth
                    value={props.value}
                    onChange={(e) => {
                      props.onChange(e);
                      setValue("name", "");
                      if (e.length === 10) {
                        handleMobileChange(e);
                      }
                    }}
                    onBlur={props.onBlur}
                    t={t}
                  />
                )}
              />
              {errors?.mobileNumber && <p className="gc-style-ed9ef6a95c">{errors.mobileNumber.message}</p>}
            </div>
          </LabelFieldPair>

          {/* Name */}
          <LabelFieldPair>
            <CardLabel className="card-label-smaller">
              {`${t("BPA_BASIC_DETAILS_APPLICATION_NAME_LABEL")}`} <span className="gc-style-31981a7d51">*</span>
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="name"
                rules={{
                  required: "Name is required",
                  minLength: { value: 2, message: "Name must be at least 2 characters" },
                }}
                render={(props) => (
                  <TextInput
                    value={props.value}
                    error={errors?.name?.message}
                    onChange={(e) => {
                      props.onChange(e.target.value);
                    }}
                    onBlur={(e) => {
                      props.onBlur(e);
                    }}
                    t={t}
                  />
                )}
              />
              {errors?.name && <p className="gc-style-ed9ef6a95c">{errors.name.message}</p>}
            </div>
          </LabelFieldPair>

          {/* Email */}
          <LabelFieldPair>
            <CardLabel className="card-label-smaller">
              {`${t("NOC_APPLICANT_EMAIL_LABEL")}`}
              {/* <span style={{ color: "red" }}>*</span> */}
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="emailId"
                rules={{
                  // required: "Email is required",
                  pattern: {
                    value: /^(?!\.)(?!.*\.\.)[a-zA-Z0-9._%+-]+@[a-zA-Z0-9-]+(\.[a-zA-Z]{2,})+$/,
                    message: "Invalid email format",
                  },
                }}
                render={(props) => (
                  <TextInput
                    value={props.value}
                    onChange={(e) => {
                      props.onChange(e.target.value);
                    }}
                    onBlur={(e) => {
                      props.onBlur(e);
                    }}
                    t={t}
                  />
                )}
              />
              {errors?.emailId && <p className="gc-style-ed9ef6a95c">{errors.emailId.message}</p>}
            </div>
          </LabelFieldPair>

          {/* Address */}
          <LabelFieldPair>
            <CardLabel className="card-label-smaller">
              {`${t("PT_COMMON_COL_ADDRESS")}`} <span className="gc-style-31981a7d51">*</span>
            </CardLabel>
            <div className="form-field">
              <Controller
                control={control}
                name="address"
                rules={{
                  required: "Address is required",
                  minLength: { value: 5, message: "Address must be at least 5 characters" },
                }}
                render={(props) => (
                  <TextArea
                    name="address"
                    value={props.value}
                    onChange={(e) => {
                      props.onChange(e.target.value);
                    }}
                    onBlur={(e) => {
                      props.onBlur(e);
                    }}
                    t={t}
                  />
                )}
              />
              {errors?.address && <p className="gc-style-ed9ef6a95c">{errors.address.message}</p>}
            </div>
          </LabelFieldPair>
        </div>
        <ActionBar>
          <SubmitBar label="Next" submit="submit" />
        </ActionBar>
      </form>
      {showProfilePopup && (
        <ProfileSelectPopup
          profiles={profiles}
          mobileNumber={profileMobile}
          selectedProfile={selectedProfile}
          defaultProfileId={defaultProfileId}
          onSelect={setSelectedProfile}
          onContinue={onProfileContinue}
          onClose={closeProfilePopup}
          title="Select profile"
          continueLabel="Use this profile"
        />
      )}
      {loader && <Loader page={true} />}
    </React.Fragment>
  );
};

export default CHBCitizenDetailsNew;
