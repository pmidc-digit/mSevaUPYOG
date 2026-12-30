package org.egov.swagger.model;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.ArrayList;
import java.util.List;
import javax.validation.constraints.*;

/**
 * ReportRequest
 */
@javax.annotation.Generated(value = "io.swagger.codegen.languages.SpringCodegen", date = "2017-06-30T13:11:27.519Z")

public class ReportRequest extends org.egov.domain.model.MetaDataRequest {
    @JsonProperty("searchParams")
    private List<SearchParam> searchParams = new ArrayList<SearchParam>();

    @JsonProperty("limit")
    private Integer limit;

    @JsonProperty("offset")
    private Integer offset;

    @JsonProperty("emailId")
    @JsonAlias({"email"})
    private String emailId;

    @JsonProperty("sendMail")
    @JsonAlias({"sendmail", "sendEmail", "sendemail"})
    private Boolean sendMail;

    @JsonProperty("isEmail")
    @JsonAlias({"isemail"})
    private Boolean isEmail;

    @JsonProperty("forceRefresh")
    private Boolean forceRefresh;

    public Boolean getIsEmail() {
        return isEmail;
    }

    public void setIsEmail(Boolean isEmail) {
        this.isEmail = isEmail;
    }

    public Boolean getForceRefresh() {
        return forceRefresh;
    }

    public void setForceRefresh(Boolean forceRefresh) {
        this.forceRefresh = forceRefresh;
    }

    public Boolean getSendMail() {
        return sendMail;
    }

    public void setSendMail(Boolean sendMail) {
        this.sendMail = sendMail;
    }

    public String getEmailId() {
        return emailId;
    }

    public void setEmailId(String emailId) {
        this.emailId = emailId;
    }

    public Integer getLimit() {
        return limit;
    }

    public void setLimit(Integer limit) {
        this.limit = limit;
    }

    public Integer getOffset() {
        return offset;
    }

    public void setOffset(Integer offset) {
        this.offset = offset;
    }

    public ReportRequest searchParams(List<SearchParam> searchParams) {
        this.searchParams = searchParams;
        return this;
    }

    public ReportRequest addSearchParamsItem(SearchParam searchParamsItem) {
        this.searchParams.add(searchParamsItem);
        return this;
    }

    /**
     * array of search parameters to use in report query
     *
     * @return searchParams
     **/

    public List<SearchParam> getSearchParams() {
        return searchParams;
    }

    public void setSearchParams(List<SearchParam> searchParams) {
        this.searchParams = searchParams;
    }


    @Override
    public boolean equals(java.lang.Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        ReportRequest reportRequest = (ReportRequest) o;
        return Objects.equals(this.searchParams, reportRequest.searchParams) &&
                super.equals(o);
    }

    @Override
    public int hashCode() {
        return Objects.hash(searchParams, super.hashCode());
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("class ReportRequest {\n");
        sb.append("    ").append(toIndentedString(super.toString())).append("\n");
        sb.append("    searchParams: ").append(toIndentedString(searchParams)).append("\n");
        sb.append("}");
        return sb.toString();
    }

    /**
     * Convert the given object to string with each line indented by 4 spaces
     * (except the first line).
     */
    private String toIndentedString(java.lang.Object o) {
        if (o == null) {
            return "null";
        }
        return o.toString().replace("\n", "\n    ");
    }
}

