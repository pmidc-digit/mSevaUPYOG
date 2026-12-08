import { Dropdown, Hamburger, NotificationBell, TopBar as TopBarComponent } from "@mseva/digit-ui-react-components";
import React, { useState, useEffect } from "react";
import "./EmployeeProfileMenu.scss";
import { useHistory, useLocation } from "react-router-dom";
import ChangeCity from "../ChangeCity";
import ChangeLanguage from "../ChangeLanguage";
import ProfessionalChangeCity from "../ProfessionalChangeCity";

const getUserInitials = (name) => {
  if (!name || typeof name !== "string") return "E";
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const TextToImg = (props) => (
  <span className="user-img-txt" onClick={props.toggleMenu} title={props.name}>
    {getUserInitials(props?.name)}
  </span>
);

const TopBar = ({
  t,
  stateInfo,
  toggleSidebar,
  isSidebarOpen,
  handleLogout,
  userDetails,
  CITIZEN,
  cityDetails,
  mobileView,
  userOptions,
  handleUserDropdownSelection,
  logoUrl,
  showLanguageChange = true,
  setSideBarScrollTop,
}) => {
  const [profilePic, setProfilePic] = React.useState(null);
  const [selectedTenant, setSelectedTenant] = React.useState(
    typeof window !== "undefined" ? t(sessionStorage.getItem("Digit.CITIZEN.COMMON.HOME.CITY")) : ""
  );

  const { data: cities, isLoading } = Digit.Hooks.useTenants();
  const cityOptions = cities?.map((city) => ({ ...city, displayName: t(city.i18nKey) }))?.filter((city) => city.code != "pb.punjab") || [];

  React.useEffect(() => {
    let cancelled = false;
    const fetchUserDetails = async () => {
      const tenant = Digit.ULBService.getCurrentTenantId();
      const uuid = userDetails?.info?.uuid;
      if (uuid) {
        try {
          const usersResponse = await Digit.UserService.userSearch(tenant, { uuid: [uuid] }, {});
          if (!cancelled && usersResponse && usersResponse.user && usersResponse.user.length) {
            const fetchedUserDetails = usersResponse.user[0];
            const userInfoString = JSON.stringify(fetchedUserDetails);
            sessionStorage.setItem("userInfoData", userInfoString);
            localStorage.setItem("user-info", userInfoString);
            const thumbs = fetchedUserDetails?.photo?.split(",").map((s) => s.trim()).filter(Boolean);
            setProfilePic(thumbs?.[0] || null);
          }
        } catch (e) {}
      }
    };
    fetchUserDetails();
    return () => {
      cancelled = true;
    };
  }, [userDetails?.info?.uuid]);
  const selectedCity = t(selectedTenant.i18nKey);
  const handleTenantChange = (tenant) => {
    if (tenant?.code) {
      setSelectedTenant(tenant.code);
      localStorage.setItem("CITIZEN.CITY", tenant.code);
      window.location.reload();
    }
  };

  const CitizenHomePageTenantId = Digit.ULBService.getCitizenCurrentTenant(true);

  const history = useHistory();
  const textScaleSteps = [50, 60, 70, 80, 90, 100, 110, 120, 130, 140, 150, 160, 170, 180, 190, 200];

  const [textScale, setTextScale] = useState(() => {
    try {
      const saved = Number(window.localStorage.getItem("digit_emp_text_scale"));
      return textScaleSteps.includes(saved) ? saved : 100;
    } catch (e) {
      return 100;
    }
  });

  useEffect(() => {
    document.documentElement.style.fontSize = textScale === 100 ? "" : `${textScale}%`;
    try {
      window.localStorage.setItem("digit_emp_text_scale", String(textScale));
    } catch (e) {}
  }, [textScale]);

  const changeTextScale = (delta) => {
    if (delta === 0) {
      setTextScale(100);
      return;
    }
    const idx = textScaleSteps.indexOf(textScale);
    const defaultIdx = textScaleSteps.indexOf(100);
    const nextIdx = Math.min(textScaleSteps.length - 1, Math.max(0, (idx === -1 ? defaultIdx : idx) + delta));
    setTextScale(textScaleSteps[nextIdx]);
  };

  const { pathname } = useLocation();

  const topbarStyle = mobileView
    ? {
        display: "flex",
        alignItems: "center",
        padding: "10px 12px",
        gap: "12px",
        background: "linear-gradient(90deg, rgba(255,255,255,0.98), rgba(250,255,250,0.98))",
        boxShadow: "0 6px 18px rgba(15, 23, 42, 0.06)",
        borderBottom: "1px solid rgba(15, 23, 42, 0.06)",
        backdropFilter: "blur(6px)",
      }
    : {
        display: "flex",
        alignItems: "center",
        padding: "10px 24px",
        gap: "16px",
      };

  const conditionsToDisableNotificationCountTrigger = () => {
    if (Digit.UserService?.getUser()?.info?.type === "EMPLOYEE") return false;
    if (Digit.UserService?.getUser()?.info?.type === "CITIZEN") {
      if (!CitizenHomePageTenantId) return false;
      else return true;
    }
    return false;
  };

  const { data: { unreadCount: unreadNotificationCount } = {}, isSuccess: notificationCountLoaded } = Digit.Hooks.useNotificationCount({
    tenantId: CitizenHomePageTenantId,
    config: {
      enabled: conditionsToDisableNotificationCountTrigger(),
    },
  });

  const updateSidebar = () => {
    if (!Digit.clikOusideFired) {
      toggleSidebar(true);
      setSideBarScrollTop(true);
    } else {
      Digit.clikOusideFired = false;
    }
  };

  function onNotificationIconClick() {
    history.push("/digit-ui/citizen/engagement/notifications");
  }

  const urlsToDisableNotificationIcon = (pathname) =>
    !!Digit.UserService?.getUser()?.access_token
      ? false
      : ["/digit-ui/citizen/select-language", "/digit-ui/citizen/select-location"].includes(pathname);

  // Get ULB details for citizen navbar
  const ulbDetails =
    typeof window !== "undefined" && sessionStorage.getItem("Digit.CITIZEN.COMMON.HOME.CITY")
      ? JSON.parse(sessionStorage.getItem("Digit.CITIZEN.COMMON.HOME.CITY"))
      : "";
  const ulbName = ulbDetails ? ulbDetails?.value?.displayName + " " + ulbDetails?.value?.city?.ulbType : "";
  const ulbLogo = ulbDetails ? ulbDetails?.value?.logoId : "https://raw.githubusercontent.com/anujkit/msevaImages/refs/heads/main/download.png";

  // Get tenant ID from localStorage CITIZEN.CITY
  const tenantId = typeof window !== "undefined" && localStorage.getItem("CITIZEN.CITY") ? localStorage.getItem("CITIZEN.CITY") : "";

  // Check if user is logged in using userDetails prop (more reliable than sessionStorage)
  const isLoggedIn = !!userDetails?.access_token;
  const userInfo = Digit.UserService.getUser()?.info;
  const isUserProfessional = window.location.href.includes("/citizen") && userInfo?.roles?.some((role) => role?.code?.startsWith("BPA"));
  const isCitizen = window.location.href.includes("/citizen");
  const userName = userInfo?.name || userInfo?.userInfo?.name || "User";
  const loggedin = userDetails?.access_token ? true : false;

  if (CITIZEN) {
    return (
      <div className="navbar" style={{ padding: "1rem 1.5rem" }}>
        <div className="center-container_navbar" style={{}}>
          <div className="left-wrapper_navbar" style={{}}>
            {isLoggedIn && <Hamburger handleClick={updateSidebar} />}
            <div className="ulb-info" style={{ display: "flex", gap: "10px", marginLeft: "1rem" }}>
              <div onClick={() => history.push("/digit-ui/citizen")} className="mseva-brand-mark">
                <img src="/digit-ui/mseva-punjab-logo.jpeg" alt="mSeva Punjab Local Government" />
              </div>
              {/* <img src={ulbLogo} alt="ULB Logo" className="ulb-logo" style={{minWidth : "25px", height : "25px"}} /> */}
              {/* <span
                className="ulb-name"
                style={
                  mobileView
                    ? {
                        display: "flex",
                        justifyContent: "center",
                        alignItems: "center",
                        fontSize: "12px",
                        whiteSpace: "nowrap",
                        maxWidth: "200px",
                        overflow: "hidden",
                        textOverflow: "ellipsis",
                      }
                    : {}
                }
              >
                {ulbName}
              </span> */}
            </div>
          </div>

          <div className="right-wrapper_navbar" style={{}}>
            {!urlsToDisableNotificationIcon(pathname) && !mobileView && (
              <div style={{ marginTop: "20px" }}>{/* <ChangeLanguage dropdown={true} /> */}</div>
            )}
            {/* {(isUserProfessional && loggedin) && (
              <div className="left">
                {!window.location.href.includes("employee/user/login") &&
                  !window.location.href.includes("employee/user/language-selection") && (
                    <ProfessionalChangeCity dropdown={true} t={t} selectedCity={ulbDetails} userInfo={userInfo} obps={true}/>
                  )}
              </div>
            )} */}
            {!mobileView && loggedin && !isUserProfessional && (
              <div className="ulb-name" style={{ paddingRight: "20px", textOverflow: "ellipsis", fontSize: "15px", whiteSpace: "nowrap" }}>
                {`Hello, ${userName}`}
              </div>
            )}
            {/* Display Tenant ID Dropdown */}
            {/* {tenantId && !mobileView && (
              <div style={{
                paddingRight: "20px",
                paddingLeft: "20px",
                borderRight: "1px solid #E0E0E0",
                display: "flex",
                alignItems: "center",
                gap: "10px"
              }}>
               
                <Dropdown
                  option={cityOptions}
                  optionKey="displayName"
                  select={handleTenantChange}
                  showArrow={true}
                  freeze={true}
                  optionCardStyles={{
                    borderRadius: "8px",
                    boxShadow: "0 4px 12px rgba(0, 0, 0, 0.15)",
                    border: "1px solid #E5E7EB",
                    padding: "8px 0"
                  }}
                  customSelector={
                    <div style={{
                      cursor: "pointer",
                      color: "#1F2937",
                      fontSize: "13px",
                      fontWeight: "500",
                      display: "flex",
                      alignItems: "center",
                      gap: "6px",
                      padding: "6px 10px",
                      borderRadius: "6px",
                      transition: "all 0.2s ease",
                      backgroundColor: "transparent",
                      border: "1px solid transparent"
                    }}>
                      {selectedCity}
                    </div>
                  }
                />
              </div>
            )} */}
            {tenantId && !mobileView && isCitizen && (
              <div className="left">
                <ProfessionalChangeCity dropdown={true} t={t} selectedCity={ulbDetails} userInfo={userInfo} obps={false} />
              </div>
            )}
            {!urlsToDisableNotificationIcon(pathname) && (
              <div className="notification-wrapper" onClick={onNotificationIconClick}>
                {notificationCountLoaded && unreadNotificationCount ? (
                  <span className="notification-count">{unreadNotificationCount < 99 ? unreadNotificationCount : 99}</span>
                ) : null}
                <NotificationBell />
              </div>
            )}
            {/* <img
              src={'https://in-egov-assets.s3.ap-south-1.amazonaws.com/images/Upyog-logo.png'}
              alt="mSeva"
              className="upyog-logo"
            /> */}
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="topbar digit-emp-topbar" style={topbarStyle}>
      {mobileView ? (
        <div className="digit-emp-hamburger-wrap">
          <Hamburger handleClick={toggleSidebar} color="#1e3a8a" />
        </div>
      ) : null}
      <div onClick={() => history.push("/digit-ui/employee")} className="employee-mseva-brand-mark">
        <img src="/digit-ui/mseva-punjab-logo-cropped.jpeg" alt="mSeva Punjab Local Government" />
      </div>
      <span style={{ display: "flex", alignItems: "center", justifyContent: "space-between", width: "100%", minWidth: 0 }}>
        {loggedin && (
          <div className="employee-topbar-greeting" title={userDetails?.info?.name || userDetails?.info?.userInfo?.name || "Employee"}>
            <div className="digit-emp-topbar-greet-main">
              {t("Hi")}, <strong>{userDetails?.info?.name || userDetails?.info?.userInfo?.name || "Employee"}</strong> <span aria-hidden="true">👋</span>
            </div>
            <div className="digit-emp-topbar-greet-sub">
              {t("ES_COMMON_WELCOME_TO_MSEVA") !== "ES_COMMON_WELCOME_TO_MSEVA" ? t("ES_COMMON_WELCOME_TO_MSEVA") : "Welcome to mSeva"}
            </div>
          </div>
        )}
        {!loggedin && (
          <p className="ulb" style={mobileView ? { fontSize: "14px", display: "inline-block" } : {}}>
            {t(`MYCITY_${stateInfo?.code?.toUpperCase()}_LABEL`)} {t(`MYCITY_STATECODE_LABEL`)}
          </p>
        )}
        {!mobileView && (
          <div className={mobileView ? "right" : "flex-right right w-80 column-gap-15"} style={!loggedin ? { width: "80%" } : {}}>
            <div className="digit-emp-text-zoom" role="group" aria-label="Text size controls">
              <button
                type="button"
                className={`digit-emp-zoom-btn${textScale < 100 ? " is-active" : ""}`}
                onClick={() => changeTextScale(-1)}
                disabled={textScale <= 50}
                title={`Decrease text size (${textScale}%)`}
                aria-label="Decrease text size"
              >
                A-
              </button>
              <button
                type="button"
                className={`digit-emp-zoom-btn${textScale === 100 ? " is-active" : ""}`}
                onClick={() => changeTextScale(0)}
                title={`Reset text size (${textScale}%)`}
                aria-label="Reset text size"
              >
                A
              </button>
              <button
                type="button"
                className={`digit-emp-zoom-btn${textScale > 100 ? " is-active" : ""}`}
                onClick={() => changeTextScale(1)}
                disabled={textScale >= 200}
                title={`Increase text size (${textScale}%)`}
                aria-label="Increase text size"
              >
                A+
              </button>
            </div>
            <div className="left">
              {!window.location.href.includes("employee/user/login") && !window.location.href.includes("employee/user/language-selection") && (
                <ChangeCity dropdown={true} t={t} />
              )}
            </div>
            {/* <div className="left">{showLanguageChange && <ChangeLanguage dropdown={true} />}</div> */}

            {userDetails?.access_token && (
              <div className="left">
                <Dropdown
                  className="employee-profile-menu"
                  option={userOptions}
                  optionKey={"name"}
                  select={handleUserDropdownSelection}
                  showArrow={true}
                  freeze={true}
                  style={mobileView ? { right: 0 } : {}}
                  optionCardStyles={{ left: "auto", right: 0 }}
                  customSelector={
                    !profilePic ? (
                      <TextToImg name={userDetails?.info?.name || userDetails?.info?.userInfo?.name || "Employee"} />
                    ) : (
                      <img
                        src={profilePic}
                        alt={userDetails?.info?.name || "Employee"}
                        onError={() => setProfilePic(null)}
                        style={{ height: "38px", width: "38px", borderRadius: "50%", objectFit: "cover" }}
                      />
                    )
                  }
                />
              </div>
            )}
            <div className="left"></div>
          </div>
        )}
      </span>
    </div>
  );
};

export default TopBar;
