import React, { useEffect, useRef, useState } from "react";

// Asks where a large (emailed) report should go.
//  - user profile has an email: "Send to <profile email>" (default) or "Send to another email"
//  - no profile email: an email box
// onConfirm(emailId) with the chosen, trimmed address; onCancel() closes without sending.

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
export const isValidEmail = (value) => EMAIL_PATTERN.test(String(value || "").trim());

const label = (t, key, fallback) => (t && t(key) !== key ? t(key) : fallback);

const EmailReportModal = ({ t, defaultEmail, maxInlineDays, onConfirm, onCancel }) => {
  const profileEmail = isValidEmail(defaultEmail) ? String(defaultEmail).trim() : "";
  const [choice, setChoice] = useState(profileEmail ? "profile" : "other");
  const [otherEmail, setOtherEmail] = useState("");
  const [touched, setTouched] = useState(false);
  const inputRef = useRef();

  useEffect(() => {
    const onKey = (e) => e.key === "Escape" && onCancel();
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [onCancel]);

  useEffect(() => {
    if (choice === "other" && inputRef.current) inputRef.current.focus();
  }, [choice]);

  const emailToSend = choice === "profile" ? profileEmail : otherEmail.trim();
  const isValid = isValidEmail(emailToSend);
  const showError = choice === "other" && touched && !isValid;

  const submit = (e) => {
    e.preventDefault();
    setTouched(true);
    if (isValid) onConfirm(emailToSend);
  };

  const radioRow = { display: "flex", alignItems: "flex-start", gap: "10px", padding: "12px", border: "1px solid var(--rpt-border, #e2e8f0)", borderRadius: "10px", cursor: "pointer" };

  return (
    <div
      role="presentation"
      onMouseDown={(e) => e.target === e.currentTarget && onCancel()}
      style={{ position: "fixed", inset: 0, background: "rgba(15, 23, 42, 0.45)", zIndex: 10001, display: "flex", alignItems: "center", justifyContent: "center", padding: "16px" }}
    >
      <form
        role="dialog"
        aria-modal="true"
        aria-labelledby="rpt-email-title"
        onSubmit={submit}
        noValidate
        style={{ background: "#fff", borderRadius: "12px", width: "100%", maxWidth: "460px", padding: "24px", boxShadow: "0 20px 40px rgba(15, 23, 42, 0.2)" }}
      >
        <h2 id="rpt-email-title" style={{ margin: "0 0 8px", fontSize: "18px", fontWeight: 600, color: "var(--rpt-text, #0f172a)" }}>
          {label(t, "REPORTS_EMAIL_MODAL_TITLE", "Send report by email")}
        </h2>
        <p style={{ margin: "0 0 16px", fontSize: "14px", color: "var(--rpt-muted, #64748b)" }}>
          {label(
            t,
            "REPORTS_EMAIL_MODAL_DESC",
            `The selected date range is more than ${maxInlineDays} days, so the report can't be shown here. It will be prepared and emailed to you.`
          )}
        </p>

        {profileEmail ? (
          <div style={{ display: "grid", gap: "8px", marginBottom: "12px" }} role="radiogroup">
            <label style={{ ...radioRow, borderColor: choice === "profile" ? "var(--rpt-primary, #1d4ed8)" : undefined }}>
              <input type="radio" name="rpt-email-choice" checked={choice === "profile"} onChange={() => setChoice("profile")} style={{ marginTop: "3px" }} />
              <span>
                <span style={{ display: "block", fontSize: "14px", fontWeight: 500 }}>{label(t, "REPORTS_EMAIL_SEND_TO_MINE", "Send to my email")}</span>
                <span style={{ display: "block", fontSize: "13px", color: "var(--rpt-muted, #64748b)", wordBreak: "break-all" }}>{profileEmail}</span>
              </span>
            </label>
            <label style={{ ...radioRow, borderColor: choice === "other" ? "var(--rpt-primary, #1d4ed8)" : undefined }}>
              <input type="radio" name="rpt-email-choice" checked={choice === "other"} onChange={() => setChoice("other")} style={{ marginTop: "3px" }} />
              <span style={{ fontSize: "14px", fontWeight: 500 }}>{label(t, "REPORTS_EMAIL_SEND_TO_OTHER", "Send to another email")}</span>
            </label>
          </div>
        ) : null}

        {choice === "other" ? (
          <div style={{ marginBottom: "12px" }}>
            <label htmlFor="rpt-email-input" style={{ display: "block", fontSize: "14px", fontWeight: 500, marginBottom: "6px" }}>
              {label(t, "REPORTS_EMAIL_LABEL", "Email ID")} <span className="rpt-required">*</span>
            </label>
            <input
              id="rpt-email-input"
              ref={inputRef}
              type="email"
              autoComplete="email"
              value={otherEmail}
              onChange={(e) => setOtherEmail(e.target.value)}
              onBlur={() => setTouched(true)}
              placeholder="name@example.com"
              aria-invalid={showError}
              aria-describedby={showError ? "rpt-email-error" : undefined}
              style={{
                width: "100%",
                boxSizing: "border-box",
                padding: "10px 12px",
                fontSize: "14px",
                border: `1px solid ${showError ? "var(--rpt-danger, #dc2626)" : "var(--rpt-border, #e2e8f0)"}`,
                borderRadius: "8px",
              }}
            />
            {showError ? (
              <div id="rpt-email-error" role="alert" style={{ color: "var(--rpt-danger, #dc2626)", fontSize: "13px", marginTop: "6px" }}>
                {label(t, "REPORTS_EMAIL_INVALID", "Enter a valid email ID")}
              </div>
            ) : null}
          </div>
        ) : null}

        <div style={{ display: "flex", justifyContent: "flex-end", gap: "8px", marginTop: "20px" }}>
          <button type="button" className="rpt-btn rpt-btn--secondary" onClick={onCancel}>
            {label(t, "CS_COMMON_CANCEL", "Cancel")}
          </button>
          <button type="submit" className="rpt-btn rpt-btn--primary" disabled={choice === "profile" ? !isValid : touched && !isValid}>
            {label(t, "REPORTS_EMAIL_SEND", "Send report")}
          </button>
        </div>
      </form>
    </div>
  );
};

export default EmailReportModal;
