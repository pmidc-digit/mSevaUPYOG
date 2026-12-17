package org.egov.rl.services.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.rl.services.config.RentLeaseConfiguration;
import org.egov.rl.services.models.AllotmentDetails;
import org.egov.rl.services.models.AllotmentRequest;
import org.egov.rl.services.models.AreaRequest;
import org.egov.rl.services.models.PropertyReportSearchRequest;
import org.egov.rl.services.models.PropertyRequest;
import org.egov.rl.services.models.PropertySearchCriteria;
import org.egov.rl.services.models.RLArea;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.RentPeriod;
import org.egov.rl.services.models.SearchProperty;
import org.egov.rl.services.producer.AllotmentProducer;
import org.egov.rl.services.repository.AreaRepository;
import org.egov.rl.services.repository.PropertyRepository;
import org.egov.rl.services.util.RentLeaseUtil;
import org.egov.rl.services.validator.AreaValidator;
import org.egov.rl.services.validator.PropertyValidator;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

class AreaAndPropertyServiceTest {

	private final ObjectMapper mapper = new ObjectMapper();

	private RequestInfo sampleRequestInfo() {
		return RequestInfo.builder()
				.userInfo(User.builder().uuid("user-uuid-1").build())
				.build();
	}

	private RentLeaseConfiguration defaultTestConfig() {
		return RentLeaseConfiguration.builder()
				.saveRLAreaTopic("save-rl-area")
				.updateRLAreaTopic("update-rl-area")
				.saveRLPropertyTopic("save-rl-property")
				.updateRLPropertyTopic("update-rl-property")
				.propertyIdSeqDigits(7)
				.propertyIdTenantCodes("pb.jaitu:JT")
				.maxSearchLimit(5000L)
				.build();
	}

	@Test
	void testCreateAreasInheritsRootTenantAndPushesToKafka() {
		AreaRepository areaRepository = mock(AreaRepository.class);
		AllotmentProducer producer = mock(AllotmentProducer.class);
		when(areaRepository.findExistingCodes(eq("pb.jaitu"), any())).thenReturn(Collections.emptySet());

		AreaValidator validator = new AreaValidator();
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		AreaService areaService = new AreaService();
		ReflectionTestUtils.setField(areaService, "areaValidator", validator);
		ReflectionTestUtils.setField(areaService, "areaRepository", areaRepository);
		ReflectionTestUtils.setField(areaService, "allotmentProducer", producer);
		ReflectionTestUtils.setField(areaService, "configs", defaultTestConfig());
		ReflectionTestUtils.setField(areaService, "util", new RentLeaseUtil());

		AreaRequest req = AreaRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.areas(Arrays.asList(
						RLArea.builder().code("JT_GOL_MARKET_RENT_COM").name("Jaitu - Gol Market").isActive(true).build()
				))
				.build();

		List<RLArea> saved = areaService.createAreas(req);

		assertEquals(1, saved.size());
		assertEquals("pb.jaitu", saved.get(0).getTenantId());
		assertNotNull(saved.get(0).getId());
		assertEquals("user-uuid-1", saved.get(0).getAuditDetails().getCreatedBy());
		verify(producer, times(1)).push("save-rl-area", req);
	}

	@Test
	void testCreatePropertyRejectsUnknownAreaCode() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		when(propertyRepository.findExistingPropertyIds(eq("pb.jaitu"), any())).thenReturn(Collections.emptySet());
		when(areaRepository.findActiveCodes(eq("pb.jaitu"), any())).thenReturn(Collections.emptySet());

		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.properties(Collections.singletonList(
						RLProperty.builder()
								.propertyId("PB-RL-JT20260000001")
								.propertyName("DCR No.1 - Mall Goudam Road")
								.areaCode("MISSING_AREA")
								.baseRent("491")
								.securityDeposit("0")
								.penaltyRate(new BigDecimal("25.0"))
								.build()
				))
				.build();

		assertThrows(CustomException.class, () -> validator.validateCreate(req));
	}

	@Test
	void testCreatePropertiesPushesToKafkaWithEnrichedRentPeriods() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		AllotmentProducer producer = mock(AllotmentProducer.class);
		when(propertyRepository.findExistingPropertyIds(eq("pb.jaitu"), any())).thenReturn(Collections.emptySet());
		Set<String> validAreas = new HashSet<>(Collections.singletonList("JT_MALL_GOUDAM_ROAD_RENT_COM"));
		when(areaRepository.findActiveCodes(eq("pb.jaitu"), any())).thenReturn(validAreas);

		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyService propertyService = new PropertyService();
		ReflectionTestUtils.setField(propertyService, "propertyValidator", validator);
		ReflectionTestUtils.setField(propertyService, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(propertyService, "allotmentProducer", producer);
		ReflectionTestUtils.setField(propertyService, "util", new RentLeaseUtil());
		ReflectionTestUtils.setField(propertyService, "configs", defaultTestConfig());

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.properties(Collections.singletonList(
						RLProperty.builder()
								.propertyId("PB-RL-JT20260000001")
								.propertyName("DCR No.1 - Mall Goudam Road")
								.areaCode("JT_MALL_GOUDAM_ROAD_RENT_COM")
								.baseRent("491")
								.securityDeposit("0")
								.rents(Collections.singletonList(
										RentPeriod.builder().fromPeriod("2025-04-01").rent(new BigDecimal("491")).build()))
								.build()
				))
				.build();

		List<RLProperty> saved = propertyService.createProperties(req);

		assertEquals(1, saved.size());
		assertEquals("pb.jaitu", saved.get(0).getTenantId());
		assertEquals("PB-RL-JT20260000001", saved.get(0).getPropertyId());
		assertNotNull(saved.get(0).getId());
		assertNotNull(saved.get(0).getGeoLocation());
		assertNotNull(saved.get(0).getRents().get(0).getId());
		assertEquals(saved.get(0).getId(), saved.get(0).getRents().get(0).getPropertyPkId());
		assertEquals("pb.jaitu", saved.get(0).getRents().get(0).getTenantId());
		verify(propertyRepository, never()).getNextPropertyIdSequenceValues(1);
		verify(producer, times(1)).push("save-rl-property", req);
	}

	@Test
	void testCreatePropertiesGeneratesPropertyIdFromSequenceWhenOmitted() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		AllotmentProducer producer = mock(AllotmentProducer.class);
		Set<String> validAreas = new HashSet<>(Collections.singletonList("JT_MALL_GOUDAM_ROAD_RENT_COM"));
		when(areaRepository.findActiveCodes(eq("pb.jaitu"), any())).thenReturn(validAreas);
		when(propertyRepository.getNextPropertyIdSequenceValues(2)).thenReturn(Arrays.asList(1L, 2L));

		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyService propertyService = new PropertyService();
		ReflectionTestUtils.setField(propertyService, "propertyValidator", validator);
		ReflectionTestUtils.setField(propertyService, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(propertyService, "allotmentProducer", producer);
		ReflectionTestUtils.setField(propertyService, "util", new RentLeaseUtil());
		ReflectionTestUtils.setField(propertyService, "configs", defaultTestConfig());

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.properties(Arrays.asList(
						RLProperty.builder()
								.propertyName("Shop 1")
								.areaCode("JT_MALL_GOUDAM_ROAD_RENT_COM")
								.baseRent("500")
								.build(),
						RLProperty.builder()
								.propertyName("Shop 2")
								.areaCode("JT_MALL_GOUDAM_ROAD_RENT_COM")
								.baseRent("600")
								.build()
				))
				.build();

		List<RLProperty> saved = propertyService.createProperties(req);

		assertEquals(2, saved.size());
		assertTrue(saved.get(0).getPropertyId().matches("^PB-RL-JT\\d{4}0000001$"));
		assertTrue(saved.get(1).getPropertyId().matches("^PB-RL-JT\\d{4}0000002$"));
		verify(propertyRepository, times(1)).getNextPropertyIdSequenceValues(2);
		verify(producer, times(1)).push("save-rl-property", req);
	}

	@Test
	void testCreatePropertyResolvesUlbCodeFromAreaCodeWhenNotConfigured() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		AllotmentProducer producer = mock(AllotmentProducer.class);
		Set<String> validAreas = new HashSet<>(Collections.singletonList("PT_MODEL_TOWN_RENT_COM"));
		when(areaRepository.findActiveCodes(eq("pb.patiala"), any())).thenReturn(validAreas);
		when(propertyRepository.findSamplePropertyIdForTenant("pb.patiala")).thenReturn(null);
		when(propertyRepository.getNextPropertyIdSequenceValues(1)).thenReturn(Collections.singletonList(42L));

		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyService propertyService = new PropertyService();
		ReflectionTestUtils.setField(propertyService, "propertyValidator", validator);
		ReflectionTestUtils.setField(propertyService, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(propertyService, "allotmentProducer", producer);
		ReflectionTestUtils.setField(propertyService, "util", new RentLeaseUtil());
		ReflectionTestUtils.setField(propertyService, "configs", RentLeaseConfiguration.builder()
				.saveRLPropertyTopic("save-rl-property")
				.propertyIdSeqDigits(6)
				.propertyIdTenantCodes("")
				.build());

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.patiala")
				.properties(Collections.singletonList(
						RLProperty.builder()
								.propertyName("Model Town Shop")
								.areaCode("PT_MODEL_TOWN_RENT_COM")
								.baseRent("1000")
								.build()
				))
				.build();

		List<RLProperty> saved = propertyService.createProperties(req);
		assertEquals(1, saved.size());
		assertTrue(saved.get(0).getPropertyId().matches("^PB-RL-PT\\d{4}000042$"));
		verify(producer, times(1)).push("save-rl-property", req);
	}

	@Test
	void testUpdatePropertyPreservesExistingRentsAndPushesToKafka() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		AllotmentProducer producer = mock(AllotmentProducer.class);

		when(propertyRepository.findPropertyPkIdsByPropertyId(eq("pb.jaitu"), any()))
				.thenReturn(Collections.singletonMap("PB-RL-JT20260000001", "pk-1"));
		when(areaRepository.findExistingCodes(eq("pb.jaitu"), any()))
				.thenReturn(new HashSet<>(Collections.singletonList("JT_MALL_GOUDAM_ROAD_RENT_COM")));
		when(propertyRepository.search(any())).thenReturn(Collections.singletonList(
				RLProperty.builder()
						.id("pk-1")
						.tenantId("pb.jaitu")
						.propertyId("PB-RL-JT20260000001")
						.rents(Collections.singletonList(
								RentPeriod.builder().fromPeriod("2024-04-01").rent(new BigDecimal("450")).build()))
						.build()));

		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyService propertyService = new PropertyService();
		ReflectionTestUtils.setField(propertyService, "propertyValidator", validator);
		ReflectionTestUtils.setField(propertyService, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(propertyService, "allotmentProducer", producer);
		ReflectionTestUtils.setField(propertyService, "util", new RentLeaseUtil());
		ReflectionTestUtils.setField(propertyService, "configs", defaultTestConfig());

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.properties(Collections.singletonList(
						RLProperty.builder()
								.propertyId("PB-RL-JT20260000001")
								.propertyName("DCR No.1 - Mall Goudam Road")
								.areaCode("JT_MALL_GOUDAM_ROAD_RENT_COM")
								.baseRent("520")
								.build()
				))
				.build();

		List<RLProperty> updated = propertyService.updateProperties(req);
		assertEquals(1, updated.size());
		assertEquals("pk-1", updated.get(0).getId());
		assertNotNull(updated.get(0).getRents());
		assertEquals(1, updated.get(0).getRents().size());
		assertEquals("pk-1", updated.get(0).getRents().get(0).getPropertyPkId());
		verify(producer, times(1)).push("update-rl-property", req);
	}

	@Test
	void testUpdatePropertyStillRequiresPropertyId() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		AreaRepository areaRepository = mock(AreaRepository.class);
		PropertyValidator validator = new PropertyValidator();
		ReflectionTestUtils.setField(validator, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(validator, "areaRepository", areaRepository);

		PropertyRequest req = PropertyRequest.builder()
				.requestInfo(sampleRequestInfo())
				.tenantId("pb.jaitu")
				.properties(Collections.singletonList(
						RLProperty.builder().propertyName("Shop without ID").build()
				))
				.build();

		assertThrows(CustomException.class, () -> validator.validateUpdate(req));
	}

	@Test
	void testBoundaryServiceTranslatesFilterAndEnrichesAllotmentFromDb() {
		PropertyRepository propertyRepository = mock(PropertyRepository.class);
		RentLeaseConfiguration config = RentLeaseConfiguration.builder().maxSearchLimit(5000L).build();

		BoundaryService boundaryService = new BoundaryService();
		ReflectionTestUtils.setField(boundaryService, "propertyRepository", propertyRepository);
		ReflectionTestUtils.setField(boundaryService, "configs", config);
		ReflectionTestUtils.setField(boundaryService, "mapper", mapper);

		RLProperty prop = RLProperty.builder()
				.id("pk-1")
				.tenantId("pb.jaitu")
				.propertyId("PB-RL-JT20260000001")
				.propertyName("DCR No.1 - Mall Goudam Road")
				.areaCode("JT_MALL_GOUDAM_ROAD_RENT_COM")
				.baseRent("491")
				.feesPeriodCycle("MONTHLY")
				.build();

		when(propertyRepository.search(any())).thenReturn(Collections.singletonList(prop));

		PropertyReportSearchRequest reportReq = PropertyReportSearchRequest.builder()
				.requestInfo(sampleRequestInfo())
				.searchProperty(SearchProperty.builder()
						.tenantId("pb.jaitu")
						.filter("$.[?(@.areaCode=='JT_MALL_GOUDAM_ROAD_RENT_COM' && @.allotmentType=='rent')]")
						.build())
				.build();

		List<RLProperty> reportResult = boundaryService.loadPropertyData(reportReq);
		assertEquals(1, reportResult.size());

		ArgumentCaptor<PropertySearchCriteria> criteriaCaptor = ArgumentCaptor.forClass(PropertySearchCriteria.class);
		verify(propertyRepository).search(criteriaCaptor.capture());
		assertEquals("pb.jaitu", criteriaCaptor.getValue().getTenantId());
		assertEquals("JT_MALL_GOUDAM_ROAD_RENT_COM", criteriaCaptor.getValue().getAreaCode());
		assertEquals("rent", criteriaCaptor.getValue().getAllotmentType());
		assertEquals(5000L, criteriaCaptor.getValue().getLimit());

		AllotmentDetails allotment = AllotmentDetails.builder()
				.tenantId("pb.jaitu")
				.propertyId("PB-RL-JT20260000001")
				.build();
		AllotmentRequest allotmentReq = AllotmentRequest.builder()
				.requestInfo(sampleRequestInfo())
				.allotment(Collections.singletonList(allotment))
				.build();

		boundaryService.validateAndLoadPropertyData(allotmentReq, new HashMap<>());
		assertNotNull(allotment.getAdditionalDetails());
		assertTrue(allotment.getAdditionalDetails().path("propertyDetails").isArray());
		assertEquals("491", allotment.getAdditionalDetails().path("propertyDetails").get(0).path("baseRent").asText());
	}

	@Test
	void testPropertyRequestDeserializesMdmsFormatWithBlankGeoLocation() throws Exception {
		String json = "{\n"
				+ "  \"tenantId\": \"pb.jaitu\",\n"
				+ "  \"RLProperty\": [\n"
				+ "    {\n"
				+ "      \"propertyId\": \"PB-RL-JT20260000001\",\n"
				+ "      \"propertyName\": \"DCR No.1 - Mall Goudam Road\",\n"
				+ "      \"geoLocation\": { \"latitude\": \"\", \"longitude\": \"\" },\n"
				+ "      \"baseRent\": \"491\",\n"
				+ "      \"securityDeposit\": 0\n"
				+ "    }\n"
				+ "  ]\n"
				+ "}";

		PropertyRequest parsed = mapper.readValue(json, PropertyRequest.class);
		assertEquals("pb.jaitu", parsed.getTenantId());
		assertEquals(1, parsed.getProperties().size());
		assertNull(parsed.getProperties().get(0).getGeoLocation().getLatitude());
		assertNull(parsed.getProperties().get(0).getGeoLocation().getLongitude());
		assertEquals("0", parsed.getProperties().get(0).getSecurityDeposit());
	}
}
