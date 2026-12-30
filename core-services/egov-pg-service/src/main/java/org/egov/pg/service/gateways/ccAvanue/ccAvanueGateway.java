package org.egov.pg.service.gateways.ccAvanue;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonObject;

import lombok.extern.slf4j.Slf4j;

import org.egov.pg.constants.PgConstants;
import org.egov.pg.constants.TransactionAdditionalFields;
import org.egov.pg.models.Transaction;
import org.egov.pg.repository.TransactionRepository;
import org.egov.pg.service.Gateway;
import org.egov.pg.service.SplitPayoutGateway;
import org.egov.pg.utils.Utils;
import org.egov.pg.web.models.SplitAllocation;
import org.egov.tracer.model.CustomException;
import org.egov.tracer.model.ServiceCallException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.postgresql.jdbc.PgArray;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import java.util.Date;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.net.URISyntaxException;
import java.util.UUID;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;

import static java.util.Objects.isNull;
import java.util.LinkedHashMap;

import javax.net.ssl.HttpsURLConnection;
import org.egov.pg.repository.ServiceCallRepository;
import org.egov.pg.service.gateways.ccAvanue.AesUtil;
import org.egov.pg.service.gateways.ccAvanue.ccAvanueresponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.net.URLConnection;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;

@Service
@Slf4j
public class ccAvanueGateway implements Gateway, SplitPayoutGateway {

    private final String GATEWAY_NAME = "CCAVANUE";
    private final String MERCHANT_KEY_ID;
    private final String MERCHANT_WORKING_KEY;
    private final String MERCHANT_ACCESS_CODE ;
    private final String MERCHANT_URL_PAY;
    private final String MERCHANT_URL_STATUS;
    private final String MERCHANT_PATH_PAY;
    private final String MERCHANT_PATH_STATUS ;
    private final boolean ACTIVE;
    private final String MERCHANT_URL_SPLIT;

    private RestTemplate restTemplate;
    private ObjectMapper objectMapper;
    private TransactionRepository repository;

    @Autowired
    public ccAvanueGateway(RestTemplate restTemplate, Environment environment, ObjectMapper objectMapper, TransactionRepository repository) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.repository = repository;
        this.ACTIVE = Boolean.valueOf(environment.getRequiredProperty("ccavanue.active"));
        this.MERCHANT_WORKING_KEY = environment.getRequiredProperty("ccavanue.merchant.workingkey");
        this.MERCHANT_KEY_ID = environment.getRequiredProperty("ccavanue.merchant.id");
        this.MERCHANT_ACCESS_CODE = environment.getRequiredProperty("ccavanue.merchant.accesscode");
        this.MERCHANT_URL_PAY = environment.getRequiredProperty("ccavanue.url");
        this.MERCHANT_URL_STATUS = environment.getRequiredProperty("ccavanue.url.status");
        this.MERCHANT_PATH_PAY = environment.getRequiredProperty("ccavanue.path.pay");
        this.MERCHANT_PATH_STATUS = environment.getRequiredProperty("ccavanue.path.status");
        this.MERCHANT_URL_SPLIT = environment.getRequiredProperty("ccavanue.url.split");
    }
    class KeyValuePair {
        private String key;
        private String value;

        public KeyValuePair(String key, String value) {
            this.key = key;
            this.value = value;
        }

        public String getKey() {
            return key;
        }

        public String getValue() {
            return value;
        }
    }
	
    @Override
    public URI generateRedirectURI(Transaction transaction) {
 String tid = generateTID();
         System.out.println("Transaction ID: " + tid);
         
         try {
             Thread.sleep(10000); 
         } catch (InterruptedException e) {
             e.printStackTrace();
         }
         
      
         boolean isValid = isTIDValid(tid);
         System.out.println("Is TID valid? " + isValid);
    	 String hashSequence = "merchant_id|order_id|currency|amount|redirect_url|cancel_url|language||||||||||";
        hashSequence = hashSequence.replace("merchant_id", MERCHANT_ACCESS_CODE);
        hashSequence = hashSequence.replace("order_id", transaction.getTxnId());
        hashSequence = hashSequence.replace("currency", transaction.getTxnId());
        hashSequence = hashSequence.replace("amount", Utils.formatAmtAsRupee(transaction.getTxnAmount()));
        hashSequence = hashSequence.replace("redirect_url", "");
        hashSequence = hashSequence.replace("cancel_url", transaction.getUser().getName());
        hashSequence = hashSequence.replace("language", Objects.toString(transaction.getUser().getEmailId(), ""));

        String hash = hashCal(hashSequence);

        transaction.setGateway("CCAVANUE");

        List<KeyValuePair> pairList = new ArrayList<>();
        String ccaRequest="";
        // Adding elements to the list
	pairList.add(new KeyValuePair("tid", tid));   
        pairList.add(new KeyValuePair("merchant_id", MERCHANT_KEY_ID));
        pairList.add(new KeyValuePair("order_id",transaction.getTxnId()));
        pairList.add(new KeyValuePair("currency", "INR"));
        pairList.add(new KeyValuePair("amount",Utils.formatAmtAsRupee(transaction.getTxnAmount())));
        pairList.add(new KeyValuePair("redirect_url",  transaction.getCallbackUrl()));
        pairList.add(new KeyValuePair("cancel_url",  transaction.getCallbackUrl()));
        pairList.add(new KeyValuePair("language", "EN"));
        pairList.add(new KeyValuePair("integration_type","iframe_normal"));

        pairList.add(new KeyValuePair("billing_name", transaction.getUser().getName()));
        pairList.add(new KeyValuePair("billing_address",transaction.getUser().getTenantId()));
        pairList.add(new KeyValuePair("billing_city",transaction.getUser().getTenantId()));
        pairList.add(new KeyValuePair("billing_state","Punjab"));
        pairList.add(new KeyValuePair("billing_zip", ""));
        pairList.add(new KeyValuePair("billing_country", "INDIA"));
        pairList.add(new KeyValuePair("billing_tel",transaction.getUser().getMobileNumber()));
        pairList.add(new KeyValuePair("billing_email", transaction.getUser().getEmailId()));
        
        pairList.add(new KeyValuePair("delivery_name", transaction.getUser().getName()));
        pairList.add(new KeyValuePair("delivery_address",transaction.getUser().getTenantId()));
        pairList.add(new KeyValuePair("delivery_city",transaction.getUser().getTenantId()));
        pairList.add(new KeyValuePair("delivery_state","Punjab"));
        pairList.add(new KeyValuePair("delivery_zip",  ""));
        pairList.add(new KeyValuePair("delivery_country",  "India"));
        pairList.add(new KeyValuePair("delivery_tel", transaction.getUser().getMobileNumber()));
        pairList.add(new KeyValuePair("merchant_param1", transaction.getUser().getEmailId()));
        
        
        pairList.add(new KeyValuePair("promo_code", ""));
        pairList.add(new KeyValuePair("customer_identifier", transaction.getConsumerCode()));

//        Object account = transaction.getAdditionalFields().values().iterator().next();
//
//        if (account != null) {
//            pairList.add(new KeyValuePair(
//                    "sub_account_id",
//                    account.toString()
//            ));
//        }
        
        int andValue= 0;
        for (KeyValuePair pair : pairList) {   	 
        	 ccaRequest = ccaRequest + pair.getKey() + "=" + pair.getValue();
        	 if(andValue<(pairList.size()-1)) {
        		ccaRequest = ccaRequest + "&";
        	 }       
        	  andValue++;
        	  log.info("Key: " + pair.getKey() + ", Value: " + pair.getValue());
        }
        AesUtil aesUtil=new AesUtil(MERCHANT_WORKING_KEY);
   	 		String encRequest = aesUtil.encrypt(ccaRequest);
			MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
			params.add("command", "initiateTransaction");
			params.add("encRequest", encRequest);
			params.add("access_code", MERCHANT_ACCESS_CODE);
        UriComponents uriComponents = UriComponentsBuilder.newInstance().scheme("https").host(MERCHANT_URL_PAY).path
                (MERCHANT_PATH_PAY).build();

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(params, headers);
          
            String finalurl=uriComponents.toString()+"command=initiateTransaction&encRequest="+encRequest+"&access_code="+MERCHANT_ACCESS_CODE;
            URI redirectUri=null;
			try {
				redirectUri = new URI(finalurl);
			} catch (URISyntaxException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
            if(isNull(redirectUri))
                throw new CustomException("CCAVANUE_REDIRECT_URI_GEN_FAILED", "Failed to generate redirect URI");
            else
                return redirectUri;


        } catch (RestClientException e){
            log.error("Unable to retrieve redirect URI from gateway", e);
            throw new ServiceCallException( "Redirect URI generation failed, invalid response received from gateway");
        }
    }
   private String generateTID() {
    	  // Generate a unique UUID as a transaction ID
        //String tid = UUID.randomUUID().toString();
        // Get the current timestamp
        long currentTimeMillis = System.currentTimeMillis();
        // Add 24 hours to the current time
        long expirationTimeMillis = currentTimeMillis + (24 * 60 * 60 * 1000);
        // Include expiration time in the TID
       // tid += "|" + expirationTimeMillis;
	String tid = String.valueOf(expirationTimeMillis);
        return tid;
	}
    public static boolean isTIDValid(String tid) {
        // Split the TID to extract expiration time
        String[] parts = tid.split("\\|");
        if (parts.length != 2) {
            return false; // Invalid format
        }
        // Extract expiration time
        long expirationTimeMillis = Long.parseLong(parts[1]);
        // Get the current time
        long currentTimeMillis = System.currentTimeMillis();
        // Check if the current time is within the validity period
        return currentTimeMillis <= expirationTimeMillis;
    }

    
    @Override
    public Transaction fetchStatus(Transaction currentStatus, Map<String, String> params) {
       		 Transaction txn =null;     
             String vResponse="";
             JSONObject jsonResponse= null;
             String encResp = params.get("encResp");
             log.info("encResp: {}",encResp);
	         AesUtil aesUtilenc=new AesUtil(MERCHANT_WORKING_KEY);

	         String txnId = currentStatus.getTxnId();
             log.info("Transaction id in request: {}",txnId);
	         String[] parts = txnId.split("-"); // Split the transaction ID by "-"
	         String datePart = parts[2] + "_" + parts[3] + "_" + parts[4];
             log.info("datePart: {}",datePart);
	         // Convert to DD-MM-YYYY format
	         String[] dateComponents = datePart.split("_"); 
	         String formattedDate = dateComponents[2] + "-" + dateComponents[1] + "-" + dateComponents[0];
	         String encRequest = aesUtilenc.encrypt("{'order_no': '" + txnId + "'}");
             log.info("encRequest: {}",encRequest);
	         StringBuffer wsDataBuff = new StringBuffer();
	         wsDataBuff.append("enc_request=" + encRequest +
	                           "&access_code=" + MERCHANT_ACCESS_CODE +
	                           "&command=" + PgConstants.CCAVENUE_PCOMMAND +
	                           "&response_type=" + PgConstants.CCAVENUE_TYPE +
	                           "&request_type=" + PgConstants.CCAVENUE_TYPE +
	                           "&version=" + PgConstants.CCAVENUE_VERSION +
	                           "&from_date=" + formattedDate);
  	     try {
             if (encResp != null && !encResp.trim().isEmpty()) {
                 log.info("encResp Before decryption: {}",encResp);
                 String decryptedResponse = aesUtilenc.decrypt(encResp);
                 jsonResponse = convertEncRespToOrderStatus(decryptedResponse);
                 log.info("decryptedResponse: {}",decryptedResponse);
             }
             else {
                 log.info("Merchant Fetch Status URL: {}", MERCHANT_URL_STATUS);
                 log.info("Request Body: {}", wsDataBuff.toString());
                 vResponse = processUrlConnectionReq(wsDataBuff.toString(), MERCHANT_URL_STATUS);
                 log.info("Enc response From Merchant: {}", vResponse.toString());
                 String[] keyValuePairs = vResponse.toString().split("&");
                 log.info("vResponse: {}",vResponse);
                 String resp = keyValuePairs[1];
                 log.info("resp: {}", resp);
                 String decResp = aesUtilenc.decrypt(resp.substring(13, resp.length()));
                 log.info("decResp: {}",decResp);
                 jsonResponse = new JSONObject(decResp);
             }

	       		 txn =  transformRawResponseNew(jsonResponse,currentStatus); 
	         	 return txn; 
  	     
		} catch (Exception e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
	    
		return txn;
    }
 
 public Transaction fetchStatusByReferenceNo(Transaction currentStatus, Map<String, String> params) {
	 Transaction txn =null;
      String ccaRequest="";         
   //   String orderId= currentStatus.getTxnId();
      String encResp = params.get("encResp");
      AesUtil aesUtilenc=new AesUtil(MERCHANT_WORKING_KEY);
      String decRespp = aesUtilenc.decrypt(encResp);
		  log.info(decRespp);
		  String[] keyValuePairs2 = decRespp.split(",");
		  String referenceno = keyValuePairs2[0];
		  log.info("Reference no is"+referenceno);
		  referenceno = referenceno.substring(17, (referenceno.length())-1);
		  log.info("correct Reference no is"+referenceno);
	      ccaRequest =  "{'reference_no': '"+referenceno+"'}";    

	      String pCommand="orderStatusTracker";
	      String pRequestType="JSON";
	      String pResponseType="JSON";
	      String pVersion="1.2";
	      String vResponse="";


	String encRequest = aesUtilenc.encrypt(ccaRequest);
	System.out.println("ENC REq "+encRequest);  
	StringBuffer wsDataBuff=new StringBuffer();
	wsDataBuff.append("enc_request="+encRequest+"&access_code="+MERCHANT_ACCESS_CODE+"&command="+pCommand+"&response_type="+pResponseType+"&request_type="+pRequestType+"&version="+pVersion);

 try {
            log.info("ENC WS Data Buff "+wsDataBuff.toString());
            log.info("Merchant URL "+MERCHANT_URL_STATUS);
	  vResponse = processUrlConnectionReq(wsDataBuff.toString(), MERCHANT_URL_STATUS);
     	log.info("Response: "+vResponse);
	      String[] keyValuePairs = vResponse.toString().split("&");
  		 //String[] keyValuePairs = response.toString().split("&");
     	  String resp = keyValuePairs[1];
    	   String status = keyValuePairs[0];
   	        log.info("Complete response: "+resp);
	        String resp1= resp.substring(13, resp.length());
      	        log.info("Response to decrypt: "+resp1);
     		 String decResp = aesUtilenc.decrypt(resp.substring(13, resp.length()));
     		 String[] keyValuePairs1 = decResp.split(",");
     		// List<String> keyValueList = Arrays.asList(keyValuePairs1);
     		 System.out.println(keyValuePairs1[1]);
     		 //txn =  transformRawResponseNew(keyValuePairs1, currentStatus,status); 
     		 return txn; 
} catch (Exception e) {
	// TODO Auto-generated catch block
	e.printStackTrace();
}
return txn;
}
 
 
 private String getRefNo(String encResp) {
	    AesUtil aesUtilenc=new AesUtil(MERCHANT_WORKING_KEY);
        String decRespp = aesUtilenc.decrypt(encResp);
		log.info(decRespp);
		String[] keyValuePairs2 = decRespp.split(",");
		String referenceno = keyValuePairs2[0];
		log.info("Reference no is"+referenceno);
		referenceno = referenceno.substring(17, (referenceno.length())-1);
		return referenceno;
}

public static String processUrlConnectionReq(String pBankData,String pBankUrl) throws Exception{
		URL	vUrl = null;
		URLConnection vHttpUrlConnection = null;
		DataOutputStream vPrintout = null;
		DataInputStream	vInput = null;
		StringBuffer vStringBuffer=null;
		vUrl = new URL(pBankUrl);

		if(vUrl.openConnection() instanceof HttpsURLConnection)
		{
			vHttpUrlConnection = (HttpsURLConnection)vUrl.openConnection();
		} 
		else
		{
			vHttpUrlConnection = (URLConnection)vUrl.openConnection();
		}
		vHttpUrlConnection.setDoInput(true);
		vHttpUrlConnection.setDoOutput(true);
		vHttpUrlConnection.setUseCaches(false);
		vHttpUrlConnection.connect();
		vPrintout = new DataOutputStream (vHttpUrlConnection.getOutputStream());
		vPrintout.writeBytes(pBankData);
		vPrintout.flush();
		vPrintout.close();
		try {
			BufferedReader bufferedreader = new BufferedReader(new InputStreamReader(vHttpUrlConnection.getInputStream()));
			vStringBuffer = new StringBuffer();
			String vRespData;
			while((vRespData = bufferedreader.readLine()) != null) 
				if(vRespData.length() != 0)
					vStringBuffer.append(vRespData.trim());
			bufferedreader.close();
			bufferedreader = null;
		}finally {  
			if (vInput != null)
				vInput.close(); 
			if (vHttpUrlConnection != null)  
				vHttpUrlConnection = null;  
		}  
		return vStringBuffer.toString();
	}
	
    
	

    @Override
    public boolean isActive() {
        return ACTIVE;
    }


    @Override
    public String gatewayName() {
        return GATEWAY_NAME;
    }

    @Override
    public String transactionIdKeyInResponse() {
        return "txnid";
    }


    private Transaction transformRawResponseNew(JSONObject response, Transaction currentStatus) {
        Transaction.TxnStatusEnum status;

        JSONArray orderStatusList = response.optJSONArray("order_Status_List");
        JSONObject lastSuccessfulOrder = null;
        log.info("Decrypted Response From Merchant: {}",response.toString());
        // Check if any order status is "Shipped" or "Successful"
        if (orderStatusList != null) {
            for (int i = 0; i < orderStatusList.length(); i++) {
                JSONObject order = orderStatusList.optJSONObject(i);
                if (order != null) {
                    String orderStatus = order.optString("order_status");
                    if ("Successful".equalsIgnoreCase(orderStatus) || 
                        "Success".equalsIgnoreCase(orderStatus) || 
                        "Shipped".equalsIgnoreCase(orderStatus)) {
                        lastSuccessfulOrder = order; 
                    }
                }
            }
        }

        if (lastSuccessfulOrder != null) {
            status = Transaction.TxnStatusEnum.SUCCESS;
            return Transaction.builder()
                    .txnId(lastSuccessfulOrder.optString("order_no")) 
                    .txnAmount(lastSuccessfulOrder.optString("order_amt"))
                    .txnStatus(status)
                    .gatewayTxnId(lastSuccessfulOrder.optString("reference_no"))
                    .gatewayPaymentMode(lastSuccessfulOrder.optString("order_card_name"))
                    .gatewayStatusCode(lastSuccessfulOrder.optString("status"))
                    .gatewayStatusMsg(response.toString())
                    .responseJson(response)
                    .build();
        } else {
            return Transaction.builder()
                    .txnId(currentStatus.getTxnId())
                    .txnAmount(currentStatus.getTxnAmount())
                    .txnStatus(Transaction.TxnStatusEnum.FAILURE)
                    .gatewayTxnId(currentStatus.getGatewayTxnId())
                    .gatewayPaymentMode(currentStatus.getGatewayPaymentMode()) 
                    .gatewayStatusCode(currentStatus.getGatewayStatusCode()) 
                    .gatewayStatusMsg(response.toString()) 
                    .responseJson(response) 
                    .build();
        }
    }
    private Transaction transformRawResponse(ccAvanueresponse resp, Transaction currentStatus) {

        Transaction.TxnStatusEnum status;

        String gatewayStatus = resp.getStatus();

        if (gatewayStatus.equalsIgnoreCase("success")) {
            status = Transaction.TxnStatusEnum.SUCCESS;
            return Transaction.builder()
                    .txnId(currentStatus.getTxnId())
                    .txnAmount(resp.getTransaction_amount())
                    .txnStatus(status)
                    .gatewayTxnId(resp.getMihpayid())
                    .gatewayPaymentMode(resp.getMode())
                    .gatewayStatusCode(resp.getUnmappedstatus())
                    .gatewayStatusMsg(resp.getStatus())
                    .responseJson(resp)
                    .build();
        } else {
            status = Transaction.TxnStatusEnum.FAILURE;
            return Transaction.builder()
                    .txnId(currentStatus.getTxnId())
                    .txnAmount(resp.getTransaction_amount())
                    .txnStatus(status)
                    .gatewayTxnId(resp.getMihpayid())
                    .gatewayStatusCode(resp.getError_code())
                    .gatewayStatusMsg(resp.getError_Message())
                    .responseJson(resp)
                    .build();
        }

    }

    private Transaction fetchStatusFromGateway(Transaction currentStatus) {

        String txnRef = currentStatus.getTxnId();
        String hash = hashCal(MERCHANT_WORKING_KEY + "|"
                + "verify_payment" + "|"
                + txnRef + "|"
                + MERCHANT_ACCESS_CODE);


        MultiValueMap<String, String> queryParams = new LinkedMultiValueMap<>();
        queryParams.add("form", "2");

        UriComponents uriComponents = UriComponentsBuilder.newInstance().scheme("https").host(MERCHANT_URL_STATUS).path
                (MERCHANT_PATH_STATUS).queryParams(queryParams).build();

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
            params.add("key", MERCHANT_WORKING_KEY);
            params.add("command", "verify_payment");
            params.add("hash", hash);
            params.add("var1", txnRef);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(params, headers);

            ResponseEntity<String> response = restTemplate.postForEntity(uriComponents.toUriString(), entity, String.class);

            log.info(response.getBody());

            JsonNode CCAVANUERawResponse = objectMapper.readTree(response.getBody());
            JsonNode status = CCAVANUERawResponse.path("transaction_details").path(txnRef);

            if(status.isNull())
                throw new CustomException("FAILED_TO_FETCH_STATUS_FROM_GATEWAY",
                        "Unable to fetch status from payment gateway for txnid: "+ currentStatus.getTxnId());
            ccAvanueresponse CCAVANUERawResponses = objectMapper.treeToValue(status, ccAvanueresponse.class);

            return transformRawResponse(CCAVANUERawResponses, currentStatus);

        }catch (RestClientException | IOException e){
            log.error("Unable to fetch status from payment gateway for txnid: "+ currentStatus.getTxnId(), e);
            throw new ServiceCallException("Error occurred while fetching status from payment gateway");
        }
    }

    private String hashCal(String str) {
        byte[] hashSequence = str.getBytes();
        StringBuilder hexString = new StringBuilder();
        try {
            MessageDigest algorithm = MessageDigest.getInstance("SHA-512");
            algorithm.reset();
            algorithm.update(hashSequence);
            byte messageDigest[] = algorithm.digest();


            for (byte aMessageDigest : messageDigest) {
                String hex = Integer.toHexString(0xFF & aMessageDigest);
                if (hex.length() == 1) hexString.append("0");
                hexString.append(hex);
            }

        } catch (NoSuchAlgorithmException nsae) {
            log.error("Error occurred while generating hash "+str, nsae);
            throw new CustomException("CHECKSUM_GEN_FAILED", "Hash generation failed, gateway redirect URI " +
                    "cannot be generated");
        }

        return hexString.toString();
    }
	@Override
	public String generateRedirectFormData(Transaction transaction) {
		// TODO Auto-generated method stub
		return null;
	}


    public JSONObject convertEncRespToOrderStatus(String decryptedResponse) {

        Map<String, String> responseMap = new HashMap<>();

        String[] pairs = decryptedResponse.split("&");

        for (String pair : pairs) {
            String[] keyValue = pair.split("=", 2);

            if (keyValue.length == 2) {
                String key = keyValue[0].trim();
                String value = keyValue[1].trim();

                responseMap.put(key, value);
            }
        }

        JSONObject order = new JSONObject();

        order.put("reference_no", responseMap.getOrDefault("tracking_id", ""));
        order.put("order_no", responseMap.getOrDefault("order_id", ""));
        order.put("order_currncy", responseMap.getOrDefault("currency", ""));

        order.put("order_amt",
                Double.parseDouble(responseMap.getOrDefault("amount", "0")));

        order.put("order_bill_name", responseMap.getOrDefault("billing_name", ""));
        order.put("order_bill_address", responseMap.getOrDefault("billing_address", ""));
        order.put("order_bill_city", responseMap.getOrDefault("billing_city", ""));
        order.put("order_bill_state", responseMap.getOrDefault("billing_state", ""));
        order.put("order_bill_zip", responseMap.getOrDefault("billing_zip", ""));
        order.put("order_bill_country", responseMap.getOrDefault("billing_country", ""));
        order.put("order_bill_tel", responseMap.getOrDefault("billing_tel", ""));
        order.put("order_bill_email", responseMap.getOrDefault("billing_email", ""));

        order.put("order_ship_name", responseMap.getOrDefault("delivery_name", ""));
        order.put("order_ship_address", responseMap.getOrDefault("delivery_address", ""));
        order.put("order_ship_city", responseMap.getOrDefault("delivery_city", ""));
        order.put("order_ship_state", responseMap.getOrDefault("delivery_state", ""));
        order.put("order_ship_zip", responseMap.getOrDefault("delivery_zip", ""));
        order.put("order_ship_country", responseMap.getOrDefault("delivery_country", ""));
        order.put("order_ship_tel", responseMap.getOrDefault("delivery_tel", ""));
        order.put("order_ship_email", "");

        order.put("order_card_name", responseMap.getOrDefault("card_name", ""));
        order.put("order_bank_ref_no", responseMap.getOrDefault("bank_ref_no", ""));
        order.put("order_bank_response", responseMap.getOrDefault("status_message", ""));

        order.put("payment_mode", responseMap.getOrDefault("payment_mode", ""));
        order.put("card_type", responseMap.getOrDefault("payment_mode", ""));

        order.put("order_discount",
                Double.parseDouble(responseMap.getOrDefault("discount_value", "0")));

        order.put("order_capt_amt",
                Double.parseDouble(responseMap.getOrDefault("amount", "0")));

        order.put("order_gross_amt",
                Double.parseDouble(responseMap.getOrDefault("amount", "0")));

        String transactionDate = responseMap.getOrDefault("trans_date", "");

        if (!transactionDate.isEmpty()) {
            try {
                SimpleDateFormat inputFormat =
                        new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");

                SimpleDateFormat outputFormat =
                        new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");

                Date date = inputFormat.parse(transactionDate);

                order.put("order_status_date_time", outputFormat.format(date));

            } catch (Exception e) {
                order.put("order_status_date_time", "");
            }
        }

        String paymentStatus = responseMap.getOrDefault("order_status", "");

        if ("Success".equalsIgnoreCase(paymentStatus)) {
            order.put("order_status", "Shipped");
        } else if ("Failure".equalsIgnoreCase(paymentStatus)) {
            order.put("order_status", "Unsuccessful");
        } else if ("Aborted".equalsIgnoreCase(paymentStatus)) {
            order.put("order_status", "Aborted");
        } else {
            order.put("order_status", paymentStatus);
        }

        for (int i = 1; i <= 5; i++) {
            String key = "merchant_param" + i;
            order.put(key, responseMap.getOrDefault(key, ""));
        }

        order.put("order_bin_country", responseMap.getOrDefault("bin_country", ""));
        order.put("order_notes", responseMap.getOrDefault("billing_notes", ""));
        order.put("order_fraud_status", "NA");
        order.put("order_bank_arn_no", responseMap.getOrDefault("auth_ref_num", ""));

        JSONArray orderStatusList = new JSONArray();
        orderStatusList.put(order);

        JSONObject finalResponse = new JSONObject();

        finalResponse.put("order_Status_List", orderStatusList);
        finalResponse.put("page_count", 1);
        finalResponse.put("total_records", 1);

        boolean success = "Success".equalsIgnoreCase(paymentStatus);
        boolean failure = "Failure".equalsIgnoreCase(paymentStatus);

        finalResponse.put("successful_trans_count", success ? 1 : 0);
        finalResponse.put("failure_trans_count", failure ? 1 : 0);
        finalResponse.put("awaited_trans_count", 0);
        finalResponse.put("dropped_trans_count", 0);
        finalResponse.put("fraud_trans_count", 0);

        finalResponse.put("error_desc", "");
        finalResponse.put("error_code", "");

        return finalResponse;
    }

    public JSONObject createSplitPayout(
            Transaction transaction,
            List<SplitAllocation> allocations,
            BigDecimal merchantCommission,
            String tdrChargeType) {

        try {
            if (transaction == null
                    || transaction.getTxnStatus() != Transaction.TxnStatusEnum.SUCCESS) {

                throw new CustomException(
                        "INVALID_TRANSACTION_STATUS",
                        "Split payout is allowed only for successful transactions");
            }

            String referenceNo = transaction.getGatewayTxnId();

            if (referenceNo == null || referenceNo.trim().isEmpty()) {
                throw new CustomException(
                        "REFERENCE_NUMBER_MISSING",
                        "CCAvenue reference number is missing");
            }

            if (allocations == null || allocations.isEmpty()) {
                throw new CustomException(
                        "SPLIT_DATA_MISSING",
                        "Split allocation details are missing");
            }

            if (merchantCommission == null
                    || merchantCommission.compareTo(BigDecimal.ZERO) < 0) {

                throw new CustomException(
                        "INVALID_COMMISSION",
                        "Invalid merchant commission");
            }

            if (!"M".equals(tdrChargeType)
                    && !"S".equals(tdrChargeType)
                    && !"A".equals(tdrChargeType)) {

                throw new CustomException(
                        "INVALID_TDR_TYPE",
                        "TDR charge type must be M, S or A");
            }

            BigDecimal transactionAmount =
                    new BigDecimal(transaction.getTxnAmount())
                            .setScale(2, RoundingMode.HALF_UP);

            BigDecimal allocationTotal = BigDecimal.ZERO;

            JSONObject request = new JSONObject();

            request.put("reference_no", referenceNo);
            request.put("split_tdr_charge_type", tdrChargeType);
            request.put("merComm", merchantCommission.toPlainString());

            JSONArray splitDataList = new JSONArray();

            for (SplitAllocation allocation : allocations) {

                if (allocation == null
                        || allocation.getSubAccId() == null
                        || allocation.getSubAccId().trim().isEmpty()
                        || allocation.getSplitAmount() == null
                        || allocation.getSplitAmount().compareTo(BigDecimal.ZERO) <= 0) {

                    throw new CustomException(
                            "INVALID_SPLIT_DATA",
                            "Invalid sub-account ID or split amount");
                }

                BigDecimal amount = allocation.getSplitAmount()
                        .setScale(2, RoundingMode.HALF_UP);

                allocationTotal = allocationTotal.add(amount);

                JSONObject splitData = new JSONObject();

                splitData.put("splitAmount", amount.toPlainString());
                splitData.put("subAccId", allocation.getSubAccId());

                splitDataList.put(splitData);
            }

            allocationTotal = allocationTotal.setScale(2, RoundingMode.HALF_UP);

            if (allocationTotal.compareTo(transactionAmount) != 0) {
                throw new CustomException(
                        "SPLIT_AMOUNT_MISMATCH",
                        "Split allocation total does not match transaction amount");
            }

            request.put("split_data_list", splitDataList);

            AesUtil aesUtil = new AesUtil(MERCHANT_WORKING_KEY);

            String encryptedRequest = aesUtil.encrypt(request.toString());

            String requestBody =
                    "command=createSplitPayout"
                            + "&enc_request=" + URLEncoder.encode(encryptedRequest, "UTF-8")
                            + "&access_code=" + URLEncoder.encode(MERCHANT_ACCESS_CODE, "UTF-8")
                            + "&request_type=JSON"
                            + "&response_type=JSON";

            String rawResponse = processUrlConnectionReq(
                    requestBody,
                    MERCHANT_URL_SPLIT);

            Map<String, String> responseMap = new HashMap<>();

            for (String pair : rawResponse.split("&")) {

                String[] keyValue = pair.split("=", 2);

                if (keyValue.length == 2) {
                    responseMap.put(
                            keyValue[0],
                            URLDecoder.decode(keyValue[1], "UTF-8"));
                }
            }

            String status = responseMap.get("status");
            String encryptedResponse = responseMap.get("enc_response");

            if (status == null) {
                throw new ServiceCallException(
                        "Invalid response received from CCAvenue Split Payout API");
            }

            if ("1".equals(status)) {
                JSONObject failure = new JSONObject();

                failure.put("status", 1);
                failure.put(
                        "error_desc",
                        encryptedResponse == null ? "" : encryptedResponse);

                log.error("CCAvenue split payout failed: {}", failure);

                return failure;
            }

            if (!"0".equals(status) || encryptedResponse == null) {
                throw new ServiceCallException(
                        "Unexpected response from CCAvenue Split Payout API");
            }

            String decryptedResponse = aesUtil.decrypt(encryptedResponse);

            JSONObject response = new JSONObject(decryptedResponse);

            JSONObject result = response.optJSONObject(
                    "Create_Split_Payout_Result");

            if (result == null) {
                result = response;
            }

            String resultStatus = result.optString("status", "");

            if (!resultStatus.isEmpty()
                    && !"0".equals(resultStatus)
                    && !"Success".equalsIgnoreCase(resultStatus)) {

                log.error("CCAvenue split payout rejected: {}", result);

                return result;
            }

            log.info(
                    "CCAvenue split payout response received. txnId={}, referenceNo={}",
                    transaction.getTxnId(),
                    referenceNo);

            return result;

        } catch (CustomException | ServiceCallException e) {
            throw e;

        } catch (Exception e) {
            log.error(
                    "Error while creating CCAvenue split payout for transaction {}",
                    transaction != null ? transaction.getTxnId() : null,
                    e);

            throw new ServiceCallException(
                    "Unable to process CCAvenue Split Payout");
        }
    }

    @Override
    public JSONObject createConfiguredSplitPayout(
            Transaction transaction,
            String businessService,
            String bankSubAccountId,
            String tdrChargeType) {

        if (transaction == null) {
            throw new CustomException(
                    "INVALID_TRANSACTION",
                    "Transaction cannot be null");
        }

        if (transaction.getTxnStatus() != Transaction.TxnStatusEnum.SUCCESS) {
            throw new CustomException(
                    "INVALID_TRANSACTION_STATUS",
                    "Split payout is allowed only for successful transactions");
        }

        if (businessService == null || businessService.trim().isEmpty()) {
            throw new CustomException(
                    "BUSINESS_SERVICE_MISSING",
                    "Business service is required for split payout");
        }

        if (bankSubAccountId == null || bankSubAccountId.trim().isEmpty()) {
            throw new CustomException(
                    "BANK_SUB_ACCOUNT_MISSING",
                    "CCAvenue bank sub-account ID is missing");
        }

        BigDecimal totalAmount = new BigDecimal(
                transaction.getTxnAmount()).setScale(2, RoundingMode.HALF_UP);

        if (totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new CustomException(
                    "INVALID_SPLIT_AMOUNT",
                    "Transaction amount must be greater than zero");
        }

        // Fetch active component configurations.
        List<Map<String, Object>> configurations =
                repository.fetchSubAccounts(
                        transaction.getUser().getTenantId(),
                        businessService);

        // Use LinkedHashMap to preserve allocation order.
        // If multiple components use the same sub-account, combine their amounts.
        Map<String, BigDecimal> allocationMap = new LinkedHashMap<>();

        BigDecimal configuredPercentage = BigDecimal.ZERO;

        if (configurations != null && !configurations.isEmpty()) {

            for (Map<String, Object> configuration : configurations) {

                String subAccountId =
                        String.valueOf(configuration.get("sub_account"));

                BigDecimal percentage = new BigDecimal(
                        String.valueOf(configuration.get("split_percentage")));

                if (subAccountId.trim().isEmpty()) {
                    throw new CustomException(
                            "INVALID_SPLIT_ACCOUNT",
                            "Configured CCAvenue sub-account ID is missing");
                }

                if (percentage.compareTo(BigDecimal.ZERO) < 0
                        || percentage.compareTo(new BigDecimal("100")) > 0) {

                    throw new CustomException(
                            "INVALID_SPLIT_PERCENTAGE",
                            "Component percentage must be between 0 and 100");
                }

                configuredPercentage =
                        configuredPercentage.add(percentage);

                if (configuredPercentage.compareTo(new BigDecimal("100")) > 0) {
                    throw new CustomException(
                            "INVALID_SPLIT_PERCENTAGE",
                            "Total configured component percentage cannot exceed 100");
                }

                // Skip zero percentage components.
                if (percentage.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }

                BigDecimal componentAmount = totalAmount
                        .multiply(percentage)
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

                allocationMap.merge(
                        subAccountId,
                        componentAmount,
                        BigDecimal::add);
            }
        }

        // Calculate the amount remaining after component allocations.
        BigDecimal componentTotal = allocationMap.values()
                .stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal bankAccountAmount =
                totalAmount.subtract(componentTotal).setScale(2, RoundingMode.HALF_UP);

        // If no component configuration exists, or percentages total less than
        // 100%, the remaining amount goes to the bank account.
        if (bankAccountAmount.compareTo(BigDecimal.ZERO) > 0) {

            allocationMap.merge(
                    bankSubAccountId,
                    bankAccountAmount,
                    BigDecimal::add);
        }

        // Build SplitAllocation objects.
        List<SplitAllocation> allocations = new ArrayList<>();

        for (Map.Entry<String, BigDecimal> entry : allocationMap.entrySet()) {

            BigDecimal amount = entry.getValue()
                    .setScale(2, RoundingMode.HALF_UP);

            if (amount.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            allocations.add(new SplitAllocation(
                    entry.getKey(),
                    amount));
        }

        // Final allocation validation.
        BigDecimal allocationTotal = allocations.stream()
                .map(SplitAllocation::getSplitAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        if (allocationTotal.compareTo(totalAmount) != 0) {
            throw new CustomException(
                    "SPLIT_AMOUNT_MISMATCH",
                    "Total split allocation must equal transaction amount");
        }

        log.info(
                "CCAvenue configured split payout. txnId={}, tenantId={}, businessService={}, " +
                        "configuredPercentage={}, totalAmount={}, allocations={}",
                transaction.getTxnId(),
                transaction.getUser().getTenantId(),
                businessService,
                configuredPercentage,
                totalAmount,
                allocations.size());

        return createSplitPayout(
                transaction,
                allocations,
                BigDecimal.ZERO,
                tdrChargeType);
    }

}
