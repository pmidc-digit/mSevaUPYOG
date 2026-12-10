import React from "react";
import PropTypes from "prop-types";
import BreadCrumb from "./BreadCrumb";
import "./ModuleBreadCrumb.scss";

/**
 * Common breadcrumb used by every module (styled like the HRMS breadcrumb).
 * Wraps the base BreadCrumb in a card-style container and accepts all of its props
 * (crumbs, style, spanStyle). Renders nothing when no crumb is visible.
 */
const ModuleBreadCrumb = ({ crumbs = [], className = "", wrapperStyle, ...rest }) => {
  const visibleCrumbs = (crumbs || []).filter((crumb) => crumb && crumb.show !== false);
  if (!visibleCrumbs.length) return null;

  return (
    <div className={`digit-module-breadcrumb digit-inbox-breadcrumb-wrap ${className}`.trim()} style={wrapperStyle}>
      <BreadCrumb crumbs={visibleCrumbs} {...rest} />
    </div>
  );
};

ModuleBreadCrumb.propTypes = {
  crumbs: PropTypes.array,
  className: PropTypes.string,
  wrapperStyle: PropTypes.object,
};

export default ModuleBreadCrumb;
