export const calculateRiskType = (riskTypes, plotArea, blocks) => {
  const buildingHeight = blocks?.reduce((acc, block) => {
    return Math.max(acc, block.building.buildingHeightExcludingMP)
  }, Number.NEGATIVE_INFINITY);

   // Removing plot area condition for the calculation of riskType because punjab only 
   //needs building height to calculate riskType

  const risk = riskTypes?.find(riskType => {
    if (riskType.riskType === "HIGH" &&  buildingHeight >= riskType?.fromBuildingHeight) {
      return true;
    }

    if (riskType.riskType === "MEDIUM" && 
    (buildingHeight >= riskType?.fromBuildingHeight && buildingHeight <= riskType?.toBuildingHeight)) {
      return true;
    }

    if (riskType?.riskType === "LOW" && buildingHeight < riskType.toBuildingHeight) {
      return true;
    }

    return false;
  })
  return risk?.riskType;
};

const NON_ROLE_STATUS_PREFIXES = ["AUTO_", "PRE_", "PARTIALLY_", "CONDITIONALLY_", "NOT_", "NON_"];

/**
 * Matches unprefixed and role-prefixed (e.g. ATP_APPROVED, EO_E-SIGNED) BPA/NOC workflow statuses
 * while keeping non-role modifier prefixes (such as AUTO_, PRE_, PARTIALLY_) distinct unless explicitly passed.
 */
export const isAppStatus = (status, ...expectedBaseStatuses) => {
  if (!status || typeof status !== "string") return false;
  const normalized = status.trim().toUpperCase();
  if (!normalized) return false;
  return expectedBaseStatuses.some((base) => {
    if (!base || typeof base !== "string") return false;
    const target = base.trim().toUpperCase();
    if (!target) return false;
    return (
      normalized === target ||
      (normalized.endsWith(`_${target}`) && !NON_ROLE_STATUS_PREFIXES.some((prefix) => normalized.startsWith(prefix)))
    );
  });
};

const toFiniteArea = (val) => {
  if (val === null || val === undefined || val === "") return NaN;
  return Number(val);
};

/**
 * Sums totalBuitUpArea across all blocks in an EDCR planDetail (matching blocks[0] for single-block plans)
 * and falls back to virtualBuilding.totalBuitUpArea if blocks has no numeric area.
 */
export const getTotalBuiltUpArea = (planDetail) => {
  const blocks = Array.isArray(planDetail?.blocks) ? planDetail.blocks : [];
  if (blocks.length > 0) {
    let hasArea = false;
    const total = blocks.reduce((sum, block) => {
      const area = toFiniteArea(block?.building?.totalBuitUpArea);
      if (Number.isFinite(area)) {
        hasArea = true;
        return sum + area;
      }
      return sum;
    }, 0);
    if (hasArea) return Number(total.toFixed(2));
  }

  const virtualArea = toFiniteArea(planDetail?.virtualBuilding?.totalBuitUpArea);
  return Number.isFinite(virtualArea) ? Number(virtualArea.toFixed(2)) : undefined;
};