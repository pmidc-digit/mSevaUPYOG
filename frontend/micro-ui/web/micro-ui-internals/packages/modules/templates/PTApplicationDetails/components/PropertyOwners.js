import { WrapUnMaskComponent } from "@mseva/digit-ui-react-components";
import React from "react";
import { useTranslation } from "react-i18next";

/**
 * Owner details shown as side-by-side owner cards.
 * Styles: `.digit-details-owner*`, `.digit-details-mini-kv`, `.digit-details-kv-*` in css/src/components/detailscard.scss
 *
 * owners = [{ title, values: [{ title, value, map?, caption?, privacy? }] }]
 */
const getInitials = (name) => {
  if (!name || typeof name !== "string" || name.includes("*")) return "OW";
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return "OW";
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
};

const isNameField = (title = "") => /NAME/i.test(title) && !/FATHER|HUSBAND|GUARDIAN|INSTITUTION|AUTHORISED|AUTHORIZED/i.test(title);

function PropertyOwners({ owners = [] }) {
  const { t } = useTranslation();

  if (!owners?.length) return null;

  const renderValue = (item) => {
    if (item?.map === true && item?.value !== "N/A") {
      return <img src={t(item.value)} alt="" />;
    }
    const text = t(item?.value) || "N/A";
    if (item?.privacy) {
      return (
        <span className="digit-details-masked">
          {text}
          <WrapUnMaskComponent value={text} iseyevisible={String(text).includes("*")} privacy={item.privacy} />
        </span>
      );
    }
    return text;
  };

  return (
    <div className="digit-details-owners">
      {owners.map((owner, index) => {
        const values = owner?.values || [];
        const nameItem = values.find((v) => isNameField(v?.title));
        const name = nameItem?.value ? t(nameItem.value) : `${t(owner?.title)} ${owners.length > 1 ? index + 1 : ""}`.trim();
        const role = owners.length > 1 ? `${t(owner?.title)} ${index + 1}` : t(owner?.title);

        return (
          <div key={`${owner?.title}-${index}`} className="digit-details-owner-card">
            <div className="digit-details-owner-head">
              <span className="digit-details-owner-avatar">{getInitials(name)}</span>
              <div className="digit-details-owner-meta">
                <h4 className="digit-details-owner-name" title={name}>
                  {name}
                </h4>
                <span className="digit-details-owner-role">{role}</span>
              </div>
            </div>
            <div className="digit-details-owner-body">
              <div className="digit-details-mini-kv">
                {values.map((item, vIdx) => (
                  <div key={`${item?.title}-${vIdx}`} className="digit-details-kv-item">
                    <span className="digit-details-kv-label">{t(item?.title)}</span>
                    <span className="digit-details-kv-value">{renderValue(item)}</span>
                    {item?.caption && <span className="digit-details-kv-label">{item.caption}</span>}
                  </div>
                ))}
              </div>
            </div>
          </div>
        );
      })}
    </div>
  );
}

export default PropertyOwners;
