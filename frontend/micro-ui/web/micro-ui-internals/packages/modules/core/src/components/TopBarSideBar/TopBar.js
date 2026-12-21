import { Dropdown, Hamburger, NotificationBell, TopBar as TopBarComponent } from "@mseva/digit-ui-react-components";
import React, { useState, useEffect } from "react";
import "./EmployeeProfileMenu.scss";
import "./CitizenTopBar.scss";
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
  const textScaleStorageKey = CITIZEN ? "digit_cit_text_scale" : "digit_emp_text_scale";

  const [textScale, setTextScale] = useState(() => {
    try {
      const saved = Number(window.localStorage.getItem(textScaleStorageKey));
      return textScaleSteps.includes(saved) ? saved : 100;
    } catch (e) {
      return 100;
    }
  });

  useEffect(() => {
    document.documentElement.style.fontSize = textScale === 100 ? "" : `${textScale}%`;
    try {
      window.localStorage.setItem(textScaleStorageKey, String(textScale));
    } catch (e) {}
  }, [textScale, textScaleStorageKey]);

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

  const citizenPortalSubtitle = isUserProfessional
    ? t("BPA_CITIZEN_PROFESSIONAL_PORTAL") !== "BPA_CITIZEN_PROFESSIONAL_PORTAL"
      ? t("BPA_CITIZEN_PROFESSIONAL_PORTAL")
      : "Professional Portal"
    : t("CS_COMMON_CITIZEN_SERVICES") !== "CS_COMMON_CITIZEN_SERVICES"
    ? t("CS_COMMON_CITIZEN_SERVICES")
    : "Citizen Services";

  if (CITIZEN) {
    return (
      <div className="navbar digit-cit-topbar">
        <div className="digit-cit-topbar-inner">
          <div className="digit-cit-topbar-left">
            {isLoggedIn && (
              <div className="digit-cit-hamburger-wrap">
                <Hamburger handleClick={updateSidebar} color="#166534" />
              </div>
            )}
            <div onClick={() => history.push("/digit-ui/citizen")} className="digit-cit-brand-mark" role="button" tabIndex={0}>
              <img src="/digit-ui/mseva-punjab-logo-cropped.jpeg" alt="mSeva Punjab Local Government" />
            </div>
            <div className="digit-cit-greeting" title={loggedin ? userName : "mSeva Punjab Citizen Services"}>
              <div className="digit-cit-greet-main">
                {loggedin ? (
                  <React.Fragment>
                    {t("CS_COMMON_HELLO") !== "CS_COMMON_HELLO" ? t("CS_COMMON_HELLO") : "Hello"},{" "}
                    <strong>{userName}</strong>
                  </React.Fragment>
                ) : (
                  <strong>mSeva Punjab</strong>
                )}
              </div>
              <div className="digit-cit-portal-pill">
                <span className="digit-cit-portal-dot" aria-hidden="true" />
                <span>{loggedin ? citizenPortalSubtitle : "Citizen Portal"}</span>
              </div>
            </div>
          </div>

          <div className="digit-cit-topbar-right">
            {!mobileView && (
              <div className="digit-cit-text-zoom" role="group" aria-label="Text size controls">
                <button
                  type="button"
                  className={`digit-cit-zoom-btn${textScale < 100 ? " is-active" : ""}`}
                  onClick={() => changeTextScale(-1)}
                  disabled={textScale <= 50}
                  title={`Decrease text size (${textScale}%)`}
                  aria-label="Decrease text size"
                >
                  A-
                </button>
                <button
                  type="button"
                  className={`digit-cit-zoom-btn${textScale === 100 ? " is-active" : ""}`}
                  onClick={() => changeTextScale(0)}
                  title={`Reset text size (${textScale}%)`}
                  aria-label="Reset text size"
                >
                  A
                </button>
                <button
                  type="button"
                  className={`digit-cit-zoom-btn${textScale > 100 ? " is-active" : ""}`}
                  onClick={() => changeTextScale(1)}
                  disabled={textScale >= 200}
                  title={`Increase text size (${textScale}%)`}
                  aria-label="Increase text size"
                >
                  A+
                </button>
              </div>
            )}

            {tenantId && !mobileView && isCitizen && (
              <div className="digit-cit-city-wrap">
                <ProfessionalChangeCity dropdown={true} t={t} selectedCity={ulbDetails} userInfo={userInfo} obps={false} />
              </div>
            )}

            {!urlsToDisableNotificationIcon(pathname) && (
              <button
                type="button"
                className="digit-cit-notif-btn"
                onClick={onNotificationIconClick}
                aria-label="Notifications"
                title={t("CS_HEADER_NOTIFICATIONS") !== "CS_HEADER_NOTIFICATIONS" ? t("CS_HEADER_NOTIFICATIONS") : "Notifications"}
              >
                <NotificationBell />
                {notificationCountLoaded && unreadNotificationCount ? (
                  <span className="digit-cit-notif-count">{unreadNotificationCount < 99 ? unreadNotificationCount : "99+"}</span>
                ) : null}
              </button>
            )}

            {!mobileView && loggedin && (
              <div className="digit-cit-profile-wrap">
                <Dropdown
                  className="employee-profile-menu digit-cit-profile-menu"
                  option={userOptions}
                  optionKey={"name"}
                  select={handleUserDropdownSelection}
                  showArrow={true}
                  freeze={true}
                  optionCardStyles={{ left: "auto", right: 0 }}
                  customSelector={
                    !profilePic ? (
                      <TextToImg name={userName} />
                    ) : (
                      <img
                        src={profilePic}
                        alt={userName}
                        onError={() => setProfilePic(null)}
                        className="digit-cit-avatar-img"
                      />
                    )
                  }
                />
              </div>
            )}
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
