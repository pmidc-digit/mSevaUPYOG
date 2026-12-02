package org.egov.rl.services.service;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.*;
import java.util.stream.Collectors;

import org.egov.rl.services.models.Address;
import org.egov.rl.services.models.AllotmentCriteria;
import org.egov.rl.services.models.AllotmentDetails;
import org.egov.rl.services.models.OwnerInfo;
import org.egov.rl.services.models.PropertyReport;
import org.egov.rl.services.models.PropertyReportSearchRequest;
import org.egov.rl.services.models.RLProperty;
import org.egov.rl.services.models.enums.Status;
import org.egov.rl.services.models.user.User;
import org.egov.rl.services.repository.AllotmentRepository;
import org.egov.rl.services.util.RLConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class SearchPropertyService {


	@Autowired
	private AllotmentRepository allotmentRepository;

	@Autowired
	RestTemplate restTemplate;

	@Autowired
	BoundaryService boundaryService;
	
	@Autowired
	AllotmentService allotmentService;
	
	@Autowired
	UserService userService;


	public Object propertyListSearch(PropertyReportSearchRequest propertyReportSearchRequest) {


		AllotmentCriteria allotmentCriteria = new AllotmentCriteria();
		allotmentCriteria.setFromDate(propertyReportSearchRequest.getSearchProperty().getFromDate());
		allotmentCriteria.setToDate(propertyReportSearchRequest.getSearchProperty().getToDate());
//		allotmentCriteria.setFromDate(1764547200000l);
//		allotmentCriteria.setToDate(1825094400000l);
        allotmentCriteria.setTenantId(propertyReportSearchRequest.getSearchProperty().getTenantId());
        Object appNo = propertyReportSearchRequest.getSearchProperty().getApplicationNumber();
        if(appNo != null) {
            if (appNo != null) {
                if (allotmentCriteria.getApplicationNumbers() == null) {
                    allotmentCriteria.setApplicationNumbers(new HashSet<>());
                }
                allotmentCriteria.getApplicationNumbers().add(appNo.toString());
            }
        }
        else {
            String allotmentIds = propertyReportSearchRequest.getSearchProperty().getAllotmentId();
            Set<String> allotmentId = new HashSet<>();
            allotmentId.add(allotmentIds);

            allotmentCriteria.setAllotmentIds((allotmentIds == null) ? null : allotmentId);
            Set<Status> status = new HashSet<>();
            status.add(Status.PENDING_FOR_PAYMENT);
            status.add(Status.APPROVED);
            status.add(Status.REQUEST_FOR_DISCONNECTION);
            allotmentCriteria.setStatus(status);
            allotmentCriteria.setIsExpaireFlag(false);
//		allotmentCriteria.setCurrentDate(RLConstants.CURRENT_DATE);
        }
		List<AllotmentDetails> runningApplication = allotmentRepository.getAllotmentSearch(allotmentCriteria)
				.stream().map(d->{
			AllotmentDetails al1=d;
			al1.setOwnerInfo(userList(d, propertyReportSearchRequest.getSearchProperty().getTenantId()));
			return al1;
		}).filter(d -> d.getPropertyId() != null)
				    .collect(Collectors.collectingAndThen(
				        Collectors.toCollection(() ->
				            new TreeSet<>(Comparator.comparing(AllotmentDetails::getPropertyId))
				        ),
				        ArrayList::new
				    ));

//				.collect(Collectors.groupingBy(AllotmentDetails::PropertyId(),Collectors.counting());

		
		System.out.println("--runningApplication--"+runningApplication.size());
		
		List<String> runingPropertyIdList = runningApplication.stream().map(d -> d.getPropertyId()).distinct()
				.collect(Collectors.toList());
		List<RLProperty> propertyList = boundaryService.loadPropertyData(propertyReportSearchRequest);
        String searchType = propertyReportSearchRequest.getSearchProperty().getSearchType();
        Object propertyLists;
//        if(!appNo.isEmpty() && appNo != null){
//
//        }
         if ("2".equals(searchType)) {
             if (appNo != null) {
                 propertyLists = propertyList.stream()
                         .filter(prop -> runningApplication.stream()
                                 .anyMatch(al ->
                                         appNo.toString().equals(al.getApplicationNumber())
                                                 && al.getPropertyId().equals(prop.getPropertyId())))
                         .collect(Collectors.toList());
             } else {
                 propertyLists = propertyList;
             }
        }
        else if ("1".equals(searchType)) {
            // Return vacant properties
            propertyLists = propertyList.stream()
                    .filter(prop -> runingPropertyIdList.stream().noneMatch(id -> id.equals(prop.getPropertyId())))
                    .collect(Collectors.toList());
        }
        else {
            propertyLists = propertyList.stream()
                    .filter(prop -> runingPropertyIdList.stream().anyMatch(id -> id.equals(prop.getPropertyId())))
                    .map(d -> {
					AllotmentDetails al = runningApplication.stream().filter(d2 -> d2.getPropertyId().equals(d.getPropertyId())).collect(Collectors.toList()).get(0);
					LocalDate endDate = new Date(al.getEndDate()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
					LocalDate currentDate = LocalDate.now();
					// Calculate difference
					Period period = Period.between(endDate, currentDate);
					String months = String.valueOf(period.getMonths()).replace("-", "");
					String days = String.valueOf(period.getDays()).replace("-", "");
                    String afterProperty="after "+months+" month "+days+" day"+(Long.valueOf(days)>1?"s":"")+" expaire".replaceAll("-", "");
                   return PropertyReport.builder().exapire(afterProperty).allocatedTo(al.getOwnerInfo()).property(d).build();
				}).collect(Collectors.toList());
        }
		return propertyLists;
	}
	
	private List<OwnerInfo> userList(AllotmentDetails allotmentDetails,String tenantIds){
		List<OwnerInfo> ownerList=allotmentDetails.getOwnerInfo().stream().map(u->{
			String[] tenantId=tenantIds.split("\\.");
			User userDetails=userService.searchByUuid(u.getUserUuid(),tenantId.length>1?tenantId[0]:tenantIds).getUser().get(0);
			String names=userDetails.getName();
			u.setName(names);
			Address permemantAddress=Address.builder()
					.addressLine1(userDetails.getPermanentAddress())
					.city(userDetails.getPermanentCity())
					.pincode(userDetails.getPermanentPincode())
					.build();
			u.setPermanentAddress(permemantAddress);
			Address crosAddress=Address.builder()
					.addressLine1(userDetails.getCorrespondenceAddress())
					.city(userDetails.getCorrespondenceCity())
					.pincode(userDetails.getCorrespondencePincode())
					.build();
			u.setCorrespondenceAddress(crosAddress);
			u.setMobileNo(userDetails.getMobileNumber());
			u.setEmailId(userDetails.getEmailId());
			u.setDob(userDetails.getDob());
			u.setActive(userDetails.getActive());
			return u;
		}).collect(Collectors.toList());
		
		return ownerList;
	}


}
