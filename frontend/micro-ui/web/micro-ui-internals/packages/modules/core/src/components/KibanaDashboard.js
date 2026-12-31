import React, { useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import { useHistory, useParams } from "react-router-dom";
import { quickServiceModules } from "../../../../constants/quickServiceData";
import "./KibanaDashboard.scss";

const ICONS = {
  back: "M15 5l-7 7 7 7",
  chart: "M4 20h16M7 16v-5M12 16V5M17 16V9",
  refresh: "M20 11a8 8 0 1 0-2.3 6.3M20 5v6h-6",
  newTab: "M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5",
  expand: "M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5",
  collapse: "M9 4v5H4M15 4v5h5M9 20v-5H4M15 20v-5h5",
};

const Icon = ({ name }) => (
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    <path d={ICONS[name]} />
  </svg>
);

// Remounted per dashboard (see key below), so loading state never carries over between dashboards.
const DashboardPanel = ({ title, url }) => {
  const { t } = useTranslation();
  const history = useHistory();
  const panelRef = useRef(null);
  const [isLoading, setIsLoading] = useState(true);
  const [reloadCount, setReloadCount] = useState(0);
  const [isFullscreen, setIsFullscreen] = useState(false);

  useEffect(() => {
    const onChange = () => setIsFullscreen(Boolean(panelRef.current) && document.fullscreenElement === panelRef.current);
    document.addEventListener("fullscreenchange", onChange);
    return () => document.removeEventListener("fullscreenchange", onChange);
  }, []);

  const refresh = () => {
    setIsLoading(true);
    setReloadCount((count) => count + 1);
  };

  const toggleFullscreen = () => {
    const request = isFullscreen ? document.exitFullscreen() : panelRef.current?.requestFullscreen?.();
    request?.catch?.(() => {});
  };

  const fullscreenLabel = t(isFullscreen ? "Exit full screen" : "Full screen");

  return (
    <section className="kibana-dashboard" ref={panelRef}>
      <header className="kibana-dashboard__header">
        {!isFullscreen && (
          <button type="button" className="kibana-dashboard__back" onClick={() => history.goBack()} aria-label={t("CS_COMMON_BACK")} title={t("CS_COMMON_BACK")}>
            <Icon name="back" />
          </button>
        )}
        <span className="kibana-dashboard__badge">
          <Icon name="chart" />
        </span>
        <h1 className="kibana-dashboard__title">{t(title)}</h1>
        <div className="kibana-dashboard__actions">
          <button type="button" onClick={refresh} aria-label={t("Refresh")} title={t("Refresh")}>
            <Icon name="refresh" />
            <span>{t("Refresh")}</span>
          </button>
          <a href={url} target="_blank" rel="noopener noreferrer" aria-label={t("Open in new tab")} title={t("Open in new tab")}>
            <Icon name="newTab" />
            <span>{t("Open in new tab")}</span>
          </a>
          <button type="button" className="is-primary" onClick={toggleFullscreen} aria-label={fullscreenLabel} title={fullscreenLabel}>
            <Icon name={isFullscreen ? "collapse" : "expand"} />
            <span>{fullscreenLabel}</span>
          </button>
        </div>
      </header>

      <div className="kibana-dashboard__body" aria-busy={isLoading}>
        {isLoading && (
          <div className="kibana-dashboard__loading" role="status">
            <span className="kibana-dashboard__spinner" />
            <p>{t("Loading dashboard...")}</p>
          </div>
        )}
        <iframe key={reloadCount} src={url} title={t(title)} onLoad={() => setIsLoading(false)} allowFullScreen />
      </div>
    </section>
  );
};

// Only URLs configured in quickServiceData are framed; the route param is just a lookup key.
const KibanaDashboard = () => {
  const { t } = useTranslation();
  const { moduleCode } = useParams();
  const dashboard = quickServiceModules.modules.find((item) => item.moduleCode === moduleCode && item.iframeUrl);

  if (!dashboard) return <div>{t("Dashboard not found")}</div>;
  return <DashboardPanel key={moduleCode} title={dashboard.moduleName} url={dashboard.iframeUrl} />;
};

export default KibanaDashboard;
