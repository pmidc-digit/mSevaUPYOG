import React, { forwardRef, useEffect, useRef } from "react";
import { useTranslation } from "react-i18next";
import "./MultiLink.scss";

const DownloadIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path d="M12 4v11m0 0-4.5-4.5M12 15l4.5-4.5M5 19h14" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
);

const ChevronIcon = () => (
  <svg className="digit-multilink__chevron" width="14" height="14" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path d="m6 9 6 6 6-6" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
);

const FileIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" aria-hidden="true">
    <path
      d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8l-5-5Zm0 0v5h5M9 13h6M9 17h4"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

/**
 * Common dropdown button (download / share menus) used by all modules.
 *
 * Props (unchanged, so existing callers keep working):
 *  - options: [{ label, onClick, icon? }]
 *  - displayOptions / onHeadClick: the caller controls open/close
 *  - showOptions(false): optional, called to close; otherwise onHeadClick() is used to close
 *  - label, icon, className, reportStyles (root style)
 * The legacy layout props downloadBtnClassName, optionsClassName, style, optionsStyle and optionStyle only
 * existed to undo the old absolutely-positioned button; they are accepted but no longer needed.
 */
const MultiLink = forwardRef(
  ({ className = "", onHeadClick, displayOptions = false, options = [], label, icon, showOptions, reportStyles, align = "right" }, ref) => {
    const { t } = useTranslation();
    const rootRef = useRef(null);

    // Keep the latest close handler without re-subscribing listeners on every render
    const closeRef = useRef();
    closeRef.current = () => {
      if (!displayOptions) return;
      if (typeof showOptions === "function") showOptions(false);
      else onHeadClick?.();
    };

    useEffect(() => {
      if (!displayOptions) return undefined;
      const onDocumentClick = (event) => {
        if (rootRef.current && !rootRef.current.contains(event.target)) closeRef.current();
      };
      const onKeyDown = (event) => event.key === "Escape" && closeRef.current();
      // Defer so the click that opened the menu doesn't immediately close it
      const timer = setTimeout(() => document.addEventListener("click", onDocumentClick));
      document.addEventListener("keydown", onKeyDown);
      return () => {
        clearTimeout(timer);
        document.removeEventListener("click", onDocumentClick);
        document.removeEventListener("keydown", onKeyDown);
      };
    }, [displayOptions]);

    const setRefs = (node) => {
      rootRef.current = node;
      if (typeof ref === "function") ref(node);
      else if (ref) ref.current = node;
    };

    const onOptionClick = (option) => {
      closeRef.current();
      option?.onClick?.();
    };

    return (
      <div className={`digit-multilink ${className}`} ref={setRefs} style={reportStyles}>
        <button
          type="button"
          className={`digit-multilink__trigger ${displayOptions ? "is-open" : ""}`}
          onClick={onHeadClick}
          aria-haspopup="menu"
          aria-expanded={displayOptions}
        >
          <span className="digit-multilink__trigger-icon">{icon || <DownloadIcon />}</span>
          <span className="digit-multilink__label">{label || t("CS_COMMON_DOWNLOAD")}</span>
          <ChevronIcon />
        </button>

        {displayOptions && options?.length > 0 ? (
          <div className={`digit-multilink__menu digit-multilink__menu--${align}`} role="menu">
            {options.map((option, index) => (
              <button type="button" role="menuitem" key={index} className="digit-multilink__item" onClick={() => onOptionClick(option)}>
                <span className="digit-multilink__item-icon">{option?.icon || <FileIcon />}</span>
                <span className="digit-multilink__item-label">{option?.label}</span>
              </button>
            ))}
          </div>
        ) : null}
      </div>
    );
  }
);

export default MultiLink;
