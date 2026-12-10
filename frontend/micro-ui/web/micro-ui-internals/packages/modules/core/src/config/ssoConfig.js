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
  },
  {
    serviceName: "BF_FFL",
  },
];
