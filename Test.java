import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.crypto.spec.IvParameterSpec;

/**
 * Main Test Class
 */
public class Test {
    public static void main(String[] args) throws Exception {
        String merchantId = "31d939af-ec2c-4ba0-a24c-2b9d14c719bc";
        String appId = "f398288220c1a54ae996c0949e9afe3e";
        String apiKey = "86574575da7919f6b4e38388562c94c02690567aab162fbe309366d411e3e273";
        String salt = "2c916e08b792332ab1f2f9fde8a843ea";

        GlideXpayClient client = new GlideXpayClient(merchantId, appId, apiKey, salt);

        Map<String, String> payinRequest = new HashMap<>();
        payinRequest.put("orderAmount", "100.00");
        payinRequest.put("orderCurrency", "INR");
        payinRequest.put("orderNote", "Test Payment");
        payinRequest.put("customerName", "John Doe");
        payinRequest.put("customerEmail", "john@example.com");
        payinRequest.put("customerPhone", "9876543210");
        payinRequest.put("paymentOption", "upi_qr");
        payinRequest.put("orderId", "OD12345");
        payinRequest.put("returnUrl", "https://yourdomain.com/return");

        String payinResponse = client.initiateCollectPayment(payinRequest);
        System.out.println("Payin Response: " + payinResponse);

        /*Map<String, String> payoutRequest = new HashMap<>();
        payoutRequest.put("phonenumber", "9876543210");
        payoutRequest.put("orderid", "ODPAYOUT123");
        payoutRequest.put("amount", "500.00");
        payoutRequest.put("purpose", "Vendor Payment");
        payoutRequest.put("requestType", "IMPS");
        payoutRequest.put("bankaccount", "123456789012");
        payoutRequest.put("ifsc", "HDFC0001234");
        payoutRequest.put("beneficiaryName", "Vendor X");

        String payoutResponse = client.initiatePayout(payoutRequest);
        System.out.println("Payout Response: " + payoutResponse);

        String statusResponse = client.checkPayoutStatus("ODPAYOUT123");
        System.out.println("Status Response: " + statusResponse);*/
    }
}

/**
 * GlideXpayClient Class
 */
class GlideXpayClient {
    private final String merchantId;
    private final String appId;
    private final String apiKey;
    private final String salt;

    public GlideXpayClient(String merchantId, String appId, String apiKey, String salt) {
        this.merchantId = merchantId;
        this.appId = appId;
        this.apiKey = apiKey;
        this.salt = salt;
    }

    public String initiateCollectPayment(Map<String, String> paymentFields) throws Exception {
        paymentFields.put("appId", appId);
        String baseString = CryptoUtil.toSortedQueryString(paymentFields);
        String signature = CryptoUtil.generateSignature(baseString, apiKey);
        String fullString = baseString + "&signature=" + signature;
        String encryptedData = CryptoUtil.encryptAES128CBC(fullString, apiKey, salt);
        return sendPost("https://v2.glidexpay.com/api/collect-payment", encryptedData);
    }

    public String initiatePayout(Map<String, String> payoutFields) throws Exception {
        payoutFields.put("appId", appId);
        String baseString = CryptoUtil.toSortedQueryString(payoutFields);
        String signature = CryptoUtil.generateSignature(baseString, apiKey);
        String fullString = baseString + "&signature=" + signature;
        String encryptedData = CryptoUtil.encryptAES128CBC(fullString, apiKey, salt);
        return sendPost("https://v2.glidexpay.com/api/payout-payment", encryptedData);
    }

    public String checkPayoutStatus(String orderId) throws Exception {
        String jsonBody = String.format("{\"orderid\":\"%s\",\"merchantId\":\"%s\"}", orderId, merchantId);
        return sendRawPost("https://v2.glidexpay.com/api/status", jsonBody);
    }

    private String sendPost(String endpoint, String encryptedData) throws Exception {
        String jsonBody = String.format("{\"merchantId\":\"%s\",\"encryptedData\":\"%s\"}", merchantId, encryptedData);
        return sendRawPost(endpoint, jsonBody);
    }

    private String sendRawPost(String endpoint, String jsonBody) throws IOException {
    URL url = new URL(endpoint);
    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
    conn.setRequestMethod("POST");
    conn.setRequestProperty("Content-Type", "application/json");
    conn.setDoOutput(true);

    try (OutputStream os = conn.getOutputStream()) {
        os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
    }

    int responseCode = conn.getResponseCode();
    System.out.println("HTTP " + responseCode);

    InputStream is;
    if (responseCode >= 400) {
        // Use error stream for 400/500 responses
        is = conn.getErrorStream();
    } else {
        is = conn.getInputStream();
    }

    try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
        StringBuilder resp = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) {
            resp.append(line.trim());
        }
        return resp.toString();
    }
}

}

/**
 * CryptoUtil Class
 */
class CryptoUtil {
    public static String toSortedQueryString(Map<String, String> data) {
        return data.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
    }

    public static String generateSignature(String data, String key) throws Exception {
        Mac hmacSha256 = Mac.getInstance("HmacSHA256");
        SecretKeySpec secretKeySpec = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        hmacSha256.init(secretKeySpec);
        byte[] hash = hmacSha256.doFinal(data.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexString = new StringBuilder();
        for (byte b : hash) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) hexString.append('0');
            hexString.append(hex);
        }
        return hexString.toString();
    }

    public static String encryptAES128CBC(String plainText, String key, String iv) throws Exception {
        byte[] keyBytes = Arrays.copyOf(key.getBytes(StandardCharsets.UTF_8), 16);
        byte[] ivBytes = Arrays.copyOf(iv.getBytes(StandardCharsets.UTF_8), 16);

        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        SecretKeySpec secretKey = new SecretKeySpec(keyBytes, "AES");
        IvParameterSpec ivSpec = new IvParameterSpec(ivBytes);

        cipher.init(Cipher.ENCRYPT_MODE, secretKey, ivSpec);
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(encrypted);
    }
}
