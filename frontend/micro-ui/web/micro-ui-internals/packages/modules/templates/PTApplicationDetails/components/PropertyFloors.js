import React from "react";
import { useTranslation } from "react-i18next";

/**
 * Floor / unit details shown as side-by-side floor boxes.
 * Styles: `.digit-details-floor*` + `.digit-details-kv-*` in css/src/components/detailscard.scss
 *
 * floors = [{ title: "Floor", values: [{ title: "Unit", values: [{ title, value, map?, caption? }] }] }]
 */
const FloorIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
    <polygon points="12 2 2 7 12 12 22 7 12 2" />
    <polyline points="2 17 12 22 22 17" />
    <polyline points="2 12 12 17 22 12" />
  </svg>
);

function PropertyFloors({ floors = [] }) {
  const { t } = useTranslation();

  const tf = (key, fallback) => (t(key) !== key ? t(key) : fallback);

  const renderValue = (item) => {
    if (item?.map === true && item?.value !== "N/A") {
      return <img src={t(item.value)} alt="" />;
    }
    return item?.value ? t(item.value) : "N/A";
  };

  if (!floors?.length) return null;

  return (
    <div className="digit-details-floors">
      {floors.map((floor, fIdx) => {
        const units = floor?.values || [];
        return (
          <div key={`${floor?.title}-${fIdx}`} className="digit-details-floor-card">
            <div className="digit-details-floor-head">
              <span className="digit-details-floor-icon">
                <FloorIcon />
              </span>
              <h4 className="digit-details-floor-title" title={t(floor?.title)}>
                {t(floor?.title)}
              </h4>
              <span className="digit-details-floor-count">
                {units.length} {units.length === 1 ? tf("PT_UNIT", "Unit") : tf("PT_UNITS", "Units")}
              </span>
            </div>

            <div className="digit-details-floor-body">
              {units.map((unit, uIdx) => (
                <div key={`${unit?.title}-${uIdx}`} className="digit-details-floor-unit">
                  <span className="digit-details-floor-unit-title">{t(unit?.title)}</span>
                  <div className="digit-details-floor-kv">
                    {unit?.values?.map((item, iIdx) => (
                      <div key={`${item?.title}-${iIdx}`} className="digit-details-kv-item">
                        <span className="digit-details-kv-label">{t(item?.title)}</span>
                        <span className="digit-details-kv-value">{renderValue(item)}</span>
                        {item?.caption && <span className="digit-details-kv-label">{item.caption}</span>}
                      </div>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          </div>
        );
      })}
    </div>
  );
}

export default PropertyFloors;
