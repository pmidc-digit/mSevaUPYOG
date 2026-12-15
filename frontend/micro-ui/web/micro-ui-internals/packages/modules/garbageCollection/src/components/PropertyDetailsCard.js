import React from "react";
import { getPropertyPlotSize } from "../utils";

// Uses the shared digit-details-* classes (same design as the HRMS employee details hero).

// "BUILTUP.INDEPENDENTPROPERTY" -> "Independent Property", "RESIDENTIAL" -> "Residential"
const formatCode = (code) => {
  if (!code) return null;
  return String(code)
    .split(".")
    .pop()
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (c) => c.toUpperCase());
};

const getInitials = (name) => {
  if (!name || typeof name !== "string") return "PR";
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "PR";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const translateWithFallback = (t, key, fallback) => (t && t(key) !== key ? t(key) : fallback);

const PropertyDetailsCard = ({ property, t }) => {
  if (!property) return null;

  const owners = (property.owners || []).filter((owner) => owner?.status !== "INACTIVE");
  const ownerNames = owners.map((owner) => owner?.name).filter(Boolean).join(", ");
  const ownerMobile = owners.find((owner) => owner?.mobileNumber)?.mobileNumber;
  const isActive = !property.status || String(property.status).toUpperCase() === "ACTIVE";

  const address = property.address || {};
  const fullAddress = [address.doorNo, address.plotNo, address.buildingName, address.street, address.locality?.name, address.city]
    .filter(Boolean)
    .join(", ");

  const units = property.units || [];
  const floorCount = new Set(units.map((unit) => unit?.floorNo)).size;
  const plotSize = getPropertyPlotSize(property);

  const details = [
    { label: translateWithFallback(t, "GC_PROPERTY_TYPE", "Property Type"), value: formatCode(property.propertyType) },
    { label: translateWithFallback(t, "GC_PROPERTY_USAGE", "Usage"), value: formatCode(property.usageCategory) },
    { label: translateWithFallback(t, "GC_PROPERTY_LAND_AREA", "Land Area"), value: plotSize ? `${plotSize} sq. yards` : null },
    { label: translateWithFallback(t, "GC_PROPERTY_UNITS", "Units"), value: units.length || null },
    { label: translateWithFallback(t, "GC_PROPERTY_FLOORS", "Floors"), value: floorCount || null },
    { label: translateWithFallback(t, "GC_PROPERTY_OWNERSHIP", "Ownership"), value: formatCode(property.ownershipCategory) },
  ];

  return (
    <div>
      <div className="digit-details-hero">
        <div className="digit-details-hero-left">
          <div className="digit-details-avatar">{getInitials(ownerNames)}</div>
          <div className="digit-details-hero-meta">
            <div className="digit-details-name-row">
              <h2 className="digit-details-name">{ownerNames || "NA"}</h2>
              <span className={`digit-details-status-pill ${isActive ? "digit-details-status-pill--active" : "digit-details-status-pill--inactive"}`}>
                <span className="digit-details-status-dot" />
                {property.status ? formatCode(property.status) : translateWithFallback(t, "ACTIVE", "Active")}
              </span>
            </div>
            <div className="digit-details-sub-row">
              <span className="digit-details-id-chip">
                {translateWithFallback(t, "GC_PROPERTY_ID", "Property ID")}: {property.propertyId || "NA"}
              </span>
              {ownerMobile && (
                <span>
                  {translateWithFallback(t, "GC_PROPERTY_OWNER_MOBILE", "Mobile")}: +91 {ownerMobile}
                </span>
              )}
              {property.usageCategory && <span>{formatCode(property.usageCategory)}</span>}
            </div>
          </div>
        </div>
      </div>

      <div className="digit-details-card">
        <div className="digit-details-card-header">
          <h3 className="digit-details-card-title">{translateWithFallback(t, "GC_PROPERTY_DETAILS", "Property Details")}</h3>
        </div>
        <div className="digit-details-kv-grid digit-details-kv-grid--three">
          {details.map(({ label, value }) => (
            <div key={label} className="digit-details-kv-item">
              <span className="digit-details-kv-label">{label}</span>
              <span className="digit-details-kv-value">{value || "NA"}</span>
            </div>
          ))}
          <div className="digit-details-kv-item digit-details-kv-item--full">
            <span className="digit-details-kv-label">{translateWithFallback(t, "GC_PROPERTY_ADDRESS", "Address")}</span>
            <span className="digit-details-kv-value">{fullAddress || "NA"}</span>
          </div>
        </div>
      </div>
    </div>
  );
};

export default PropertyDetailsCard;
