import React, { useEffect, useRef, useState } from "react";
import { TickMark } from "./svgindex";
import PropTypes from "prop-types";
import { useTranslation } from "react-i18next";

const BannerSuccessIcon = () => (
  <svg width="30" height="30" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path
      d="M5 13L9 17L19 7"
      stroke="#ffffff"
      strokeWidth="3"
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

const BannerErrorIcon = () => (
  <svg width="28" height="28" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path
      d="M6 6L18 18M18 6L6 18"
      stroke="#ffffff"
      strokeWidth="3"
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

const BannerBurst = ({ isSuccess }) => {
  const accent = isSuccess ? "#16a34a" : "#dc2626";
  const soft = isSuccess ? "#86efac" : "#fca5a5";
  return (
    <svg className="digit-banner-burst" width="196" height="104" viewBox="0 0 196 104" fill="none" aria-hidden="true">
      <line x1="18" y1="28" x2="32" y2="35" stroke={accent} strokeWidth="3.2" strokeLinecap="round" />
      <line x1="10" y1="52" x2="26" y2="52" stroke={accent} strokeWidth="3.6" strokeLinecap="round" />
      <line x1="20" y1="76" x2="34" y2="69" stroke={soft} strokeWidth="3" strokeLinecap="round" />
      <line x1="178" y1="28" x2="164" y2="35" stroke={accent} strokeWidth="3.2" strokeLinecap="round" />
      <line x1="186" y1="52" x2="170" y2="52" stroke={accent} strokeWidth="3.6" strokeLinecap="round" />
      <line x1="176" y1="76" x2="162" y2="69" stroke={soft} strokeWidth="3" strokeLinecap="round" />
    </svg>
  );
};

const BannerCardWaves = ({ isSuccess }) => {
  const wave1 = isSuccess ? "#dcfce7" : "#fee2e2";
  const wave2 = isSuccess ? "#bbf7d0" : "#fecaca";
  return (
    <svg className="digit-banner-waves" viewBox="0 0 720 320" preserveAspectRatio="none" fill="none" aria-hidden="true">
      <path d="M470 0C520 55 590 65 650 110C690 140 710 180 720 210V0H470Z" fill={wave1} opacity="0.65" />
      <path d="M540 0C585 40 645 45 690 85C708 100 715 118 720 135V0H540Z" fill={wave2} opacity="0.45" />
      <path d="M0 215C45 245 105 240 165 275C205 298 235 312 255 320H0V215Z" fill={wave1} opacity="0.6" />
    </svg>
  );
};

const BannerDocumentIllustration = ({ isSuccess }) => {
  const blobColor = isSuccess ? "#dcfce7" : "#fee2e2";
  const badgeColor = isSuccess ? "#16a34a" : "#dc2626";
  const lineAccent = isSuccess ? "#3b82f6" : "#ef4444";
  const sparkColor = isSuccess ? "#0ea5e9" : "#f97316";
  return (
    <svg className="digit-banner-illustration" width="136" height="128" viewBox="0 0 136 128" fill="none" aria-hidden="true">
      {/* Soft organic backdrop */}
      <path
        d="M28 42C22 24 44 12 68 18C92 24 114 34 112 62C110 90 92 112 64 110C36 108 16 88 22 64C25 54 31 50 28 42Z"
        fill={blobColor}
        opacity="0.7"
      />
      {/* Radiating sparks */}
      <line x1="68" y1="12" x2="72" y2="21" stroke={sparkColor} strokeWidth="2.6" strokeLinecap="round" />
      <line x1="84" y1="16" x2="80" y2="25" stroke={badgeColor} strokeWidth="2.4" strokeLinecap="round" />
      <line x1="94" y1="27" x2="86" y2="33" stroke={sparkColor} strokeWidth="2.4" strokeLinecap="round" />

      {/* Tilted Document Card */}
      <g transform="rotate(-8 64 66)">
        <rect x="34" y="28" width="58" height="72" rx="10" fill="#dbeafe" opacity="0.55" transform="translate(3,4)" />
        <rect x="34" y="28" width="58" height="72" rx="10" fill="#ffffff" stroke="#cbd5e1" strokeWidth="1.5" />
        {/* Avatar */}
        <circle cx="63" cy="48" r="7.5" fill={lineAccent} opacity="0.85" />
        <path d="M51 64C51 58.8 56.4 55.5 63 55.5C69.6 55.5 75 58.8 75 64" fill={lineAccent} opacity="0.85" />
        {/* Document lines */}
        <rect x="44" y="72" width="38" height="5" rx="2.5" fill="#cbd5e1" />
        <rect x="44" y="82" width="26" height="5" rx="2.5" fill="#e2e8f0" />
      </g>

      {/* Status Badge on Card */}
      <circle cx="92" cy="74" r="13" fill="#ffffff" />
      <circle cx="92" cy="74" r="10.5" fill={badgeColor} />
      {isSuccess ? (
        <path d="M87.5 74L90.5 77L96.8 70.8" stroke="#ffffff" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
      ) : (
        <path d="M88.5 70.5L95.5 77.5M95.5 70.5L88.5 77.5" stroke="#ffffff" strokeWidth="2.4" strokeLinecap="round" />
      )}
    </svg>
  );
};

const PillBadgeIcon = ({ isSuccess }) => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    {isSuccess ? (
      <path
        d="M12 12C14.7614 12 17 9.76142 17 7C17 4.23858 14.7614 2 12 2C9.23858 2 7 4.23858 7 7C7 9.76142 9.23858 12 12 12ZM12 14C7.58172 14 4 16.6863 4 20C4 20.5523 4.44772 21 5 21H19C19.5523 21 20 20.5523 20 20C20 16.6863 16.4183 14 12 14Z"
        fill="currentColor"
      />
    ) : (
      <path
        d="M12 2L2 20H22L12 2ZM12 9V14M12 17H12.01"
        stroke="currentColor"
        strokeWidth="2.2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    )}
  </svg>
);

const CopyIcon = () => (
  <svg width="13" height="13" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path
      d="M8 7V5C8 3.89543 8.89543 3 10 3H19C20.1046 3 21 3.89543 21 5V14C21 15.1046 20.1046 16 19 16H17M5 8H14C15.1046 8 16 8.89543 16 10V19C16 20.1046 15.1046 21 14 21H5C3.89543 21 3 20.1046 3 19V10C3 8.89543 3.89543 8 5 8Z"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

/**
 * Shared app-level Success / Error Banner supporting all dynamic DIGIT props and style overrides.
 */
const Banner = (props) => {
  const { t } = useTranslation();
  const [copied, setCopied] = useState(false);
  const copyTimerRef = useRef(null);
  const bannerRef = useRef(null);
  const userType = Digit?.SessionStorage?.get("userType");
  const isSuccess = Boolean(props.successful);

  useEffect(() => {
    return () => {
      if (copyTimerRef.current) clearTimeout(copyTimerRef.current);
    };
  }, []);

  useEffect(() => {
    const host = bannerRef.current && bannerRef.current.closest
      ? bannerRef.current.closest(".employeeCard, .card")
      : null;
    if (!host) return undefined;
    host.classList.add("digit-banner-host");
    if (isSuccess) {
      host.classList.remove("digit-banner-host--error");
    } else {
      host.classList.add("digit-banner-host--error");
    }
    return () => {
      host.classList.remove("digit-banner-host", "digit-banner-host--error");
    };
  }, [isSuccess]);

  const legacyClass = isSuccess
    ? userType === "citizen"
      ? "success-wrap"
      : "emp-success-wrap"
    : userType === "citizen"
    ? "error-wrap"
    : "emp-error-wrap";

  const primaryLabel = props.complaintNumber ? t("CS_PGR_COMPLAINT_NUMBER") : props.info;
  const primaryValue = props.complaintNumber || props.applicationNumber;
  const secondaryLabel = props.infoOne;
  const secondaryValue = props.applicationNumberOne;

  const canCopyPrimary =
    (typeof primaryValue === "string" || typeof primaryValue === "number") && String(primaryValue).trim().length > 0;

  const handleCopy = () => {
    if (!canCopyPrimary) return;
    const text = String(primaryValue).trim();
    if (navigator?.clipboard?.writeText) {
      navigator.clipboard.writeText(text).catch(() => {});
    }
    setCopied(true);
    if (copyTimerRef.current) clearTimeout(copyTimerRef.current);
    copyTimerRef.current = setTimeout(() => setCopied(false), 1800);
  };

  const renderIcon = () => {
    if (isSuccess) {
      if (props.whichSvg === "tick") {
        return <TickMark fillColor="#ffffff" />;
      }
      if (props.svg) return props.svg;
      return <BannerSuccessIcon />;
    }
    if (props.svg) return props.svg;
    return <BannerErrorIcon />;
  };

  return (
    <div
      ref={bannerRef}
      className={`${legacyClass} digit-banner ${isSuccess ? "digit-banner--success" : "digit-banner--error"}`}
      style={props.style || undefined}
      role={isSuccess ? "status" : "alert"}
    >
      <BannerCardWaves isSuccess={isSuccess} />
      <div className="digit-banner-visual">
        <BannerDocumentIllustration isSuccess={isSuccess} />
      </div>

      <div className="digit-banner-content">
        <div className="digit-banner-icon-wrap">
          <BannerBurst isSuccess={isSuccess} />
          <div className="digit-banner-icon">{renderIcon()}</div>
        </div>

        <header style={props.headerStyles || undefined}>{props.message}</header>
        {props.subtitle && <p className="digit-banner-subtitle">{props.subtitle}</p>}

        {(primaryLabel || primaryValue || secondaryValue) && (
          <div className="digit-banner-body">
            {(primaryLabel || primaryValue) && (
              <div className="digit-banner-pill">
                <span className="digit-banner-pill-icon">
                  <PillBadgeIcon isSuccess={isSuccess} />
                </span>
                {primaryLabel && <h2 style={props.infoStyles || undefined}>{primaryLabel}</h2>}
                {primaryValue && (
                  <div className="digit-banner-value-row">
                    <p style={props.applicationNumberStyles || undefined}>{primaryValue}</p>
                    {canCopyPrimary && (
                      <button
                        type="button"
                        className="digit-banner-copy-btn"
                        onClick={handleCopy}
                        title={copied ? "Copied" : "Copy"}
                        aria-label="Copy reference number"
                      >
                        <CopyIcon />
                        {copied && <span>Copied</span>}
                      </button>
                    )}
                  </div>
                )}
              </div>
            )}

            {secondaryValue && (
              <div className="digit-banner-pill">
                {secondaryLabel && <h2 style={props.infoOneStyles || undefined}>{secondaryLabel}</h2>}
                <p style={props.applicationNumberStyles || undefined}>{secondaryValue}</p>
              </div>
            )}
          </div>
        )}

        {props.actions && <div className="digit-banner-actions">{props.actions}</div>}
      </div>
    </div>
  );
};

Banner.propTypes = {
  /**
   * Is banner is successful or error?
   */
  successful: PropTypes.bool.isRequired,
  /**
   * Banner message
   */
  message: PropTypes.any.isRequired,
  /**
   * If banner is successful, then show the complaint number
   */
  complaintNumber: PropTypes.any,
};

Banner.defaultProps = {
  successful: true,
};

export default Banner;
