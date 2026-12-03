package com.aliyun.dingtalk.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.aliyun.dingtalk.config.AppConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 钉钉「数据表单」同步服务：使用新版 api.dingtalk.com 网关。
 * 1) 获取并缓存 accessToken（2 小时有效，提前 200 秒刷新）
 * 2) 列出企业全部数据表单 forminfos/query
 * 3) 按 formCode 分页拉取表单实例 pages/instances
 */
@Service
public class DingTalkFormSyncService {

    private static final String TOKEN_URL = "https://api.dingtalk.com/v1.0/oauth2/accessToken";
    private static final String FORMS_URL = "https://api.dingtalk.com/v1.0/workflow/forms/forminfos/query";
    private static final String INSTANCES_URL = "https://api.dingtalk.com/v1.0/workflow/forms/pages/instances";

    private static volatile String tokenCache = "";
    private static volatile long tokenExpireAt = 0L;

    @Autowired
    private AppConfig appConfig;

    /** 数据表单读取权限可单独配置（需 Workflow.Instance.Read 权限）；留空则回退到 ddlogin 应用 */
    @Value("${dingtalk.sync_app_key:}")
    private String syncAppKey;
    @Value("${dingtalk.sync_app_secret:}")
    private String syncAppSecret;

    /** 获取新版 accessToken（带缓存） */
    private synchronized String token() {
        long now = System.currentTimeMillis();
        if (tokenCache != null && !tokenCache.isEmpty() && now < tokenExpireAt) {
            return tokenCache;
        }
        String key = (syncAppKey != null && !syncAppKey.trim().isEmpty()) ? syncAppKey.trim() : appConfig.getAppKey();
        String secret = (syncAppSecret != null && !syncAppSecret.trim().isEmpty()) ? syncAppSecret.trim() : appConfig.getAppSecret();
        Map<String, String> body = new HashMap<String, String>();
        body.put("appKey", key);
        body.put("appSecret", secret);
        try {
            JSONObject jo = JSON.parseObject(request(TOKEN_URL, "POST", JSON.toJSONString(body), null));
            String t = jo.getString("accessToken");
            if (t == null || t.trim().isEmpty()) {
                throw new RuntimeException("获取钉钉 accessToken 失败：" + jo.toJSONString());
            }
            tokenCache = t;
            tokenExpireAt = now + 7000L * 1000L;
            return t;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("获取钉钉 accessToken 异常：" + e.getMessage(), e);
        }
    }

    /** 通用 HTTP 请求（JSON），禁用代理以免被系统代理拦截 */
    private String request(String url, String method, String body, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection(Proxy.NO_PROXY);
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setUseCaches(false);
        conn.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
        conn.setRequestProperty("Accept", "application/json");
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("x-acs-dingtalk-access-token", token);
        }
        if (body != null) {
            conn.setDoOutput(true);
            OutputStream os = conn.getOutputStream();
            try {
                os.write(body.getBytes("UTF-8"));
                os.flush();
            } finally {
                os.close();
            }
        }
        int code = conn.getResponseCode();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String resp = "";
        if (is != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            is.close();
            resp = new String(bos.toByteArray(), "UTF-8");
        }
        conn.disconnect();
        if (code != 200) {
            throw new RuntimeException("钉钉接口 HTTP " + code + "：" + resp);
        }
        return resp;
    }

    /** 列出企业全部数据表单（formCode + name） */
    public List<Map<String, Object>> listForms() {
        String t = token();
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("appUuid", appConfig.getCorpId());
        body.put("bizTypes", Collections.singletonList(""));
        try {
            JSONObject jo = JSON.parseObject(request(FORMS_URL, "POST", JSON.toJSONString(body), t));
            JSONArray arr = jo.getJSONArray("result");
            List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
            if (arr != null) {
                for (int i = 0; i < arr.size(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Map<String, Object> m = new HashMap<String, Object>();
                    m.put("formCode", o.getString("formCode"));
                    m.put("name", o.getString("name"));
                    out.add(m);
                }
            }
            return out;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("查询钉钉表单列表异常：" + e.getMessage(), e);
        }
    }

    /**
     * 按 formCode 拉取全部实例数据。
     * 每条记录以「中文 label -> value」的 Map 返回，附加 _title（标题）/ _instanceId。
     */
    public List<Map<String, String>> fetchInstances(String formCode) {
        return fetchInstances(formCode, "");
    }

    /**
     * 按 formCode 拉取实例，titleFilter 非空时只保留标题包含该关键字的实例。
     * 例如输入「任玉芳的客户信息」→ formCode=客户信息，titleFilter=任玉芳。
     */
    public List<Map<String, String>> fetchInstances(String formCode, String titleFilter) {
        String t = token();
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        String nextToken = null;
        boolean filtered = titleFilter != null && !titleFilter.trim().isEmpty();
        try {
            String corp = URLEncoder.encode(appConfig.getCorpId(), "UTF-8");
            String code = URLEncoder.encode(formCode, "UTF-8");
            for (int page = 0; page < 200; page++) {
                StringBuilder url = new StringBuilder(INSTANCES_URL)
                        .append("?maxResults=100&formCode=").append(code)
                        .append("&appUuid=").append(corp);
                if (nextToken != null && !nextToken.isEmpty()) {
                    url.append("&nextToken=").append(URLEncoder.encode(nextToken, "UTF-8"));
                }
                JSONObject jo = JSON.parseObject(request(url.toString(), "GET", null, t));
                JSONObject res = jo.getJSONObject("result");
                if (res == null) break;
                JSONArray values = res.getJSONArray("values");
                if (values != null) {
                    for (int i = 0; i < values.size(); i++) {
                        JSONObject v = values.getJSONObject(i);
                        if (filtered) {
                            String title = v.getString("title");
                            if (title == null || !title.contains(titleFilter.trim())) continue;
                        }
                        Map<String, String> row = new LinkedHashMap<String, String>();
                        JSONArray data = v.getJSONArray("formInstDataList");
                        if (data != null) {
                            for (int j = 0; j < data.size(); j++) {
                                JSONObject f = data.getJSONObject(j);
                                String label = f.getString("label");
                                Object valObj = f.get("value");
                                String val = valObj == null ? "" : String.valueOf(valObj);
                                if (label != null && !label.trim().isEmpty()) {
                                    row.put(label.trim(), val);
                                }
                            }
                        }
                        row.put("_title", v.getString("title"));
                        row.put("_instanceId", v.getString("formInstanceId"));
                        out.add(row);
                    }
                }
                nextToken = res.getString("nextToken");
                if (!res.getBooleanValue("hasMore")) break;
            }
            return out;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("拉取钉钉表单数据异常：" + e.getMessage(), e);
        }
    }
}
