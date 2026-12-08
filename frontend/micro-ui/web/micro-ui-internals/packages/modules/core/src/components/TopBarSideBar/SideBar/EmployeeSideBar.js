import React, { useRef, useEffect, useState } from "react";
import SubMenu from "./SubMenu";
import ChangeCity from "../../ChangeCity";
import {
  Loader,
  SearchIcon,
  ArrowForward,
  HomeIcon,
  ComplaintIcon,
  BPAHomeIcon,
  PropertyHouse,
  CaseIcon,
  ReceiptIcon,
  PersonIcon,
  DocumentIconSolid,
  DropIcon,
  CollectionsBookmarIcons,
  FinanceChartIcon,
  CollectionIcon,
} from "@mseva/digit-ui-react-components";
import { useTranslation } from "react-i18next";
import { useHistory } from "react-router-dom";

// Old rainmaker report menu links ("report/{module}/{report}", "report-v2/{module}/{report}")
// open in the new reports module instead of the old /employee/report app.
const REPORT_URL_PATTERN = /^\/?(report|report-v2)\/([^/?#]+)\/([^/?#]+)\/?$/;
const mapReportUrl = (url) => {
  const match = typeof url === "string" ? url.trim().match(REPORT_URL_PATTERN) : null;
  return match ? `/digit-ui/employee/reports/${match[1]}/${match[2]}/${match[3]}` : url;
};
import _ from "lodash";
const { some, orderBy } = _;

const EmployeeSideBar = ({ mobileView, isSidebarOpen, toggleSidebar, handleLogout }) => {
  const history = useHistory();
  const sidebarRef = useRef(null);
  const searchInputRef = useRef(null);
  const { isLoading, data } = Digit.Hooks.useAccessControl();
  const [search, setSearch] = useState("");
  const [currentPath, setCurrentPath] = useState("");
  const { t } = useTranslation();

  useEffect(() => {
    const onKeyDown = (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        if (sidebarRef.current && !mobileView) {
          expandNav();
        }
        setTimeout(() => {
          searchInputRef.current?.focus();
        }, 40);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [mobileView]);

  const IconsObject = {
    home: <HomeIcon />,
    announcement: <ComplaintIcon />,
    business: <BPAHomeIcon />,
    store: <PropertyHouse />,
    assignment: <CaseIcon />,
    receipt: <ReceiptIcon />,
    "business-center": <PersonIcon />,
    description: <DocumentIconSolid />,
    "water-tap": <DropIcon />,
    "collections-bookmark": <CollectionsBookmarIcons />,
    "insert-chart": <FinanceChartIcon />,
    edcr: <CollectionIcon />,
    collections: <CollectionIcon />,
  };

  useEffect(() => {
    if (isLoading) return;
    if (sidebarRef.current && !mobileView) {
      sidebarRef.current.style.cursor = "pointer";
      collapseNav();
    }
  }, [isLoading, mobileView]);

  const expandNav = () => {
    sidebarRef.current.style.width = "330px";
    sidebarRef.current.style.overflow = "auto";
    sidebarRef.current.classList.remove("sidebar--collapsed");
    sidebarRef.current.querySelectorAll(".dropdown-link").forEach((el) => {
      el.style.display = "flex";
    });
    sidebarRef.current.querySelectorAll(".sidebar-link").forEach((link) => {
      if (link.children.length > 1) link.lastElementChild.style.display = "block";
    });
  };

  const collapseNav = () => {
    sidebarRef.current.style.width = "65px";
    sidebarRef.current.style.overflow = "hidden";
    sidebarRef.current.classList.add("sidebar--collapsed");
    sidebarRef.current.querySelectorAll(".dropdown-link").forEach((el) => {
      el.style.display = "none";
    });
    sidebarRef.current.querySelectorAll(".actions").forEach((el) => {
      el.style.padding = "0";
    });
    sidebarRef.current.querySelectorAll(".sidebar-link").forEach((link) => {
      if (link.children.length > 1) link.lastElementChild.style.display = "none";
    });
  };

  const buildMenuItems = (path) => {
    let menuItems = [];
    const actionList = data?.actions?.filter((e) => e.url === "url") || [];

    actionList.forEach((item) => {
      if (item.path === "") return;

      if (!path) {
        const splitArray = item.path.split(".");
        const topLevel = splitArray[0];
        const hasChildren = actionList.some((a) => a.path?.startsWith(topLevel + "."));

        // Top-level module with no child actions: render as a direct link, not a submenu
        if (splitArray.length === 1 && !hasChildren) {
          menuItems.push({
            path: item.path,
            name: item.displayName || topLevel,
            url: item.url,
            queryParams: item.queryParams,
            orderNumber: item.orderNumber,
            navigationURL: mapReportUrl(item.navigationURL),
            leftIcon: item.leftIcon ? item.leftIcon.split(".")[0] : null,
            displayName: item.displayName || topLevel,
            moduleName: item.displayName || topLevel,
            type: "single",
            originalItem: item,
          });
          return;
        }

        if (!some(menuItems, { path: topLevel })) {
          const leftIcon = item.leftIcon ? item.leftIcon.split(".")[0] : null;

          menuItems.push({
            path: topLevel,
            name: topLevel,
            url: "",
            queryParams: item.queryParams,
            orderNumber: item.orderNumber,
            navigationURL: mapReportUrl(item.navigationURL),
            leftIcon,
            displayName: topLevel,
            moduleName: topLevel,
            type: "parent",
            originalItem: item,
          });
        }
      } else if (item.path.startsWith(path + ".")) {
        const remainder = item.path.substring(path.length + 1);
        const splitArray = remainder.split(".");

        if (splitArray.length > 1) {
          const parentName = splitArray[0];
          if (!some(menuItems, { path: path + "." + parentName })) {
            const leftIconArray = item.leftIcon ? item.leftIcon.split(".") : [];
            const pathDepth = path.split(".").length;
            const leftIcon = leftIconArray.length > pathDepth ? leftIconArray[pathDepth] : null;

            menuItems.push({
              path: path + "." + parentName,
              name: parentName,
              url: "",
              queryParams: item.queryParams,
              orderNumber: item.orderNumber,
              navigationURL: "",
              leftIcon,
              displayName: parentName,
              moduleName: parentName,
              type: "parent",
              originalItem: item,
            });
          }
        } else {
          const displayName = item.displayName || splitArray[0];
          const leftIconArray = item.leftIcon ? item.leftIcon.split(".") : [];
          const pathDepth = path.split(".").length;
          const leftIcon = leftIconArray.length > pathDepth ? leftIconArray[pathDepth] : null;

          menuItems.push({
            path: item.path,
            name: displayName,
            url: item.url,
            queryParams: item.queryParams,
            orderNumber: item.orderNumber,
            navigationURL: mapReportUrl(item.navigationURL),
            leftIcon,
            displayName,
            moduleName: displayName,
            type: "single",
            originalItem: item,
          });
        }
      }
    });
    console.log("menuItems",menuItems)
    return orderBy(menuItems, ["orderNumber"], ["asc"]);
  };

  const getSearchResults = () => {
    if (!search || currentPath) return [];

    const actionList = data?.actions?.filter((e) => e.url === "url") || [];
    return actionList
      .filter((item) => item.navigationURL && item.displayName?.toLowerCase().includes(search.toLowerCase()))
      .map((item) => ({
        path: item.path,
        url: item.url,
        queryParams: item.queryParams,
        orderNumber: item.orderNumber,
        navigationURL: mapReportUrl(item.navigationURL),
        leftIcon: item.leftIcon,
        displayName: item.displayName,
        moduleName: item.displayName,
        type: "single",
        originalItem: item,
      }));
  };

  const navigateToMenu = (path) => {
    setCurrentPath(path);
    setSearch("");
  };

  const navigateBack = () => {
    if (!currentPath) return;
    const pathArray = currentPath.split(".");
    pathArray.pop();
    setCurrentPath(pathArray.join("."));
    setSearch("");
  };

  const getIconComponent = (iconString) => {
    if (!iconString) return IconsObject.collections;

    const iconArray = iconString.split(":");
    const iconName = iconArray[iconArray.length - 1];
    return IconsObject[iconName] || IconsObject.collections;
  };

  const convertItemsForSubMenu = (items) => {
    return items.map((item, index) => {
      const iconComponent = getIconComponent(item.leftIcon);

      if (!item.url) {
        const moduleName = item.moduleName?.replace(/[ -]/g, "_")?.toUpperCase();
        const appendTranslate = t(`ACTION_TEST_${moduleName}`);
        const trimModuleName = t(appendTranslate);

        return (
          <div key={index} className="submenu-container">
            <div
              onClick={() => navigateToMenu(item.path)}
              className="sidebar-link"
              style={{ cursor: "pointer" }}
            >
              <div className="actions">
                {iconComponent}
                <span id="sdbshvdsh">{trimModuleName}</span>
              </div>
              <div className="digit-emp-chevron" aria-hidden="true">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none">
                  <path d="M9 6L15 12L9 18" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </div>
            </div>
          </div>
        );
      }

      return (
        <SubMenu
          key={index}
          item={{
            type: "single",
            moduleName: item.originalItem?.displayName,
            navigationURL: mapReportUrl(item.navigationURL),
            leftIcon: item.originalItem?.leftIcon,
            isKibana: false,
          }}
          onLinkClick={() => {}}
        />
      );
    });
  };

  const renderSearch = () => {
    return (
      <div className="digit-emp-sidebar-search">
        <div className="actions search-icon-wrapper">
          <SearchIcon className="search-icon" />
          <input
            ref={searchInputRef}
            className="employee-search-input"
            type="text"
            placeholder={t("ACTION_TEST_SEARCH") !== "ACTION_TEST_SEARCH" ? t("ACTION_TEST_SEARCH") : "Search menu..."}
            name="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            disabled={currentPath !== ""}
          />
          <span className="digit-emp-kbd">Ctrl + K</span>
        </div>
      </div>
    );
  };

  const closeSidebar = () => {
    toggleSidebar(false);
  };

  if (isLoading) {
    return <Loader />;
  }

  const displayItems = search ? getSearchResults() : buildMenuItems(currentPath);

  if (mobileView) {
    const mobileOverlayStyle = {
      position: "fixed",
      top: 0,
      left: 0,
      width: "100vw",
      height: "100vh",
      backgroundColor: "rgba(0, 0, 0, 0.5)",
      zIndex: 99999,
      display: isSidebarOpen ? "block" : "none",
    };

    const mobileSidebarStyle = {
      position: "fixed",
      top: 0,
      left: isSidebarOpen ? 0 : "-280px",
      width: "280px",
      height: "100vh",
      backgroundColor: "#fff",
      zIndex: 100000,
      transition: "left 0.3s ease",
      display: "flex",
      flexDirection: "column",
      overflow: "hidden",
      boxShadow: isSidebarOpen ? "2px 0 8px rgba(0,0,0,0.15)" : "none",
    };

    return (
      <React.Fragment>
        <div style={mobileOverlayStyle} onClick={closeSidebar}></div>
        <div style={mobileSidebarStyle} className="employee-mobile-sidebar">
          <div style={{ flexShrink: 0 }}>
            <div className="digit-emp-mobile-header">
              <img
                src="/digit-ui/mseva-punjab-logo-cropped.jpeg"
                alt="mSeva Punjab Local Government"
                className="digit-emp-mobile-logo"
              />
              <button
                type="button"
                onClick={closeSidebar}
                className="digit-emp-mobile-close"
                aria-label="Close menu"
              >
                <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
                  <path d="M18 6L6 18M6 6L18 18" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </button>
            </div>

            {!window.location.href.includes("employee/user/login") && !window.location.href.includes("employee/user/language-selection") && (
              <div className="digit-emp-mobile-ulb">
                <ChangeCity dropdown={true} t={t} mobileView={true} />
              </div>
            )}

            <div style={{ paddingTop: "4px" }}>{renderSearch()}</div>
          </div>

          <div className="digit-emp-mobile-scroll">
            {currentPath && (
              <button type="button" onClick={navigateBack} className="digit-emp-sidebar-back">
                ← Back
              </button>
            )}
            {convertItemsForSubMenu(displayItems)}
          </div>

          <div className="digit-emp-mobile-footer">
            <button
              type="button"
              onClick={() => {
                closeSidebar();
                history.push("/digit-ui/employee/user/profile");
              }}
              className="digit-emp-mobile-profile-btn"
            >
              {t("CORE_COMMON_EDIT_PROFILE") !== "CORE_COMMON_EDIT_PROFILE" ? t("CORE_COMMON_EDIT_PROFILE") : "Edit Profile"}
            </button>
            {handleLogout && (
              <button
                type="button"
                onClick={handleLogout}
                className="digit-emp-mobile-logout-btn"
              >
                {t("CORE_COMMON_LOGOUT")}
              </button>
            )}
          </div>
        </div>
      </React.Fragment>
    );
  }

  return (
    <div
      className="sidebar digit-emp-sidebar"
      ref={sidebarRef}
      onMouseOver={expandNav}
      onMouseLeave={collapseNav}
      style={{
        display: window.location.href.includes("main-dashboard-landing") ? "none" : "",
      }}
    >
      <div className="digit-emp-sidebar-body">
        {renderSearch()}
        {currentPath && (
          <button type="button" onClick={navigateBack} className="digit-emp-sidebar-back">
            ← Back
          </button>
        )}
        {convertItemsForSubMenu(displayItems)}
      </div>
    </div>
  );
};

export default EmployeeSideBar;
