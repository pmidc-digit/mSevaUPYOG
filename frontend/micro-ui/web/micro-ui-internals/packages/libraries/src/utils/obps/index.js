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

/**
 * Builds Blockwise Occupancy table rows across all occupancies per floor (instead of only occupancies[0]),
 * matching the EDCR report's per-row 2-decimal rounding in footer totals.
 */
export const getBlockFloorOccupancyRows = (block, t, { includeDeduction = true, includeTotal = true } = {}) => {
  const floors = [];
  let totalBuiltUpArea = 0;
  let totalFloorArea = 0;
  let totalDeduction = 0;

  (block?.building?.floors || []).forEach((floorObj) => {
    const floorLabel = t(`BPA_FLOOR_NAME_${floorObj?.number}`);
    (floorObj?.occupancies || []).forEach((occ) => {
      const subTypeCode = occ?.typeHelper?.subtype?.code;
      const occLabelKey =
        occ?.typeHelper?.subtype?.name ||
        (subTypeCode ? `BPA_SUBOCCUPANCYTYPE_${subTypeCode.toUpperCase().replace(/-/g, "_")}` : null) ||
        occ?.type ||
        occ?.typeHelper?.type?.name ||
        occ?.typeHelper?.type?.code;
      if (!occLabelKey) return;

      const rawBuiltUp = toFiniteArea(occ?.builtUpArea);
      const rawFloor = toFiniteArea(occ?.floorArea);
      const rawDeduction = toFiniteArea(occ?.deduction);

      const builtUp = Number((Number.isFinite(rawBuiltUp) ? rawBuiltUp : 0).toFixed(2));
      const floor = Number((Number.isFinite(rawFloor) ? rawFloor : 0).toFixed(2));
      const deduction = Number((Number.isFinite(rawDeduction) ? rawDeduction : 0).toFixed(2));

      totalBuiltUpArea += builtUp;
      totalFloorArea += floor;
      totalDeduction += deduction;

      const row = {
        Floor: floorLabel,
        Level: floorObj?.number,
        Occupancy: t(`${occLabelKey}`),
        BuildupArea: builtUp.toFixed(2),
        FloorArea: floor.toFixed(2),
        key: floorLabel,
      };
      if (includeDeduction) {
        row.Deduction = deduction.toFixed(2);
      }
      floors.push(row);
    });
  });

  if (includeTotal) {
    const totalRow = {
      Floor: t("BPA_TOTAL"),
      Level: "",
      Occupancy: "",
      BuildupArea: `${totalBuiltUpArea.toFixed(2)} ${t("BPA_SQ_MTRS_LABEL")}`,
      FloorArea: `${totalFloorArea.toFixed(2)} ${t("BPA_SQ_MTRS_LABEL")}`,
    };
    if (includeDeduction) {
      totalRow.Deduction = `${totalDeduction.toFixed(2)} ${t("BPA_SQ_MTRS_LABEL")}`;
    }
    floors.push(totalRow);
  }

  return floors;
};

/**
 * Hides FORWARD* workflow actions when APPROVE is already available in the user's role-filtered actions.
 */
export const filterForwardWhenApprovePresent = (actions) => {
  if (!Array.isArray(actions) || actions.length === 0) return actions;
  const hasApprove = actions.some((act) => (act?.action || "").trim().toUpperCase() === "APPROVE");
  if (!hasApprove) return actions;
  return actions.filter((act) => !(act?.action || "").trim().toUpperCase().includes("FORWARD"));
};