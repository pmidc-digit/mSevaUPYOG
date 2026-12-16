//For employee:
export const serviceMappings = [
  {
    serviceName: "wns",
    path: "/employee/wns/search",
  },
  {
    serviceName: "pt",
    path: "/employee/pt-mutation/propertySearch",
  },
  {
    serviceName: "tradelicence",
    path: "/employee/tradelicence/search",
  },
  {
    serviceName: "fire-noc",
    path: "/employee/fire-noc/search",
  },
  {
    serviceName: "ptr",
    path: "/digit-ui/employee/ptr/petservice/new-application",
  },
  {
    serviceName: "ndc",
    path: "/digit-ui/employee/ndc/create",
  },
  {
    serviceName: "chb",
    path: "/digit-ui/employee/chb/bookHall",
  },
  {
    serviceName: "wsdc",
    path: "/digit-ui/employee/ws/water/search-connection",
  },
  {
    serviceName: "swdc",
    path: "/digit-ui/employee/ws/sewerage/search-connection",
  },
  {
    serviceName: "billamend",
    path: "/employee/bill-amend/search",
  },
];

//For citizen:
export const citizenServiceMappings = [
  {
    serviceName: "BF_LG_WC",
    path: "citizen/wns/search",
  },
  {
    serviceName: "BF_LG_SC",
    path: "citizen/wns/search",
  },
  {
    serviceName: "BF_PT",
    path: "digit-ui/citizen/pt/property/create-application",
  },
  {
    serviceName: "BF_TL",
    path: "digit-ui/citizen/tl/tradelicence/new-application",
    categoryRoutes: {
      FT: {
        requiresApplicationNo: false,
        buildUrl: ({ domain, serviceName }) => `${domain}/digit-ui/citizen/tl/tradelicence/new-application?&servicename=${encodeURIComponent(serviceName)}`,
      },
      DP: {
        requiresApplicationNo: true,
        buildUrl: ({ domain, applicationNo, tenantCode }) =>
          `${domain}/digit-ui/citizen/payment/collect/TL/${encodeURIComponent(applicationNo)}?tenantId=${encodeURIComponent(tenantCode)}`,
      },
      OR: {
        requiresApplicationNo: true,
        buildUrl: ({ domain, applicationNo, tenantCode }) =>
          `${domain}/digit-ui/citizen/tl/tradelicence/application/${encodeURIComponent(applicationNo)}/${encodeURIComponent(tenantCode)}`,
      },
      ED: {
        requiresApplicationNo: true,
        buildUrl: ({ domain, applicationNo, tenantCode }) =>
          `${domain}/digit-ui/citizen/tl/tradelicence/new-application?resume=${encodeURIComponent(applicationNo)}&appTenantId=${encodeURIComponent(tenantCode)}&sendback=true`,
      },
      VW: {
        requiresApplicationNo: true,
        buildUrl: ({ domain, applicationNo, tenantCode }) =>
          `${domain}/digit-ui/citizen/tl/tradelicence/application/${encodeURIComponent(applicationNo)}/${encodeURIComponent(tenantCode)}`,
      },
    },
  },
  {
    serviceName: "BF_FFL",
  },
];

/**
 * Resolves the target Citizen SSO redirect URL. When a mapping defines `categoryRoutes`
 * (e.g. BF_TL with CategoryType FT/DP/OR/ED/VW), routes by `CategoryType` and `Mseva_applicationNo`.
 */
export const resolveCitizenSsoRedirectUrl = ({ domain, serviceName, categoryType, applicationNo, tenantCode }) => {
  const mapping = citizenServiceMappings?.find((item) => item.serviceName === serviceName);
  if (!mapping?.path) {
    return { url: null, error: "Requested service not found" };
  }

  if (!mapping.categoryRoutes) {
    return {
      url: `${domain}/${mapping.path}?&servicename=${encodeURIComponent(serviceName)}`,
      error: null,
    };
  }

  const normalizedCategory = String(categoryType || "").trim().toUpperCase();
  // Default to FT when CategoryType is omitted to preserve backward compatibility
  const routeKey = normalizedCategory || "FT";
  const routeConfig = mapping.categoryRoutes[routeKey];

  if (!routeConfig) {
    return {
      url: null,
      error: `Unsupported CategoryType "${categoryType}" for ${serviceName}.`,
    };
  }

  const cleanAppNo = String(applicationNo || "").trim();
  if (routeConfig.requiresApplicationNo && !cleanAppNo) {
    return {
      url: null,
      error: "Application number (Mseva_applicationNo) is missing.",
    };
  }

  return {
    url: routeConfig.buildUrl({
      domain,
      serviceName,
      applicationNo: cleanAppNo,
      tenantCode: String(tenantCode || "").trim(),
    }),
    error: null,
  };
};
