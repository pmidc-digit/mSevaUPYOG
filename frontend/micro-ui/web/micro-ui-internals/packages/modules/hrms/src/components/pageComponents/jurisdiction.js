import { CardLabel, Dropdown, LabelFieldPair, Loader, RemoveableTag, MultiSelectDropdown, LinkLabel } from "@mseva/digit-ui-react-components";
import React, { useEffect, useState } from "react";
import cleanup from "../Utils/cleanup";
import { BOUNDARY_TYPE, REGION_DATA } from "../../../../../constants/DistrcitRegionBifurcation";
 //import MultiSelectDropdown from "./Multiselect";

const Jurisdictions = ({ t, config, onSelect, userType, formData }) => {
  const tenantId = Digit.ULBService.getCurrentTenantId();
  const [inactiveJurisdictions, setInactiveJurisdictions] = useState([]);
  const { data: data = {}, isLoading } = Digit.Hooks.hrms.useHrmsMDMS(tenantId, "egov-hrms", "HRMSRolesandDesignation") || {};
  const { data: parentRoleGroups = [] } = Digit.Hooks.useCustomMDMS(tenantId, "ACCESSCONTROL-ROLES", [
    { name: "roleGroups" },
    { name: "obpasExcludedRoles" },
  ]);


  const [jurisdictions, setjurisdictions] = useState(
    formData?.Jurisdictions && formData?.Jurisdictions?.length > 0
      ? formData.Jurisdictions.map((jurisdiction, index) => ({
          ...jurisdiction,
          key: jurisdiction.key !== undefined ? jurisdiction.key : index + 1,
          service: jurisdiction?.service || null, // Preserve service field
        }))
      : [
          {
            id: undefined,
            key: 1,
            hierarchy: null,
            boundaryType: null,
            boundary: null,
            service: null,
            roles: [],
          },
        ]
  );

  useEffect(() => {
    const jurisdictionsData = jurisdictions?.map((jurisdiction) => {
      let res = {
        id: jurisdiction?.id,
        hierarchy: typeof jurisdiction?.hierarchy === 'string'
          ? jurisdiction?.hierarchy
          : jurisdiction?.hierarchy?.code,
        boundaryType: typeof jurisdiction?.boundaryType === 'string'
          ? jurisdiction?.boundaryType
          : jurisdiction?.boundaryType?.label,
        boundary: typeof jurisdiction?.boundary === 'string'
          ? jurisdiction?.boundary
          : jurisdiction?.boundary?.code,
        tenantId: typeof jurisdiction?.boundary === 'string'
          ? jurisdiction?.boundary
          : jurisdiction?.boundary?.code,
        service: jurisdiction?.service, 
        auditDetails: jurisdiction?.auditDetails,
      };
      res = cleanup(res);
      if (jurisdiction?.roles) {
        res["roles"] = jurisdiction?.roles.map((ele) => {
          return ele;
        });
      }
      return res;
    });

    onSelect(
      config.key,
      [...jurisdictionsData, ...inactiveJurisdictions].filter((value) => Object.keys(value).length !== 0)
    );
  }, [jurisdictions]);

  const reviseIndexKeys = () => {
    setjurisdictions((prev) => prev.map((unit, index) => ({ ...unit, key: index + 1 })));
  };

  const handleAddUnit = () => {
    setjurisdictions((prev) => {
      const maxKey = prev.length > 0 ? Math.max(...prev.map(j => j.key || 0)) : 0;
      return [
        ...prev,
        {
          key: maxKey + 1,
          hierarchy: null,
          boundaryType: null,
          boundary: null,
          service: null,
          roles: [],
        },
      ];
    });
  };
  const handleRemoveUnit = (unit) => {
    if (unit.id) {
      let res = {
        id: unit?.id,
        hierarchy: typeof unit?.hierarchy === 'string'
          ? unit?.hierarchy
          : unit?.hierarchy?.code,
        boundaryType: typeof unit?.boundaryType === 'string'
          ? unit?.boundaryType
          : unit?.boundaryType?.label,
        boundary: typeof unit?.boundary === 'string'
          ? unit?.boundary
          : unit?.boundary?.code,
        tenantId: typeof unit?.boundary === 'string'
          ? unit?.boundary
          : unit?.boundary?.code,
        auditDetails: unit?.auditDetails,
        isdeleted: true,
        isActive: false,
      };
      res = cleanup(res);
      if (unit?.roles) {
        res["roles"] = unit?.roles.map((ele) => {
          delete ele.description;
          return ele;
        });
      }
      setInactiveJurisdictions([...inactiveJurisdictions, res]);
    }
    setjurisdictions((prev) => prev.filter((el) => el.key !== unit.key));
    if (FormData.errors?.Jurisdictions?.type == unit.key) {
      clearErrors("Jurisdictions");
    }
    reviseIndexKeys();
  };
  let hierarchylist = [];
  let boundaryTypeoption = [];
  const [focusIndex, setFocusIndex] = useState(-1);

  function gethierarchylistdata() {
    return data?.MdmsRes?.["egov-location"]["TenantBoundary"].map((ele) => ele.hierarchyType);
  }

  function getboundarydata() {
    return [];
  }

  function getroledata() {
    const excludedCodes = new Set(
      (parentRoleGroups?.["ACCESSCONTROL-ROLES"]?.obpasExcludedRoles || []).map((r) => r?.code).filter(Boolean)
    );
    return (data?.MdmsRes?.["ACCESSCONTROL-ROLES"]?.roles || [])
      .filter((role) => !excludedCodes.has(role?.code))
      .map((role) => {
        return { code: role.code, name: role?.name ? role?.name : " ", labelKey: "ACCESSCONTROL_ROLES_ROLES_" + role.code };
      });
  }

  // Helper function to get hierarchy value for dropdown
  const getHierarchyValue = (jurisdiction, hierarchyData) => {
    if (!jurisdiction.hierarchy) return null;
    if (typeof jurisdiction.hierarchy === 'object') return jurisdiction.hierarchy;
    // If it's a string code, find the matching object from MDMS
    return hierarchyData?.find(h => h.code === jurisdiction.hierarchy) || null;
  };

  // Helper function to get boundaryType value for dropdown
  const getBoundaryTypeValue = (jurisdiction, boundaryTypeData) => {
   // debugger
    //console.log("boundaryTypeData",boundaryTypeData)
    if (!jurisdiction.boundaryType) return null;
    if (typeof jurisdiction.boundaryType === 'object') return jurisdiction.boundaryType;
    // If it's a string label, find matching object (MDMS label/code casing differs across hierarchies)
    const searchVal = String(jurisdiction.boundaryType).toLowerCase();
    return boundaryTypeData?.find(bt => String(bt.label).toLowerCase() === searchVal || String(bt.code).toLowerCase() === searchVal) || null;
  };

  // Helper function to get boundary value for dropdown
  const getBoundaryValue = (jurisdiction, boundaryData) => {
    if (!jurisdiction.boundary) return null;
    if (typeof jurisdiction.boundary === 'object') return jurisdiction.boundary;
    // If it's a string code, find matching object
    return boundaryData?.find(b => b.code === jurisdiction.boundary) || null;
  };

  if (isLoading) {
    return <Loader />;
  }

  // if (!formData?.employeeType || !formData?.employeeType?.code) {
  //   return null;
  // }

  return (
    <div>
      {jurisdictions?.map((jurisdiction, index) => (
        <div>
        {formData?.employeeType?.code === "OBPS_EMP"?
        <JurisdictionOBPAS
          t={t}
          formData={formData}
          jurisdictions={jurisdictions}
          key={jurisdiction.key}
          keys={jurisdiction.key}
          data={data}
          jurisdiction={jurisdiction}
          setjurisdictions={setjurisdictions}
          index={index}
          focusIndex={focusIndex}
          setFocusIndex={setFocusIndex}
          gethierarchylistdata={gethierarchylistdata}
          hierarchylist={hierarchylist}
          boundaryTypeoption={boundaryTypeoption}
          getboundarydata={getboundarydata}
          getroledata={getroledata}
          handleRemoveUnit={handleRemoveUnit}
          getHierarchyValue={getHierarchyValue}
          getBoundaryTypeValue={getBoundaryTypeValue}
          getBoundaryValue={getBoundaryValue}
        /> : 
        <Jurisdiction
          t={t}
          formData={formData}
          jurisdictions={jurisdictions}
          key={jurisdiction.key}
          keys={jurisdiction.key}
          data={data}
          jurisdiction={jurisdiction}
          setjurisdictions={setjurisdictions}
          index={index}
          focusIndex={focusIndex}
          setFocusIndex={setFocusIndex}
          gethierarchylistdata={gethierarchylistdata}
          hierarchylist={hierarchylist}
          boundaryTypeoption={boundaryTypeoption}
          getboundarydata={getboundarydata}
          getroledata={getroledata}
          handleRemoveUnit={handleRemoveUnit}
          getHierarchyValue={getHierarchyValue}
          getBoundaryTypeValue={getBoundaryTypeValue}
          getBoundaryValue={getBoundaryValue}
        />
      }
        </div>
      ))}
      <LinkLabel
        style={{
          display: "inline-block",
          padding: "8px 16px",
          background: "linear-gradient(135deg, #2563eb, #1e40af)",
          color: "#FFFFFF",
          borderRadius: "4px",
          cursor: "pointer",
          fontSize: "13px",
          fontWeight: "600",
          textDecoration: "none",
          marginTop: "16px",
          marginBottom: "8px",
          border: "none",
          transition: "background-color 0.2s ease",
        }}
        onClick={handleAddUnit}
      >
        {t("HR_ADD_JURISDICTION")}
      </LinkLabel>
    </div>
  );
};

function Jurisdiction({
  t,
  data,
  jurisdiction,
  jurisdictions,
  setjurisdictions,
  gethierarchylistdata,
  handleRemoveUnit,
  hierarchylist,
  getroledata,
  roleoption,
  index,
  getHierarchyValue,
  getBoundaryTypeValue,
  getBoundaryValue,
}) {



  const tenantId = Digit.ULBService.getCurrentTenantId();

  const [BoundaryType, selectBoundaryType] = useState([]);
  const [Boundary, selectboundary] = useState([]);
  const [getRoles, setRoles] = useState([]);
  const [isInitialized, setIsInitialized] = useState(false);
  const jurisdictionKeyRef = React.useRef(jurisdiction.key);

  // Initialize Boundary dropdown immediately if data is available
  useEffect(() => {
    if (data?.MdmsRes?.tenant?.tenants) {
      const allCities = data?.MdmsRes?.tenant?.tenants
        .filter((city) => city.code != Digit.ULBService.getStateId())
        .map((city) => {
          return { ...city, i18text: Digit.Utils.locale.getCityLocale(city.code) };
        });
      selectboundary(allCities);
    }
  }, [data?.MdmsRes]);

  useEffect(() => {
    // Get hierarchy code - handle both string and object formats
    const hierarchyCode = typeof jurisdiction?.hierarchy === 'string' 
      ? jurisdiction?.hierarchy 
      : jurisdiction?.hierarchy?.code;

    if (hierarchyCode && data?.MdmsRes?.["egov-location"]["TenantBoundary"]) {
      const boundaryTypes = data?.MdmsRes?.["egov-location"]["TenantBoundary"]
        .filter((ele) => {
          return ele?.hierarchyType?.code == hierarchyCode;
        })
        .map((item) => {
          return { ...item.boundary, i18text: Digit.Utils.locale.convertToLocale(item.boundary.label, "EGOV_LOCATION_BOUNDARYTYPE") };
        });
      //  console.log("boundaryTypes",boundaryTypes)
      selectBoundaryType(boundaryTypes);
    }
  }, [jurisdiction?.hierarchy, data?.MdmsRes]);
  const tenant = Digit.ULBService.getCurrentTenantId();

  const { data: roleGroups = [], isLoading: roleGroupsLoading } = Digit.Hooks.useCustomMDMS(tenantId, "ACCESSCONTROL-ROLES", [
    { name: "roleGroups" },
    { name: "obpasExcludedRoles" },
  ]);


  // Initialize boundary object only once on mount if needed
  useEffect(() => {

    // Only run if this is the correct component instance for this jurisdiction key
    if (jurisdictionKeyRef.current !== jurisdiction.key) {
      // Jurisdiction data has changed, reset initialization
      setIsInitialized(false);
      jurisdictionKeyRef.current = jurisdiction.key;
    }

    // Only run if not already initialized and boundary exists
    if (!isInitialized && Boundary?.length > 0 && jurisdiction?.boundary) {
      const boundaryCode = typeof jurisdiction?.boundary === 'string' 
        ? jurisdiction?.boundary 
        : jurisdiction?.boundary?.code;


      // Only convert string to object, don't update if already an object
      if (boundaryCode && typeof jurisdiction?.boundary === 'string') {
        const boundaryObj = Boundary?.find((ele) => ele.code === boundaryCode);
        if (boundaryObj) {
          selectedboundary(boundaryObj);
          setIsInitialized(true);
        }
      } else if (typeof jurisdiction?.boundary === 'object') {
        // Already an object, mark as initialized
        setIsInitialized(true);
      }
    }
  }, [Boundary, isInitialized, jurisdiction?.boundary, jurisdiction.key]);

  // Restore roles when jurisdiction already has a service selected (e.g., when navigating back)
  useEffect(() => {
    if (jurisdiction?.service && data?.MdmsRes?.["ACCESSCONTROL-ROLES"]?.roles) {
      handleService(jurisdiction.service);
    }
  }, [jurisdiction?.service, data?.MdmsRes, roleGroups?.["ACCESSCONTROL-ROLES"]?.obpasExcludedRoles]);

  const selectHierarchy = (value) => {
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => {
      return pre.map((item) => {
        if (item.key === currentKey) {
          return { ...item, hierarchy: value };
        }
        return item;
      });
    });
  };

  const selectboundaryType = (value) => {
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => {
      const result = pre.map((item) => {
        if (item.key === currentKey) {
          return { ...item, boundaryType: value };
        }
        return item;
      });
      return result;
    });
  };

  const selectedboundary = (value) => {
    const currentKey = jurisdiction.key;
    const boundaryCode = value?.code || value;
    setjurisdictions((pre) => {
      const result = pre.map((item) => {
        if (item.key === currentKey) {
          return { 
            ...item, 
            boundary: value,
            tenantId: boundaryCode
          };
        }
        return item;
      });
      return result;
    });
  };

  const handleService = (value) => {

    const groupId = value?.groupId;

    const rolesData = data?.MdmsRes?.["ACCESSCONTROL-ROLES"].roles;
    const excludedCodes = new Set(
      (roleGroups?.["ACCESSCONTROL-ROLES"]?.obpasExcludedRoles || []).map((r) => r?.code).filter(Boolean)
    );

    const filterData = rolesData?.filter((item) => item?.groupId == groupId && !excludedCodes.has(item?.code));


    const mapRoles = filterData?.map((roles) => {
      return { code: roles.code, name: roles?.name ? roles?.name : " ", labelKey: "ACCESSCONTROL_ROLES_ROLES_" + roles.code, description: value?.groupName || roles?.description || "" };
    });


    setRoles(mapRoles);

    // Store the selected service in jurisdiction state
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, service: value };
      }
      return item;
    }));
  };

  const selectrole = (e, data) => {
    let res = [];
    e &&
      e?.map((ob) => {
        res.push(ob?.[1]);
      });

    res?.forEach((resData) => {
      resData.labelKey = "ACCESSCONTROL_ROLES_ROLES_" + resData.code;
      resData.description = resData?.description || data?.groupName || ""
    });


    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, roles: res };
      }
      return item;
    }));
  };

  const onRemove = (index, key) => {
    let afterRemove = jurisdiction?.roles.filter((value, i) => {
      return i !== index;
    });
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, roles: afterRemove };
      }
      return item;
    }));
  };
  return (
    <div key={jurisdiction?.keys} style={{ marginBottom: "16px" }}>
      <div style={{ border: "1px solid #E3E3E3", padding: "16px", marginTop: "8px" }}>
        <LabelFieldPair>
          <div className="label-field-pair" style={{ width: "100%" }}>
            <h2 className="card-label card-label-smaller hrms-text-transform-none" style={{ color: "#505A5F" }}>
              {t("HR_JURISDICTION")} {index + 1}
            </h2>
          </div>
          {jurisdictions.length > 1 ? (
            <div
              style={{
                display: "flex",
                justifyContent: "flex-end",
                marginBottom: "16px",
                paddingRight: "8px",
              }}
            >
              <div
              className="hrms-delete-icon-button"
                onClick={() => handleRemoveUnit(jurisdiction)}
                // onMouseEnter={(e) => {
                //   const svg = e.currentTarget.querySelector("svg");
                //   const path = svg.querySelector("path");
                //   e.currentTarget.style.transform = "scale(1.1)";
                //   e.currentTarget.style.opacity = "0.8";
                //   path.style.fill = "#2341e9b2";
                // }}
                // onMouseLeave={(e) => {
                //   const svg = e.currentTarget.querySelector("svg");
                //   const path = svg.querySelector("path");
                //   e.currentTarget.style.transform = "scale(1)";
                //   e.currentTarget.style.opacity = "1";
                //   path.style.fill = "#6b7280";
                // }}
                // style={{
                //   cursor: "pointer",
                //   padding: "4px",
                //   borderRadius: "4px",
                //   display: "flex",
                //   alignItems: "center",
                //   justifyContent: "center",
                //   transition: "all 0.2s ease",
                //   backgroundColor: "transparent",
                // }}
              >
                <svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <path d="M1 16C1 17.1 1.9 18 3 18H11C12.1 18 13 17.1 13 16V4H1V16ZM14 1H10.5L9.5 0H4.5L3.5 1H0V3H14V1Z" fill="#6b7280" />
                </svg>
              </div>
            </div>
          ) : null}
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel isMandatory={true} className="card-label-smaller hrms-text-transform-none">{`${t("HR_HIERARCHY_LABEL")}`}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            selected={getHierarchyValue(jurisdiction, gethierarchylistdata(hierarchylist))}
            disable={false}
            isMandatory={true}
            option={gethierarchylistdata(hierarchylist) || []}
            select={selectHierarchy}
            optionKey="code"
            placeholder={t("HR_HIERARCHY_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("HR_BOUNDARY_TYPE_LABEL")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={getBoundaryTypeValue(jurisdiction, BoundaryType)}
            disable={BoundaryType?.length === 0}
            option={BoundaryType}
            select={selectboundaryType}
            optionKey="i18text"
            placeholder={t("HR_BOUNDARY_TYPE_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("HR_BOUNDARY_LABEL")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={getBoundaryValue(jurisdiction, Boundary)}
            disable={Boundary?.length === 0}
            option={Boundary}
            select={selectedboundary}
            optionKey="i18text"
            placeholder={t("HR_BOUNDARY_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>

        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("SELECT_SERVICE")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={jurisdiction?.service}
            // disable={Boundary?.length === 0}
            option={roleGroups?.["ACCESSCONTROL-ROLES"]?.roleGroups}
            select={handleService}
            optionKey="groupName"
            placeholder={t("HR_SERVICE_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>

        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{t("HR_COMMON_TABLE_COL_ROLE")} <span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <div className="form-field hrmsMLS">
            <MultiSelectDropdown
              className="form-field"
              isMandatory={true}
              defaultUnit="Selected"
              selected={jurisdiction?.roles}
              // options={getroledata(roleoption)}
              options={getRoles}
              onSelect={selectrole}
              optionsKey="name"
              defaultLabel={t("HR_ROLE_PLACEHOLDER")}
              t={t}
            />
            <div className="tag-container">
              {jurisdiction?.roles.length > 0 &&
                jurisdiction?.roles.map((value, index) => {
                  return <RemoveableTag key={index} text={`${t(value["labelKey"]).slice(0, 22)} ...`} onClick={() => onRemove(index, value)} />;
                })}
            </div>
          </div>
        </LabelFieldPair>
      </div>
    </div>
  );
}


function JurisdictionOBPAS({
  t,
  data,
  jurisdiction,
  jurisdictions,
  setjurisdictions,
  gethierarchylistdata,
  handleRemoveUnit,
  hierarchylist,
  getroledata,
  roleoption,
  index,
  getHierarchyValue,
  getBoundaryTypeValue,
  getBoundaryValue,
}) {

  const tenantId = Digit.ULBService.getCurrentTenantId();

  const [Boundary, selectboundary] = useState([]);
  const [getRoles, setRoles] = useState([]);
  const [isInitialized, setIsInitialized] = useState(false);
  const jurisdictionKeyRef = React.useRef(jurisdiction.key);

  const boundaryTypeOptions = BOUNDARY_TYPE.map((bt) => ({
    ...bt,
    label: bt.name,
    i18text: t(bt.name) || bt.name,
  }));

  useEffect(() => {
    const selectedBoundaryType = typeof jurisdiction?.boundaryType === 'string'
      ? jurisdiction?.boundaryType
      : jurisdiction?.boundaryType?.code || jurisdiction?.boundaryType?.label;

    if (!selectedBoundaryType) {
      selectboundary([]);
      return;
    }

    const typeLower = selectedBoundaryType.toLowerCase();
    if (typeLower === "region") {
      const regionOptions = REGION_DATA.map((region) => ({
        code: region.code,
        name: region.regionName,
        i18text: t(region.regionName) || region.regionName,
      }));
      selectboundary(regionOptions);
    } else if (typeLower === "district") {
      const districtOptions = [];
      REGION_DATA.forEach((region) => {
        region.districts.forEach((district) => {
          if (!districtOptions.find((d) => d.code === district.code)) {
            districtOptions.push({
              code: district.code,
              name: district.districtName,
              i18text: t(district.districtName) || district.districtName,
            });
          }
        });
      });
      selectboundary(districtOptions);
    } else if (typeLower === "city") {
      if (data?.MdmsRes?.tenant?.tenants) {
        const allCities = data?.MdmsRes?.tenant?.tenants
          .filter((city) => city.code != Digit.ULBService.getStateId())
          .map((city) => ({
            ...city,
            i18text: Digit.Utils.locale.getCityLocale(city.code),
          }));
        selectboundary(allCities);
      } else {
        selectboundary([]);
      }
    } else {
      selectboundary([]);
    }
  }, [jurisdiction?.boundaryType, data?.MdmsRes]);

  const getBoundaryTypeValueOBPAS = (jurisdiction, boundaryTypeData) => {
    if (!jurisdiction.boundaryType) return null;
    if (typeof jurisdiction.boundaryType === 'object') return jurisdiction.boundaryType;
    const searchVal = String(jurisdiction.boundaryType).toLowerCase();
    return boundaryTypeData?.find(bt => String(bt.label).toLowerCase() === searchVal || String(bt.code).toLowerCase() === searchVal) || null;
  };

  const getBoundaryValueOBPAS = (jurisdiction, boundaryData) => {
    if (!jurisdiction.boundary) return null;
    if (typeof jurisdiction.boundary === 'object') return jurisdiction.boundary;
    const searchVal = String(jurisdiction.boundary).toLowerCase();
    return boundaryData?.find(b => String(b.code).toLowerCase() === searchVal || String(b.name).toLowerCase() === searchVal) || null;
  };

  const tenant = Digit.ULBService.getCurrentTenantId();

  const { data: roleGroups = [], isLoading: roleGroupsLoading } = Digit.Hooks.useCustomMDMS(tenantId, "ACCESSCONTROL-ROLES", [
    { name: "roleGroups" },
    { name: "obpasExcludedRoles" },
  ]);


  // Initialize boundary object only once on mount if needed
  useEffect(() => {

    // Only run if this is the correct component instance for this jurisdiction key
    if (jurisdictionKeyRef.current !== jurisdiction.key) {
      // Jurisdiction data has changed, reset initialization
      setIsInitialized(false);
      jurisdictionKeyRef.current = jurisdiction.key;
    }

    // Only run if not already initialized and boundary exists
    if (!isInitialized && Boundary?.length > 0 && jurisdiction?.boundary) {
      const boundaryCode = typeof jurisdiction?.boundary === 'string' 
        ? jurisdiction?.boundary 
        : jurisdiction?.boundary?.code;


      // Only convert string to object, don't update if already an object
      if (boundaryCode && typeof jurisdiction?.boundary === 'string') {
        const boundaryObj = Boundary?.find((ele) => ele.code === boundaryCode);
        if (boundaryObj) {
          selectedboundary(boundaryObj);
          setIsInitialized(true);
        }
      } else if (typeof jurisdiction?.boundary === 'object') {
        // Already an object, mark as initialized
        setIsInitialized(true);
      }
    }
  }, [Boundary, isInitialized, jurisdiction?.boundary, jurisdiction.key]);

  // Restore roles when jurisdiction already has a service selected (e.g., when navigating back)
  useEffect(() => {
    if (jurisdiction?.service && data?.MdmsRes?.["ACCESSCONTROL-ROLES"]?.roles) {
      handleService(jurisdiction.service);
    }
  }, [jurisdiction?.service, data?.MdmsRes, roleGroups?.["ACCESSCONTROL-ROLES"]?.obpasExcludedRoles]);

  const selectHierarchy = (value) => {
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => {
      return pre.map((item) => {
        if (item.key === currentKey) {
          return { ...item, hierarchy: value };
        }
        return item;
      });
    });
  };

  const selectboundaryType = (value) => {
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => {
      const result = pre.map((item) => {
        if (item.key === currentKey) {
          return { 
            ...item, 
            boundaryType: value,
            boundary: null,
            tenantId: null
          };
        }
        return item;
      });
      return result;
    });
  };

  const selectedboundary = (value) => {
    const currentKey = jurisdiction.key;
    const boundaryCode = value?.code || value;
    setjurisdictions((pre) => {
      const result = pre.map((item) => {
        if (item.key === currentKey) {
          return { 
            ...item, 
            boundary: value,
            tenantId: boundaryCode
          };
        }
        return item;
      });
      return result;
    });
  };

  const handleService = (value) => {

    const groupId = value?.groupId;

    const rolesData = data?.MdmsRes?.["ACCESSCONTROL-ROLES"].roles;
    const excludedCodes = new Set(
      (roleGroups?.["ACCESSCONTROL-ROLES"]?.obpasExcludedRoles || []).map((r) => r?.code).filter(Boolean)
    );

    const filterData = rolesData?.filter((item) => item?.groupId == groupId && !excludedCodes.has(item?.code));


    const mapRoles = filterData?.map((roles) => {
      return { code: roles.code, name: roles?.name ? roles?.name : " ", labelKey: "ACCESSCONTROL_ROLES_ROLES_" + roles.code, description: value?.groupName || roles?.description || "" };
    });


    setRoles(mapRoles);

    // Store the selected service in jurisdiction state
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, service: value };
      }
      return item;
    }));
  };

  const selectrole = (e, data) => {
    let res = [];
    e &&
      e?.map((ob) => {
        res.push(ob?.[1]);
      });

    res?.forEach((resData) => {
      resData.labelKey = "ACCESSCONTROL_ROLES_ROLES_" + resData.code;
      resData.description = resData?.description || data?.groupName || ""
    });


    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, roles: res };
      }
      return item;
    }));
  };

  const onRemove = (index, key) => {
    let afterRemove = jurisdiction?.roles.filter((value, i) => {
      return i !== index;
    });
    const currentKey = jurisdiction.key;
    setjurisdictions((pre) => pre.map((item) => {
      if (item.key === currentKey) {
        return { ...item, roles: afterRemove };
      }
      return item;
    }));
  };
  return (
    <div key={jurisdiction?.keys} style={{ marginBottom: "16px" }}>
      <div style={{ border: "1px solid #E3E3E3", padding: "16px", marginTop: "8px" }}>
        <LabelFieldPair>
          <div className="label-field-pair" style={{ width: "100%" }}>
            <h2 className="card-label card-label-smaller hrms-text-transform-none" style={{ color: "#505A5F" }}>
              {t("HR_JURISDICTION")} {index + 1}
            </h2>
          </div>
          {jurisdictions.length > 1 ? (
            <div
              style={{
                display: "flex",
                justifyContent: "flex-end",
                marginBottom: "16px",
                paddingRight: "8px",
              }}
            >
              <div
              className="hrms-delete-icon-button"
                onClick={() => handleRemoveUnit(jurisdiction)}
                // onMouseEnter={(e) => {
                //   const svg = e.currentTarget.querySelector("svg");
                //   const path = svg.querySelector("path");
                //   e.currentTarget.style.transform = "scale(1.1)";
                //   e.currentTarget.style.opacity = "0.8";
                //   path.style.fill = "#2341e9b2";
                // }}
                // onMouseLeave={(e) => {
                //   const svg = e.currentTarget.querySelector("svg");
                //   const path = svg.querySelector("path");
                //   e.currentTarget.style.transform = "scale(1)";
                //   e.currentTarget.style.opacity = "1";
                //   path.style.fill = "#6b7280";
                // }}
                // style={{
                //   cursor: "pointer",
                //   padding: "4px",
                //   borderRadius: "4px",
                //   display: "flex",
                //   alignItems: "center",
                //   justifyContent: "center",
                //   transition: "all 0.2s ease",
                //   backgroundColor: "transparent",
                // }}
              >
                <svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <path d="M1 16C1 17.1 1.9 18 3 18H11C12.1 18 13 17.1 13 16V4H1V16ZM14 1H10.5L9.5 0H4.5L3.5 1H0V3H14V1Z" fill="#6b7280" />
                </svg>
              </div>
            </div>
          ) : null}
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel isMandatory={true} className="card-label-smaller hrms-text-transform-none">{`${t("HR_HIERARCHY_LABEL")}`}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            selected={getHierarchyValue(jurisdiction, gethierarchylistdata(hierarchylist))}
            disable={false}
            isMandatory={true}
            option={gethierarchylistdata(hierarchylist) || []}
            select={selectHierarchy}
            optionKey="code"
            placeholder={t("HR_HIERARCHY_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("HR_BOUNDARY_TYPE_LABEL")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={getBoundaryTypeValueOBPAS(jurisdiction, boundaryTypeOptions)}
            disable={boundaryTypeOptions?.length === 0}
            option={boundaryTypeOptions}
            select={selectboundaryType}
            optionKey="i18text"
            placeholder={t("HR_BOUNDARY_TYPE_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>
        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("HR_BOUNDARY_LABEL")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={getBoundaryValueOBPAS(jurisdiction, Boundary)}
            disable={Boundary?.length === 0}
            option={Boundary}
            select={selectedboundary}
            optionKey="i18text"
            placeholder={t("HR_BOUNDARY_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>

        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{`${t("SELECT_SERVICE")} `}<span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <Dropdown
            className="form-field"
            isMandatory={true}
            selected={jurisdiction?.service}
            // disable={Boundary?.length === 0}
            option={roleGroups?.["ACCESSCONTROL-ROLES"]?.roleGroups}
            select={handleService}
            optionKey="groupName"
            placeholder={t("HR_SERVICE_PLACEHOLDER")}
            t={t}
          />
        </LabelFieldPair>

        <LabelFieldPair>
          <CardLabel className="card-label-smaller hrms-text-transform-none">{t("HR_COMMON_TABLE_COL_ROLE")} <span className="hrms-emp-mapping__required-asterisk"> * </span></CardLabel>
          <div className="form-field hrmsMLS">
            <MultiSelectDropdown
              className="form-field"
              isMandatory={true}
              defaultUnit="Selected"
              selected={jurisdiction?.roles}
              // options={getroledata(roleoption)}
              options={getRoles}
              onSelect={selectrole}
              optionsKey="name"
              defaultLabel={t("HR_ROLE_PLACEHOLDER")}
              t={t}
            />
            <div className="tag-container">
              {jurisdiction?.roles.length > 0 &&
                jurisdiction?.roles.map((value, index) => {
                  return <RemoveableTag key={index} text={`${t(value["labelKey"]).slice(0, 22)} ...`} onClick={() => onRemove(index, value)} />;
                })}
            </div>
          </div>
        </LabelFieldPair>
      </div>
    </div>
  );
}

export default Jurisdictions;
