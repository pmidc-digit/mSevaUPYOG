package org.egov.report.repository.builder;

import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.google.gson.Gson;
import com.jayway.jsonpath.JsonPath;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.mdms.model.MasterDetail;
import org.egov.mdms.model.MdmsCriteria;
import org.egov.mdms.model.MdmsCriteriaReq;
import org.egov.mdms.model.ModuleDetail;
import org.egov.swagger.model.ExternalService;
import org.egov.swagger.model.ReportDefinition;
import org.egov.swagger.model.SearchColumn;
import org.egov.swagger.model.SearchParam;
import org.egov.tracer.model.CustomException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.*;

@Slf4j
@Component
public class ReportQueryBuilder {

    @Autowired
    private RestTemplate restTemplate;

    @Value("${mdms.search.enabled}")
    private boolean isSearchEnabled;

    @Value("${id.timezone}")
    private String timezone;



    public String buildQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition, String authToken, Long userId) {
        return buildQuery(searchParams, tenantId, reportDefinition, reportDefinition.getQuery(), authToken, userId, null, null);
    }

    public String buildQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition,
                             String queryTemplate, String authToken, Long userId, Integer limit, Integer offset) {

        String baseQuery = null;
        String effectiveTemplate = StringUtils.defaultString(queryTemplate, reportDefinition.getQuery());

        log.info("ReportDefinition: " + reportDefinition);
        if (effectiveTemplate.contains("UNION")) {
            baseQuery = generateUnionQuery(searchParams, tenantId, reportDefinition, effectiveTemplate);
        } else if (effectiveTemplate.contains("FULLJOIN")) {
            baseQuery = generateJoinQuery(searchParams, tenantId, reportDefinition, effectiveTemplate);
        } else {
            baseQuery = generateQuery(searchParams, tenantId, reportDefinition, effectiveTemplate);
        }

        try {
            if (reportDefinition.getExternalService() != null && reportDefinition.getExternalService().size() > 0) {
                baseQuery = populateExternalServiceValues(reportDefinition, baseQuery, tenantId, authToken);
            }
        } catch (JSONException e) {
            log.error("JSONException while populating external service values", e);
        }

        baseQuery = baseQuery.replaceAll("\\$tenantid", ":tenantId");

        baseQuery = baseQuery.replaceAll("\\$serviceID", ":serviceID");
        baseQuery = baseQuery.replaceAll("\\$userid", ":userId");

        if (searchParams != null) {
            for (SearchParam searchParam : searchParams) {
                if (searchParam.getName() == null) {
                    continue;
                }
                baseQuery = baseQuery.replaceAll("\\$" + java.util.regex.Pattern.quote(searchParam.getName()), ":" + searchParam.getName());
            }
        }

        baseQuery = appendPagination(baseQuery, limit, offset);

        log.info("baseQuery :" + baseQuery);
        return baseQuery;
    }

    /**
     * Appends LIMIT and OFFSET clauses only when explicitly supplied by the caller.
     */
    private String appendPagination(String query, Integer limit, Integer offset) {
        if (query == null || (limit == null && offset == null)) {
            return query;
        }
        String sanitized = query.trim().replaceAll(";+$", "");
        StringBuilder paginated = new StringBuilder(sanitized);
        String upper = sanitized.toUpperCase(Locale.ROOT);
        if (limit != null && !upper.matches("(?s).*\\bLIMIT\\b\\s+[:$\\d]+.*")) {
            paginated.append(" LIMIT :reportLimit");
        }
        if (offset != null && !upper.matches("(?s).*\\bOFFSET\\b\\s+[:$\\d]+.*")) {
            paginated.append(" OFFSET :reportOffset");
        }
        return paginated.toString();
    }

    private String populateExternalServiceValues(ReportDefinition reportDefinition, String baseQuery, String tenantid, String authToken)
            throws JSONException {
        String url;
        String res = "";
        String replacetableQuery = baseQuery;
        String requestInfoJson = "";
        String finalJson = "";
        for (ExternalService es : reportDefinition.getExternalService()) {

            if (es.getPostObject() != null) {
                //JsonObject jsonObjecttest = (new JsonParser()).parse(es.getPostObject()).getAsJsonObject();
                String jsonObjecttest = es.getPostObject();

                HashMap map = new HashMap();
                map.put("RequestInfo", getRInfo(authToken));
                //map.put(es.getObjectKey(),jsonObjecttest);
                try {
                    Gson gson = new Gson();
                    requestInfoJson = gson.toJson(map);
                } catch (Exception e1) {
                    // TODO Auto-generated catch block
                    log.error("Exception while converting gson to JSON: " + e1.getMessage());
                }
                requestInfoJson = StringUtils.chop(requestInfoJson);
                finalJson = jsonObjecttest.replaceAll("\\$RequestInfo", requestInfoJson);
                finalJson = finalJson.concat("}");
            }

            if (!isSearchEnabled) {
                log.info("Entering _get block");
                try {
                    url = es.getApiURL();
                } catch (Exception ex) {
                    throw new CustomException("YAML_CONFIG_ERROR", ex.getMessage());
                }
                log.info("URL from yaml config: " + url);
                url = url.replaceAll("\\$currentTime", Long.toString(getCurrentTime()));
                String[] stateid = null;
                if (es.getStateData() && (!tenantid.equals("default"))) {
                    log.info("State Data");
                    stateid = tenantid.split("\\.");
                    url = url.replaceAll("\\$tenantid", stateid[0]);
                    finalJson = finalJson.replaceAll("\\$tenantid", stateid[0]);
                } else {
                    log.info("Tenant Data");
                    url = url.replaceAll("\\$tenantId", tenantid);
                    finalJson = finalJson.replaceAll("\\$tenantid", tenantid);
                }
                log.info("Mapper Converted string with replaced values " + requestInfoJson);
                URI uri = URI.create(url);
                log.info("URI: " + uri);
                MultiValueMap<String, String> headers = new LinkedMultiValueMap<String, String>();
                Map headerMap = new HashMap<String, String>();
                headerMap.put("Content-Type", "application/json");
                headers.setAll(headerMap);
                HttpEntity<?> request = new HttpEntity<>(finalJson, headers);
                try {
                    if (es.getPostObject() != null) {
                        res = restTemplate.postForObject(uri, request, String.class);
                        log.info("Response - 1: " + res);
                    } else {
                        res = restTemplate.postForObject(uri, getRInfo(authToken), String.class);
                        log.info("Response - 2 : " + res);
                    }
                } catch (HttpClientErrorException e) {
                    log.error("Exception while fetching data from mdms: ", e);
                }
            } else {
                ObjectMapper mapper = new ObjectMapper();
                log.info("Entering _search block");
                url = es.getApiURL();
                log.info("URL from yaml config: " + url);
                String uri = null;
                MdmsCriteriaReq mdmsCriteriaReq = new MdmsCriteriaReq();
                String[] criteriaArray = null;
                Map<String, String> keyValueMap = new WeakHashMap<>();
                if (reportDefinition.getVersion().equals("1.0.0")) {
                    log.info("Entering old config block");
                    String[] splitUrl = url.split("[?]");
                    uri = splitUrl[0].replaceAll("_get", "_search");
                    String queryParam = null;
                    if (splitUrl[1].contains("|")) {
                        queryParam = splitUrl[1].split("|")[0];
                        criteriaArray = queryParam.split("[&]");
                    } else {
                        queryParam = splitUrl[1];
                        criteriaArray = queryParam.split("[&]");
                    }
                    log.info("criteria: " + criteriaArray);
                    for (String pair : criteriaArray) {
                        if (pair.split("=")[0].equals("tenantId"))
                            continue;
                        keyValueMap.put(pair.split("=")[0], pair.split("=")[1]);
                    }
                } else {
                    log.info("Entering new config block");
                    uri = url;
                    String criteria = es.getCriteria();
                    if (null != criteria) {
                        criteriaArray = criteria.split(",");
                        log.info("criteria: " + criteriaArray);
                        for (String pair : criteriaArray) {
                            if (pair.split("=")[0].equals("tenantId"))
                                continue;
                            keyValueMap.put(pair.split("=")[0], pair.split("=")[1]);
                        }

                    }
                }
                log.info("keyValueMap: " + keyValueMap);
                MasterDetail masterDetail = new MasterDetail();
                masterDetail.setName(keyValueMap.get("masterName"));
                masterDetail.setFilter(keyValueMap.get("filter"));
                List<MasterDetail> masterDetails = new ArrayList<>();
                masterDetails.add(masterDetail);
                ModuleDetail moduleDetail = new ModuleDetail();
                moduleDetail.setMasterDetails(masterDetails);
                moduleDetail.setModuleName(keyValueMap.get("moduleName"));
                List<ModuleDetail> moduleDetails = new ArrayList<>();
                moduleDetails.add(moduleDetail);
                MdmsCriteria mdmsCriteria = new MdmsCriteria();
                mdmsCriteria.setTenantId(tenantid);
                mdmsCriteria.setModuleDetails(moduleDetails);
                mdmsCriteriaReq.setMdmsCriteria(mdmsCriteria);
                mdmsCriteriaReq.setRequestInfo(getRInfo(authToken));
                log.info("URI: " + uri);
                try {
                    log.info("Request: " + mapper.writeValueAsString(mdmsCriteriaReq));
                    res = restTemplate.postForObject(uri, mdmsCriteriaReq, String.class);
                    log.info("MDMS response: " + res);
                } catch (Exception e) {
                    log.error("Exception while fetching data from mdms: ", e);
                }
            }


            Object jsonObject = JsonPath.read(res, es.getEntity());

            JSONArray mdmsArray = new JSONArray(jsonObject.toString());

            StringBuffer finalString = new StringBuffer();

            for (int i = 0; i < mdmsArray.length(); i++) {
                JSONObject obj = mdmsArray.getJSONObject(i);

                StringBuffer sb = new StringBuffer();
                sb.append("(");

                String[] jsonKeys = es.getKeyOrder().split(",");

                for (int k = 0; k < jsonKeys.length; k++) {

                    String value = "";
                    if (obj.has(jsonKeys[k])) {
                        value = String.valueOf(obj.get(jsonKeys[k]));
                    }
                    if (value.contains("'")) {
                        String formatted = value.replace("'", "''");
                        sb.append("'" + formatted + "'");

                    } else {
                        sb.append("'" + value + "'");
                    }

                    if ((k != jsonKeys.length - 1)) {
                        sb.append(",");
                    }
                }
                sb.append(")");
                if (i != (mdmsArray.length() - 1)) {
                    sb.append(",");
                }

                finalString.append(sb);

            }

            if (mdmsArray.length() == 0) {
                StringBuffer sb = new StringBuffer();
                sb.append("(");
                int i = 0;
                for (String key : es.getKeyOrder().split(",")) {
                    if (i != es.getKeyOrder().split(",").length - 1) {
                        sb.append("'',");
                    } else {
                        sb.append("''");
                    }
                    i++;
                }
                sb.append(")");
                finalString.append(sb);
            }

            replacetableQuery = replacetableQuery.replace(es.getTableName(), finalString.toString());

        }
        return replacetableQuery;
    }

    public String generateQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition, String inlineQuery) {


        StringBuffer query = new StringBuffer();

        if (inlineQuery != null) {

            query = new StringBuffer(inlineQuery);
        } else {
            query = new StringBuffer(reportDefinition.getQuery());
        }
        String orderByQuery = reportDefinition.getOrderByQuery();
        String groupByQuery = reportDefinition.getGroupByQuery();

        query = addSearchClause(searchParams, reportDefinition, query);

        if (groupByQuery != null) {
            query.append(" " + groupByQuery);
        }

        if (orderByQuery != null) {

            query.append(" " + orderByQuery);

        }
        log.info("generate baseQuery :" + query);
        return query.toString();
    }

    public String generateUnionQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition) {
        return generateUnionQuery(searchParams, tenantId, reportDefinition, reportDefinition.getQuery());
    }

    public String generateUnionQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition, String baseQuery) {

        String[] unionQueries = baseQuery.split("UNION");

        StringBuffer query = new StringBuffer();
        StringBuffer finalQuery = new StringBuffer();
        StringBuffer finalUnionQuery = new StringBuffer();

        for (int i = 0; i < unionQueries.length; i++) {

            query = new StringBuffer(unionQueries[i]);

            query = addSearchClause(searchParams, reportDefinition, query);

            String groupByQuery = reportDefinition.getGroupByQuery();
            if (groupByQuery != null) {
                query.append(" " + groupByQuery);
            }
            if (i > 0) {
                finalQuery.append(" UNION " + query.toString() + " ");
            } else {
                finalQuery.append(query.toString());
            }
        }


        String orderByQuery = reportDefinition.getOrderByQuery();

        String alteredOrderByQuery = "";
        if (finalQuery.toString().trim().contains("  UNION  ALL ")) {
            String[] unionall = finalQuery.toString().split("  UNION  ALL ");
            for (int j = 0; j < unionall.length; j++) {


                if (j < unionall.length - 1) {
                    finalUnionQuery.append(unionall[j]);
                    if (orderByQuery != null) {

                        finalUnionQuery.append(" " + orderByQuery);
                    }
                    finalUnionQuery.append(" UNION ALL ");

                } else {
                    finalUnionQuery.append(unionall[j]);
                    if (orderByQuery != null) {

                        finalUnionQuery.append(" " + orderByQuery);
                    }


                }
            }
        } else {

            finalUnionQuery.append(" " + finalQuery);
            if (orderByQuery != null) {

                finalUnionQuery.append(" " + orderByQuery);
            }
        }


        return finalUnionQuery.toString();
    }

    public String generateJoinQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition) {
        return generateJoinQuery(searchParams, tenantId, reportDefinition, reportDefinition.getQuery());
    }

    public String generateJoinQuery(List<SearchParam> searchParams, String tenantId, ReportDefinition reportDefinition, String baseQuery) {

        String[] joinQueries = baseQuery.split("FULLJOIN");

        StringBuffer query = new StringBuffer();
        StringBuffer finalQuery = new StringBuffer();

        for (int i = 0; i < joinQueries.length; i++) {

            query = new StringBuffer(joinQueries[i]);

            query = addSearchClause(searchParams, reportDefinition, query);
            String groupByQuery = reportDefinition.getGroupByQuery();
            if (groupByQuery != null) {
                if (i == 0) {
                    String[] group = groupByQuery.split("using");
                    groupByQuery = group[i];

                }
                groupByQuery = groupByQuery.replaceAll("\\$result", ("result" + i));
                query.append(" " + groupByQuery);
            }
            if (i > 0) {
                finalQuery.append(" JOIN " + query.toString() + " ");
            } else {
                finalQuery.append(query.toString());
            }
        }
        String orderByQuery = reportDefinition.getOrderByQuery();
        if (orderByQuery != null) {
            finalQuery.append(" " + orderByQuery);
        }

        finalQuery.toString();

        return finalQuery.toString();
    }

    private StringBuffer addSearchClause(List<SearchParam> searchParams, ReportDefinition reportDefinition,
			StringBuffer query) {
		String reportName = reportDefinition.getReportName();
		boolean isServiceOrAuthority = "service".equalsIgnoreCase(reportName)
				|| "authority".equalsIgnoreCase(reportName);

		for (SearchParam searchParam : searchParams) {
			String name = searchParam.getName();

			// Skip params starting with underscore
			if (name == null || name.startsWith("_"))
				continue;

			Object input = searchParam.getInput();

// Handle exclusion of serviceId / authorityId when input is 0 or "0"
			if (isServiceOrAuthority && ("serviceId".equalsIgnoreCase(name) || "authorityId".equalsIgnoreCase(name)
					|| "tenantId".equalsIgnoreCase(name))) {

				if ("0".equals(input) || Integer.valueOf(0).equals(input)) {
					log.info("Skipping " + name + " with value 0 for report: " + reportName);
					continue; // SKIP appending clause
				}
			}

			for (SearchColumn sc : reportDefinition.getSearchParams()) {
				if (name.equals(sc.getName())) {
					String clause = sc.getSearchClause();
					if (clause != null) {
						if (input instanceof ArrayList<?>) {
							ArrayList<?> list = (ArrayList<?>) input;
							if (!list.isEmpty()) {
								query.append(" ").append(clause);
							}
						} else {
							query.append(" ").append(clause);
						}
					}
				}
			}
		}

		return query;
	}



    public String buildInlineQuery(Object json) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        json = mapper.writeValueAsString(json);
        StringBuilder inlineQuery = new StringBuilder();
        if (json.toString().startsWith("[") && json.toString().endsWith("]")) {
            log.info("Building inline query for JSONArray.....");
            JSONArray array = new JSONArray(json.toString());
            try {
                Map<String, Object> map = new HashMap<>();
                map = mapper.readValue(array.getString(0).toString(), new TypeReference<Map<String, Object>>() {
                });
                StringBuilder table = new StringBuilder();
                StringBuilder values = new StringBuilder();
                table.append("table (");
                values.append("(VALUES (");
                for (Map.Entry<String, Object> row : map.entrySet()) {
                    table.append(row.getKey() + ",");
                }
                for (int i = 0; i < array.length(); i++) {
                    Map<String, Object> jsonMap = new HashMap<>();
                    jsonMap = mapper.readValue(array.getString(i).toString(), new TypeReference<Map<String, Object>>() {
                    });
                    values.append("(");
                    for (Map.Entry<String, Object> row : jsonMap.entrySet()) {
                        String value = row.getValue().toString();
                        System.out.println("Values with single quotes without formatting" + value);
                        if (value.contains("'")) {
                            String formatted = value.replace("'", "''");
                            System.out.println("Values with single quotes " + formatted);
                            values.append("'" + formatted + "'" + ",");
                        } else {
                            values.append("'" + row.getValue() + "'" + ",");
                        }
                    }
                    values.replace(values.length() - 1, values.length(), "),");
                }
                table.replace(table.length() - 1, table.length(), ")");
                log.info("tables: " + table.toString());

                values.replace(values.length() - 1, values.length(), ")");


                inlineQuery.append(values.toString())
                        .append(" AS ")
                        .append(table.toString());
            } catch (Exception e) {
                log.error("Exception while building inline query, Valid Data format: [{},{}]. Please verify: ", e);
            }


        } else {
            log.info("Building inline query for a JSON Object.....");
            try {
                Map<String, Object> map = new HashMap<>();
                map = mapper.readValue(json.toString(), new TypeReference<Map<String, Object>>() {
                });
                StringBuilder table = new StringBuilder();
                StringBuilder values = new StringBuilder();
                table.append("table (");
                values.append("(VALUES (");
                for (Map.Entry<String, Object> row : map.entrySet()) {
                    table.append(row.getKey() + ",");
                    values.append("'" + row.getValue() + "'" + ",");
                }
                table.replace(table.length() - 1, table.length(), ")");
                log.info("tables: " + table.toString());

                values.replace(values.length() - 1, values.length(), "))");
                log.info("values: " + values.toString());

                inlineQuery.append(values.toString())
                        .append(" AS ")
                        .append(table.toString());
            } catch (Exception e) {
                log.error("Exception while building inline query: ", e);
            }


        }

        return inlineQuery.toString();
    }

    public RequestInfo getRInfo(String authToken) {
        // TODO Auto-generated method stub
        RequestInfo ri = new RequestInfo();
        ri.setAction("action");
        ri.setAuthToken(authToken);
        /*ri.setTs(new Date());*/
        ri.setApiId("apiId");
        ri.setVer("version");
        ri.setDid("did");
        ri.setKey("key");
        ri.setMsgId("msgId");
//        ri.setRequesterId("requestId");
        return ri;
    }

    public long getCurrentTime() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeZone(TimeZone.getTimeZone(timezone));
        return calendar.getTimeInMillis();
    }

    private static ObjectMapper getMapperConfig() {
        ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(MapperFeature.ACCEPT_CASE_INSENSITIVE_PROPERTIES, true);
        mapper.setSerializationInclusion(Include.NON_NULL);
        return mapper;
    }

}


