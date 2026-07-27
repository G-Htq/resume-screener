package com.hr.screener.jdy;

import com.hr.screener.config.ConfigService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 简道云API客户端
 *
 * 职责：封装简道云开放API调用，包括认证、数据查询、附件下载、数据回写。
 *
 * 集成说明：
 * - 认证信息（AppKey/AppSecret）从ConfigService读取，支持租户级配置
 * - 主系统可统一下发简道云配置，子管理员也可自行配置
 * - 字段映射关系通过配置项 jdy.form.resume.field-mapping 维护
 *
 * 简道云API文档：https://open.jiandaoyun.com
 */
@Slf4j
@Service
public class JdyApiClient {

    private static final String API_BASE_URL = "https://api.jiandaoyun.com/api/v5";
    private static final long MAX_ATTACHMENT_SIZE = 10 * 1024 * 1024;

    private final ConfigService configService;
    private final OkHttpClient httpClient;
    private final OkHttpClient attachmentHttpClient;
    private final ObjectMapper mapper;

    public JdyApiClient(ConfigService configService) {
        this.configService = configService;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        this.attachmentHttpClient = this.httpClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .dns(this::lookupPublicAddresses)
                .build();
        this.mapper = new ObjectMapper();
    }

    // ==================== 认证 ====================

    /**
     * 获取简道云AppId（从配置读取）
     */
    public String getAppId() {
        return configService.getString("jdy.app-id", "");
    }

    /**
     * 获取简道云AppSecret（从配置读取）
     */
    public String getAppSecret() {
        return configService.getString("jdy.app-secret", "");
    }

    /**
     * 构建认证请求头
     */
    private Headers buildAuthHeaders() {
        return new Headers.Builder()
                .add("Content-Type", "application/json")
                .add("X-JDY-AppId", getAppId())
                .add("X-JDY-AppSecret", getAppSecret())
                .build();
    }

    public JsonNode listFormData(String entryId, int pageSize, int pageNum) throws IOException {
        if (pageNum != 1) {
            throw new IllegalArgumentException("简道云 v5 列表接口使用 data_id 游标，不支持页码翻页");
        }
        return listFormData(entryId, pageSize, "");
    }

    /**
     * 使用简道云 v5 的 data_id 游标查询表单数据。
     * 空游标表示从第一条开始，下一页使用上一批最后一条记录的 _id。
     */
    public JsonNode listFormData(String entryId, int limit, String dataId) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/list";
        return postRequest(url, buildListFormDataRequest(entryId, limit, dataId));
    }

    Map<String, Object> buildListFormDataRequest(String entryId, int limit, String dataId) {
        if (entryId == null || entryId.isBlank()) {
            throw new IllegalArgumentException("简道云 entryId 不能为空");
        }
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("简道云单次拉取数量必须在 1 到 100 之间");
        }
        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("limit", limit);
        body.put("data_id", dataId == null ? "" : dataId.trim());
        return body;
    }

    /**
     * 查询单条表单数据
     *
     * @param entryId 表单ID
     * @param dataId 数据ID
     */
    public JsonNode getFormData(String entryId, String dataId) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/get";

        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("data_id", dataId);

        return postRequest(url, body);
    }

    /**
     * 按条件查询数据（用于去重：按姓名+手机号搜索）
     *
     * @param entryId 表单ID
     * @param filter 过滤条件
     */
    public JsonNode searchFormData(String entryId, Map<String, Object> filter) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/list";

        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("filter", filter);

        Map<String, Object> page = new HashMap<>();
        page.put("pageSize", 10);
        page.put("pageNum", 1);
        body.put("page", page);

        return postRequest(url, body);
    }

    // ==================== 数据回写 ====================

    /**
     * 更新表单数据（回写AI评分结果）
     *
     * @param entryId 表单ID
     * @param dataId 数据ID
     * @param data 要更新的字段数据
     */
    public JsonNode updateFormData(String entryId, String dataId, Map<String, Object> data) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/update";

        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("data_id", dataId);
        body.put("data", data);

        log.info("回写简道云数据: entryId={}, dataId={}", entryId, dataId);
        return postRequest(url, body);
    }

    /**
     * 新增表单数据
     *
     * @param entryId 表单ID
     * @param data 字段数据
     */
    public JsonNode createFormData(String entryId, Map<String, Object> data) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/create";

        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("data", data);

        return postRequest(url, body);
    }

    // ==================== 附件操作 ====================

    /**
     * 获取附件下载URL
     *
     * @param entryId 表单ID
     * @param dataId 数据ID
     * @param fieldId 附件字段ID
     */
    public JsonNode getAttachmentUrl(String entryId, String dataId, String fieldId) throws IOException {
        String url = API_BASE_URL + "/app/entry/data/download";

        Map<String, Object> body = new HashMap<>();
        body.put("app_id", getAppId());
        body.put("entry_id", entryId);
        body.put("data_id", dataId);
        body.put("field_id", fieldId);

        return postRequest(url, body);
    }

    public DownloadedAttachment downloadAttachment(String entryId, String dataId, String fieldId,
                                                    JsonNode formData) throws IOException {
        AttachmentReference reference = resolveAttachmentReference(
                getAttachmentUrl(entryId, dataId, fieldId), formData, fieldId);
        validatePublicHttpsUrl(reference.url());

        Request request = new Request.Builder().url(reference.url()).get().build();
        try (Response response = attachmentHttpClient.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("简道云附件下载失败: HTTP " + response.code());
            }
            long contentLength = response.body().contentLength();
            if (contentLength > MAX_ATTACHMENT_SIZE) {
                throw new IOException("简道云附件超过10MB限制");
            }
            try (InputStream input = response.body().byteStream()) {
                byte[] content = input.readNBytes((int) MAX_ATTACHMENT_SIZE + 1);
                if (content.length == 0) {
                    throw new IOException("简道云附件内容为空");
                }
                if (content.length > MAX_ATTACHMENT_SIZE) {
                    throw new IOException("简道云附件超过10MB限制");
                }
                return new DownloadedAttachment(reference.fileName(), content);
            }
        }
    }

    AttachmentReference resolveAttachmentReference(JsonNode response, JsonNode formData,
                                                    String fieldId) {
        JsonNode data = response.path("data");
        if (data.isArray() && !data.isEmpty()) {
            data = data.get(0);
        }
        String url = firstText(data, "url", "download_url", "downloadUrl");
        if (url.isBlank()) {
            url = firstText(response, "url", "download_url", "downloadUrl");
        }
        if (url.isBlank()) {
            throw new IllegalArgumentException("简道云附件响应缺少下载地址");
        }

        String fileName = firstText(data, "name", "file_name", "filename");
        if (fileName.isBlank()) {
            fileName = attachmentNameFromFormData(formData, fieldId);
        }
        if (fileName.isBlank()) {
            fileName = fileNameFromUrl(url);
        }
        validatePublicHttpsUrl(url);
        return new AttachmentReference(url, fileName);
    }

    private String attachmentNameFromFormData(JsonNode formData, String fieldId) {
        JsonNode field = formData == null ? null : formData.get(fieldId);
        if (field == null || field.isNull()) return "";
        if (field.isArray() && !field.isEmpty()) field = field.get(0);
        if (field.has("value")) {
            field = field.path("value");
            if (field.isArray() && !field.isEmpty()) field = field.get(0);
        }
        return firstText(field, "name", "file_name", "filename");
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null || node.isMissingNode() || node.isNull()) return "";
        for (String field : fields) {
            String value = node.path(field).asText("").trim();
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private String fileNameFromUrl(String url) {
        String path = URI.create(url).getPath();
        if (path == null || path.isBlank() || path.endsWith("/")) return "attachment";
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private void validatePublicHttpsUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw new IllegalArgumentException("简道云附件地址必须是有效的HTTPS地址");
            }
            lookupPublicAddresses(uri.getHost());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("无法验证简道云附件地址", e);
        }
    }

    private List<InetAddress> lookupPublicAddresses(String hostName) throws UnknownHostException {
        List<InetAddress> addresses = Dns.SYSTEM.lookup(hostName);
        if (addresses.isEmpty() || addresses.stream().anyMatch(this::isPrivateAddress)) {
            throw new UnknownHostException("附件地址不允许指向内网或本机: " + hostName);
        }
        return addresses;
    }

    private boolean isPrivateAddress(InetAddress address) {
        return address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress();
    }

    public record AttachmentReference(String url, String fileName) {}

    public record DownloadedAttachment(String fileName, byte[] content) {}

    // ==================== Webhook签名验证 ====================

    /**
     * 验证简道云Webhook推送的签名
     *
     * @param body 原始请求体
     * @param signature 签名值（从请求头获取）
     * @return true如果签名验证通过
     */
    public boolean verifySignature(String body, String signature) {
        String secret = configService.getTenantStringStrict("jdy.webhook-secret", "");
        if (secret == null || secret.isEmpty()) {
            log.error("Webhook签名密钥未配置，拒绝请求");
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(
                    secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] hash = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));

            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }

            boolean valid = signature != null && MessageDigest.isEqual(
                    sb.toString().getBytes(StandardCharsets.US_ASCII),
                    signature.getBytes(StandardCharsets.US_ASCII));
            if (!valid) {
                log.warn("Webhook签名验证失败: expected={}, actual={}",
                        sb.toString().substring(0, 16) + "...",
                        signature != null && signature.length() > 16
                                ? signature.substring(0, 16) + "..." : signature);
            }
            return valid;
        } catch (Exception e) {
            log.error("Webhook签名验证异常", e);
            return false;
        }
    }

    // ==================== 内部方法 ====================

    private JsonNode postRequest(String url, Map<String, Object> body) throws IOException {
        String jsonBody = mapper.writeValueAsString(body);

        Request request = new Request.Builder()
                .url(url)
                .headers(buildAuthHeaders())
                .post(RequestBody.create(jsonBody,
                        MediaType.get("application/json; charset=utf-8")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            String responseBody = response.body() != null ? response.body().string() : "";

            if (!response.isSuccessful()) {
                log.error("简道云API调用失败: url={}, code={}, body={}",
                        url, response.code(), responseBody);
                throw new IOException("简道云API调用失败: HTTP " + response.code());
            }

            JsonNode result = mapper.readTree(responseBody);

            // 简道云API返回码检查
            int code = result.path("code").asInt(-1);
            if (code != 0 && code != -1) {
                String msg = result.path("msg").asText("未知错误");
                log.error("简道云API业务错误: code={}, msg={}", code, msg);
                throw new IOException("简道云API错误: " + msg);
            }

            return result;
        }
    }
}
