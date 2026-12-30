package org.egov.garbagecollection.util;

import org.egov.common.contract.request.PlainAccessRequest;
import org.egov.common.contract.request.RequestInfo;
import org.egov.garbagecollection.service.UserService;
import org.egov.garbagecollection.web.models.GarbageConnection;
import org.egov.garbagecollection.web.models.OwnerInfo;
import org.egov.garbagecollection.web.models.users.UserDetailResponse;
import org.egov.garbagecollection.web.models.users.UserSearchRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class UnmaskingUtil {

    private static List<String> plainRequestFieldsList;

    @Autowired
    private UserService userService;

    public void getOwnerDetailsUnmasked(GarbageConnection garbageConnection, RequestInfo requestInfo) {
        if (garbageConnection == null || garbageConnection.getConnectionHolders() == null
                || garbageConnection.getConnectionHolders().isEmpty() || requestInfo == null) {
            return;
        }
        PlainAccessRequest apiPlainAccessRequest = requestInfo.getPlainAccessRequest();

        List<String> plainRequestFieldsList = getAllFieldsPlainAccessList();
        PlainAccessRequest plainAccessRequest = PlainAccessRequest.builder()
                .plainRequestFields(plainRequestFieldsList)
                .build();
        try {
            requestInfo.setPlainAccessRequest(plainAccessRequest);

            UserSearchRequest userSearchRequest = userService.getBaseUserSearchRequest(garbageConnection.getTenantId(), requestInfo);

            Set<String> ownerIds = new HashSet<>();

            for (OwnerInfo ownerInfo : garbageConnection.getConnectionHolders()) {
                if (ownerInfo == null || ownerInfo.getUuid() == null) {
                    continue;
                }
                String currentOwnerId = ownerInfo.getUuid();

                ownerIds.clear();
                ownerIds.add(currentOwnerId);
                userSearchRequest.setUuid(ownerIds);
                plainAccessRequest.setRecordId(currentOwnerId);

                UserDetailResponse userDetailResponse = userService.getUser(userSearchRequest);

                if (userDetailResponse != null && !ObjectUtils.isEmpty(userDetailResponse.getUser())) {
                    OwnerInfo unmaskedUser = userDetailResponse.getUser().get(0);
                    updateMaskedOwnerInfoWithUnmaskedFields(ownerInfo, unmaskedUser);
                }
            }
        } finally {
            requestInfo.setPlainAccessRequest(apiPlainAccessRequest);
        }
    }

    private void updateMaskedOwnerInfoWithUnmaskedFields(OwnerInfo ownerInfo, OwnerInfo unmaskedUser) {
        if (ownerInfo == null || unmaskedUser == null) {
            return;
        }
        if (!StringUtils.isEmpty(ownerInfo.getFatherOrHusbandName()) && ownerInfo.getFatherOrHusbandName().contains("*")) {
            ownerInfo.setFatherOrHusbandName(unmaskedUser.getFatherOrHusbandName());
        }
        if (!StringUtils.isEmpty(ownerInfo.getMobileNumber()) && ownerInfo.getMobileNumber().contains("*")) {
            ownerInfo.setMobileNumber(unmaskedUser.getMobileNumber());
        }
        if (!StringUtils.isEmpty(ownerInfo.getCorrespondenceAddress()) && ownerInfo.getCorrespondenceAddress().contains("*")) {
            ownerInfo.setCorrespondenceAddress(unmaskedUser.getCorrespondenceAddress());
        }
        if (!StringUtils.isEmpty(ownerInfo.getUserName()) && ownerInfo.getUserName().contains("*")) {
            ownerInfo.setUserName(unmaskedUser.getUserName());
        }
        if (!StringUtils.isEmpty(ownerInfo.getName()) && ownerInfo.getName().contains("*")) {
            ownerInfo.setName(unmaskedUser.getName());
        }
        if (!StringUtils.isEmpty(ownerInfo.getGender()) && ownerInfo.getGender().contains("*")) {
            ownerInfo.setGender(unmaskedUser.getGender());
        }
    }

    public static List<String> getAllFieldsPlainAccessList() {

        if (plainRequestFieldsList == null) {

            plainRequestFieldsList = new ArrayList<>();
            plainRequestFieldsList.add("mobileNumber");
            plainRequestFieldsList.add("guardian");
            plainRequestFieldsList.add("fatherOrHusbandName");
            plainRequestFieldsList.add("correspondenceAddress");
            plainRequestFieldsList.add("userName");
            plainRequestFieldsList.add("name");
            plainRequestFieldsList.add("gender");
        }
        return plainRequestFieldsList;
    }

    /**
     * Method returns true then owner info is modified for update,
     * it should be unmasked for unchanged field updates
     *
     * @param ownerInfo
     * @return Boolean
     */
    private Boolean shouldOwnerBeUnmaksed(OwnerInfo ownerInfo) {
        if (ownerInfo == null) {
            return false;
        }
        return !((ownerInfo.getFatherOrHusbandName() != null && ownerInfo.getFatherOrHusbandName().contains("*"))
                && (ownerInfo.getMobileNumber() != null && ownerInfo.getMobileNumber().contains("*"))
                && (ownerInfo.getCorrespondenceAddress() != null && ownerInfo.getCorrespondenceAddress().contains("*"))
                && (ownerInfo.getUserName() != null && ownerInfo.getUserName().contains("*"))
                && (ownerInfo.getName() != null && ownerInfo.getName().contains("*"))
                && (ownerInfo.getGender() != null && ownerInfo.getGender().contains("*")));
    }


    /**
     * Method returns unmasked PlumberInfo,
     * it should be unmasked for unchanged field updates
     *
     * @param plumberInfos
     * @param unmaskedPlumberInfos
     */
//    public boolean getUnmaskedPlumberInfo(List<PlumberInfo> plumberInfos, List<PlumberInfo> unmaskedPlumberInfos) {
//        Map<String, PlumberInfo> unmaskedPlumberInfoMap;
//        boolean isPlumberSwapped = false;
//        if (!ObjectUtils.isEmpty(unmaskedPlumberInfos)) {
//            unmaskedPlumberInfoMap = unmaskedPlumberInfos.stream().collect(Collectors.toMap(PlumberInfo::getId, Function.identity()));
//            if (!ObjectUtils.isEmpty(plumberInfos)) {
//                for (PlumberInfo plumberInfo : plumberInfos) {
//                    if (!StringUtils.isEmpty(plumberInfo.getMobileNumber()) && plumberInfo.getMobileNumber().contains("*")) {
//                        if (!StringUtils.isEmpty(unmaskedPlumberInfoMap.get(plumberInfo.getId()))) {
//                            plumberInfo.setMobileNumber(unmaskedPlumberInfoMap.get(plumberInfo.getId()).getMobileNumber());
//                            isPlumberSwapped = true;
//                        }
//                    }
//                }
//            }
//        }
//        return isPlumberSwapped;
//    }

}
