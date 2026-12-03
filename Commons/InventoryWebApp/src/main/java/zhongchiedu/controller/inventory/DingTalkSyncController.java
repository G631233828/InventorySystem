package zhongchiedu.controller.inventory;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.aliyun.dingtalk.service.DingTalkFormSyncService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import zhongchiedu.inventory.pojo.NewCustomer;
import zhongchiedu.inventory.pojo.Pname;
import zhongchiedu.inventory.pojo.Supplier;
import zhongchiedu.inventory.service.Impl.NewCustomerServiceImpl;
import zhongchiedu.inventory.service.Impl.PnameServiceImpl;
import zhongchiedu.inventory.service.Impl.SupplierServiceImpl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 从钉钉数据表单拉取基础数据到库存系统。
 * 模块强校验：客户模块只允许拉取「客户信息」，项目模块只允许「内部项目汇总表」，
 * 供应商模块只允许「供应商信息」（含副本），防止跨模块写错数据。
 */
@Controller
@Slf4j
public class DingTalkSyncController {

    @Autowired
    private DingTalkFormSyncService formSyncService;
    @Autowired
    private NewCustomerServiceImpl newCustomerService;
    @Autowired
    private PnameServiceImpl pnameService;
    @Autowired
    private SupplierServiceImpl supplierService;

    private static class FieldDef {
        final String key;
        final String label;
        final String[] candidates;
        FieldDef(String key, String label, String... candidates) {
            this.key = key;
            this.label = label;
            this.candidates = candidates;
        }
    }

    private static class ModuleCfg {
        final String name;
        final String moduleCodeField;
        final Set<String> allowedCodes;
        final String nameKeyword;
        final FieldDef[] fields;
        ModuleCfg(String name, String moduleCodeField, String nameKeyword,
                  String[] allowedCodes, FieldDef[] fields) {
            this.name = name;
            this.moduleCodeField = moduleCodeField;
            this.nameKeyword = nameKeyword;
            this.allowedCodes = new HashSet<String>(Arrays.asList(allowedCodes));
            this.fields = fields;
        }
    }

    private static final Map<String, ModuleCfg> MODULES = new HashMap<String, ModuleCfg>();
    static {
        MODULES.put("customer", new ModuleCfg("客户管理", "wyid", "客户信息",
                new String[]{"PROC-BA75128D-4FE6-42E2-BCDE-37D1587B5BB2"},
                new FieldDef[]{
                        new FieldDef("wyid", "编号", "客户编号", "编号"),
                        new FieldDef("name", "客户名称", "客户名称", "名称")
                }));
        MODULES.put("pname", new ModuleCfg("项目名称", "itemid", "内部项目汇总表",
                new String[]{"PROC-C8D36E6E-B474-4823-AE8E-D9C824CB1ED1"},
                new FieldDef[]{
                        new FieldDef("itemid", "编号", "编号", "项目编号"),
                        new FieldDef("name", "项目名称", "项目名称", "名称"),
                        new FieldDef("pm", "项目经理", "项目经理"),
                        new FieldDef("assistant", "项目助理", "项目助理")
                }));
        MODULES.put("supplier", new ModuleCfg("供应商", "wyid", "供应商信息",
                new String[]{"PROC-B3D6611C-61DD-4646-88AD-ED21EF1AF1D2",
                        "PROC-AAE182D3-ACFC-4555-A10A-E8A0797549F3"},
                new FieldDef[]{
                        new FieldDef("wyid", "编号", "供应商编号", "编号"),
                        new FieldDef("name", "供应商名称", "供应商名称", "名称")
                }));
    }

    private static String s(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    /** 编号归一化：去空格、去全角空格、去前导 0，仅用于比对，不用于写库 */
    private static String normCode(String v) {
        String x = s(v).replace("　", "").replaceAll("\\s+", "");
        return x.replaceFirst("^0+(?=\\d)", "");
    }

    /** 名称归一化：去所有空白，用于比对 */
    private static String normName(String v) {
        return s(v).replace("　", "").replaceAll("\\s+", "");
    }

    private static boolean allowed(ModuleCfg cfg, String formCode, String formName) {
        if (cfg.allowedCodes.contains(s(formCode))) return true;
        String n = s(formName);
        return !n.isEmpty() && n.contains(cfg.nameKeyword);
    }

    private static Map<String, Object> err(String msg) {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("ok", false);
        m.put("msg", msg);
        return m;
    }

    /** 列出钉钉全部数据表单，并标注是否允许在当前模块使用 */
    @GetMapping(value = "/dingTalkSync/forms", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Object forms(@RequestParam(value = "module", defaultValue = "") String module) {
        ModuleCfg cfg = MODULES.get(module);
        if (cfg == null) return err("未知模块：" + module);
        try {
            List<Map<String, Object>> all = formSyncService.listForms();
            final List<Map<String, Object>> yes = new ArrayList<Map<String, Object>>();
            final List<Map<String, Object>> no = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> m : all) {
                boolean ok = allowed(cfg, s(m.get("formCode")), s(m.get("name")));
                m.put("allowed", ok);
                if (ok) yes.add(m); else no.add(m);
            }
            List<Map<String, Object>> sorted = new ArrayList<Map<String, Object>>();
            sorted.addAll(yes);
            sorted.addAll(no);
            Map<String, Object> res = new HashMap<String, Object>();
            res.put("ok", true);
            res.put("module", module);
            res.put("moduleName", cfg.name);
            res.put("keyword", cfg.nameKeyword);
            res.put("forms", sorted);
            return res;
        } catch (Exception e) {
            log.error("查询钉钉表单列表失败", e);
            return err("查询钉钉表单列表失败：" + e.getMessage());
        }
    }

    /**
     * 按用户手动输入的内容定位表单：
     * 1) 优先精确匹配表单名称；2) 其次名称包含；3) 也支持直接粘贴 formCode。
     * 只返回当前模块允许的表单，防止跨模块拉错数据。
     */
    private Map<String, Object> resolveForm(ModuleCfg cfg, String formCode, String input,
                                            List<Map<String, Object>> forms) {
        String code = s(formCode);
        String q = s(input);
        if (!code.isEmpty()) {
            for (Map<String, Object> f : forms) {
                if (code.equals(s(f.get("formCode")))) return f;
            }
            return null;
        }
        if (q.isEmpty()) return null;
        for (Map<String, Object> f : forms) {
            String n = s(f.get("name"));
            if (q.equals(n) && allowed(cfg, s(f.get("formCode")), n)) return f;
        }
        for (Map<String, Object> f : forms) {
            String n = s(f.get("name"));
            if (!n.isEmpty() && n.contains(q) && allowed(cfg, s(f.get("formCode")), n)) return f;
        }
        // 支持「某某的表单名」格式：输入以表单名结尾，如「任玉芳的客户信息」
        for (Map<String, Object> f : forms) {
            String n = s(f.get("name"));
            if (!n.isEmpty() && q.endsWith(n) && allowed(cfg, s(f.get("formCode")), n)) return f;
        }
        for (Map<String, Object> f : forms) {
            String c = s(f.get("formCode"));
            if (q.equalsIgnoreCase(c) && allowed(cfg, c, s(f.get("name")))) return f;
        }
        return null;
    }

    /**
     * 从「任玉芳的客户信息」中提取人名前缀「任玉芳」，用于按实例标题过滤。
     * 纯表单名（如「客户信息」）返回空，表示拉取全部。
     */
    private static String personFilter(String input, String formName) {
        String q = s(input);
        String n = s(formName);
        if (q.isEmpty() || n.isEmpty() || q.equals(n) || !q.endsWith(n)) return "";
        String prefix = q.substring(0, q.length() - n.length());
        return prefix.replaceAll("[的\\s　]+$", "").replaceAll("^[\\s　]+", "");
    }

    /** 读取本地已有数据，按编号 / 名称建索引 */
    private List<Map<String, Object>> loadLocal(String module) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Query q = new Query();
        q.addCriteria(Criteria.where("isDelete").is(false));
        if ("customer".equals(module)) {
            for (NewCustomer c : newCustomerService.find(q, NewCustomer.class)) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("id", c.getId()); m.put("wyid", c.getWyid()); m.put("name", c.getName());
                out.add(m);
            }
        } else if ("pname".equals(module)) {
            for (Pname p : pnameService.find(q, Pname.class)) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("id", p.getId()); m.put("itemid", p.getItemid()); m.put("name", p.getName());
                m.put("pm", p.getPm()); m.put("assistant", p.getAssistant());
                out.add(m);
            }
        } else if ("supplier".equals(module)) {
            for (Supplier v : supplierService.find(q, Supplier.class)) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("id", v.getId()); m.put("wyid", v.getWyid()); m.put("name", v.getName());
                out.add(m);
            }
        }
        return out;
    }

    private String pick(Map<String, String> row, FieldDef f) {
        for (String key : f.candidates) {
            if (row.containsKey(key)) {
                String v = s(row.get(key));
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    /** 拉取预览：完全一致跳过；新增与不一致进入待确认列表 */
    @PostMapping(value = "/dingTalkSync/preview", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Object preview(@RequestParam(value = "module", defaultValue = "") String module,
                          @RequestParam(value = "formCode", defaultValue = "") String formCode,
                          @RequestParam(value = "formName", defaultValue = "") String formName) {
        ModuleCfg cfg = MODULES.get(module);
        if (cfg == null) return err("未知模块：" + module);
        if (formCode.trim().isEmpty() && formName.trim().isEmpty()) return err("请输入钉钉表单名称");
        String rawInput = formName.trim();
        try {
            // 双重校验：按用户输入定位表单，且表单必须属于当前模块
            List<Map<String, Object>> forms = formSyncService.listForms();
            Map<String, Object> hitForm = resolveForm(cfg, formCode, formName, forms);
            if (hitForm == null) {
                String other = "";
                String q = formName.trim();
                for (Map<String, Object> f : forms) {
                    String n = s(f.get("name"));
                    String c = s(f.get("formCode"));
                    if ((!q.isEmpty() && (n.contains(q) || q.endsWith(n)))
                            || (!formCode.trim().isEmpty() && formCode.trim().equals(c))) {
                        other = n;
                        break;
                    }
                }
                if (!other.isEmpty()) {
                    return err("拒绝拉取：表单【" + other + "】不属于「" + cfg.name + "」模块，请切换模块或输入正确表单");
                }
                return err("钉钉中未找到匹配的数据表单：" + (q.isEmpty() ? formCode : q));
            }
            formCode = s(hitForm.get("formCode"));
            formName = s(hitForm.get("name"));
            if (!allowed(cfg, formCode, formName)) {
                return err("拒绝拉取：表单【" + formName + "】不属于「" + cfg.name + "」模块，请切换模块或输入正确表单");
            }
            String person = personFilter(rawInput, formName);

            List<Map<String, String>> remote = formSyncService.fetchInstances(formCode, person);
            List<Map<String, Object>> local = loadLocal(module);
            Map<String, Map<String, Object>> byCode = new HashMap<String, Map<String, Object>>();
            Map<String, Map<String, Object>> byName = new HashMap<String, Map<String, Object>>();
            for (Map<String, Object> l : local) {
                String c = normCode(s(l.get(cfg.moduleCodeField)));
                String n = normName(s(l.get("name")));
                if (!c.isEmpty() && !byCode.containsKey(c)) byCode.put(c, l);
                if (!n.isEmpty() && !byName.containsKey(n)) byName.put(n, l);
            }

            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            int same = 0;
            for (Map<String, String> r : remote) {
                Map<String, String> vals = new LinkedHashMap<String, String>();
                for (FieldDef f : cfg.fields) vals.put(f.key, pick(r, f));
                String code = normCode(vals.get(cfg.moduleCodeField));
                String name = normName(vals.get("name"));
                if (code.isEmpty() && name.isEmpty()) continue;

                Map<String, Object> hit = byCode.get(code);
                String action;
                String note = "";
                Map<String, Object> localVals = new HashMap<String, Object>();
                String id = "";
                if (hit != null) {
                    boolean diff = false;
                    for (FieldDef f : cfg.fields) {
                        String lv = s(hit.get(f.key)), rv = s(vals.get(f.key));
                        boolean eq = f.key.equals(cfg.moduleCodeField)
                                ? normCode(lv).equals(normCode(rv))
                                : normName(lv).equals(normName(rv));
                        if (!eq) diff = true;
                        localVals.put(f.key, lv);
                    }
                    if (!diff) { same++; continue; }
                    action = "冲突";
                    id = s(hit.get("id"));
                    note = "编号已存在，字段存在差异";
                } else if (!name.isEmpty() && byName.containsKey(name)) {
                    Map<String, Object> hit2 = byName.get(name);
                    action = "冲突";
                    id = s(hit2.get("id"));
                    note = "名称相同但编号不同，可能为重复数据";
                    for (FieldDef f : cfg.fields) localVals.put(f.key, s(hit2.get(f.key)));
                } else {
                    action = "新增";
                    note = "本地不存在，将新增";
                }

                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", id);
                row.put("action", action);
                row.put("note", note);
                row.put("title", s(r.get("_title")));
                List<Map<String, Object>> fields = new ArrayList<Map<String, Object>>();
                for (FieldDef f : cfg.fields) {
                    Map<String, Object> fm = new LinkedHashMap<String, Object>();
                    fm.put("key", f.key);
                    fm.put("label", f.label);
                    fm.put("remote", s(vals.get(f.key)));
                    fm.put("local", s(localVals.get(f.key)));
                    fields.add(fm);
                }
                row.put("fields", fields);
                rows.add(row);
            }

            Map<String, Object> res = new HashMap<String, Object>();
            res.put("ok", true);
            res.put("module", module);
            res.put("moduleName", cfg.name);
            res.put("formName", formName);
            res.put("person", person);
            res.put("same", same);
            res.put("total", rows.size());
            res.put("rows", rows);
            return res;
        } catch (Exception e) {
            log.error("钉钉拉取预览失败", e);
            return err("拉取预览失败：" + e.getMessage());
        }
    }

    /** 确认写回：仅处理 selected=true 的行；前端可编辑字段值 */
    @PostMapping(value = "/dingTalkSync/apply", produces = "application/json;charset=UTF-8")
    @ResponseBody
    public Object apply(@RequestParam(value = "module", defaultValue = "") String module,
                        @RequestBody String body) {
        ModuleCfg cfg = MODULES.get(module);
        if (cfg == null) return err("未知模块：" + module);
        try {
            JSONArray arr = JSON.parseArray(body);
            if (arr == null || arr.isEmpty()) return err("没有需要导入的数据");
            int inserted = 0, updated = 0, skipped = 0;
            for (int i = 0; i < arr.size(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.getBooleanValue("selected")) { skipped++; continue; }
                String id = s(o.getString("id"));
                Map<String, String> vals = new HashMap<String, String>();
                for (FieldDef f : cfg.fields) vals.put(f.key, s(o.getString(f.key)));
                String code = normCode(vals.get(cfg.moduleCodeField));
                String name = vals.get("name");
                if (code.isEmpty() && (name == null || name.trim().isEmpty())) { skipped++; continue; }

                if ("customer".equals(module)) {
                    NewCustomer c;
                    if (id.isEmpty()) {
                        c = new NewCustomer();
                    } else {
                        c = newCustomerService.findOneById(id, NewCustomer.class);
                        if (c == null) { skipped++; continue; }
                    }
                    c.setWyid(vals.get("wyid"));
                    c.setName(name);
                    if (id.isEmpty()) newCustomerService.insert(c); else newCustomerService.save(c);
                } else if ("pname".equals(module)) {
                    Pname p;
                    if (id.isEmpty()) {
                        p = new Pname();
                    } else {
                        p = pnameService.findOneById(id, Pname.class);
                        if (p == null) { skipped++; continue; }
                    }
                    p.setItemid(vals.get("itemid"));
                    p.setName(name);
                    p.setPm(vals.get("pm"));
                    p.setAssistant(vals.get("assistant"));
                    if (id.isEmpty()) pnameService.insert(p); else pnameService.save(p);
                } else if ("supplier".equals(module)) {
                    Supplier v;
                    if (id.isEmpty()) {
                        v = new Supplier();
                    } else {
                        v = supplierService.findOneById(id, Supplier.class);
                        if (v == null) { skipped++; continue; }
                    }
                    v.setWyid(vals.get("wyid"));
                    v.setName(name);
                    if (id.isEmpty()) supplierService.insert(v); else supplierService.save(v);
                }
                if (id.isEmpty()) inserted++; else updated++;
            }
            Map<String, Object> res = new HashMap<String, Object>();
            res.put("ok", true);
            res.put("inserted", inserted);
            res.put("updated", updated);
            res.put("skipped", skipped);
            res.put("msg", "导入完成：新增 " + inserted + " 条，更新 " + updated + " 条，跳过 " + skipped + " 条");
            return res;
        } catch (Exception e) {
            log.error("钉钉数据导入失败", e);
            return err("导入失败：" + e.getMessage());
        }
    }
}
