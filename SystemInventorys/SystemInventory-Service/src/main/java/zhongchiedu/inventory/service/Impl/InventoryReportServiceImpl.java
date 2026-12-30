package zhongchiedu.inventory.service.Impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.CriteriaDefinition;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import zhongchiedu.inventory.pojo.Area;
import zhongchiedu.inventory.pojo.MonthEndStatistics;
import zhongchiedu.inventory.pojo.PickUpApplication;
import zhongchiedu.inventory.pojo.PreStock;
import zhongchiedu.inventory.pojo.Stock;
import zhongchiedu.inventory.pojo.StockStatistics;
import zhongchiedu.inventory.pojo.Supplier;
import zhongchiedu.inventory.service.AreaService;

/**
 * 首页报表看板与「库存报表」模块的数据服务。
 * 统一口径：区域权限（浦东/奉贤等）+ 禁用供应商全口径排除；数量两位小数、单价保留原值精度、金额两位小数。
 */
@Service
public class InventoryReportServiceImpl {

	private static final Pattern NUMERIC = Pattern.compile("^-?\\d+(\\.\\d+)?$");
	private static final int MAX_STATS_ROWS = 5000;
	private static final int MAX_DISPLAY_ROWS = 1000;

	@Autowired
	private MongoTemplate mongoTemplate;
	@Autowired
	private AreaService areaService;

	// ====================== 通用工具 ======================

	private static BigDecimal toDecimal2(Double v) {
		return v == null ? BigDecimal.ZERO.setScale(2)
				: BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
	}

	private static BigDecimal parsePrice(String s) {
		if (s == null) {
			return null;
		}
		String t = s.trim();
		if (t.isEmpty() || "null".equalsIgnoreCase(t) || "undefined".equalsIgnoreCase(t)
				|| !NUMERIC.matcher(t).matches()) {
			return null;
		}
		return new BigDecimal(t);
	}

	private static BigDecimal normalizePrice(BigDecimal p) {
		return p == null ? BigDecimal.ZERO.setScale(2) : p.stripTrailingZeros();
	}

	private static BigDecimal money(BigDecimal v) {
		return v == null ? BigDecimal.ZERO.setScale(2) : v.setScale(2, RoundingMode.HALF_UP);
	}

	private static BigDecimal lineAmount(StockStatistics st, BigDecimal qty) {
		BigDecimal p = parsePrice(st.getPrice());
		if (p == null && st.getStock() != null) {
			p = parsePrice(st.getStock().getPrice());
		}
		return qty.multiply(p == null ? BigDecimal.ZERO : normalizePrice(p));
	}

	private static String str(Object v) {
		return v == null ? "" : String.valueOf(v);
	}

	private static String nameOf(Object ref) {
		if (ref instanceof Area) {
			return ((Area) ref).getName();
		}
		if (ref instanceof Supplier) {
			return ((Supplier) ref).getName();
		}
		if (ref instanceof Stock) {
			return ((Stock) ref).getName();
		}
		return "";
	}

	private List<ObjectId> authorizedAreaIds(List<String> regionList) {
		if (regionList == null || regionList.isEmpty()) {
			return null;
		}
		List<ObjectId> ids = new ArrayList<>();
		for (String region : regionList) {
			if (region != null && !region.trim().isEmpty()) {
				List raw = this.areaService.findIdsByName(region.trim());
				if (raw != null) {
					ids.addAll(raw);
				}
			}
		}
		return ids;
	}

	private void applyRegion(Query query, List<String> regionList) {
		List<ObjectId> ids = authorizedAreaIds(regionList);
		if (ids != null) {
			query.addCriteria(Criteria.where("area.$id").in(ids));
		}
	}

	private List<ObjectId> disabledSupplierIds() {
		Query q = new Query();
		q.addCriteria(Criteria.where("isDisable").is(true));
		q.addCriteria(Criteria.where("isDelete").is(false));
		List<Supplier> disabled = this.mongoTemplate.find(q, Supplier.class);
		if (disabled == null || disabled.isEmpty()) {
			return Collections.emptyList();
		}
		List<ObjectId> sids = disabled.stream().map(s -> new ObjectId(s.getId())).collect(Collectors.toList());
		Query sq = new Query();
		sq.addCriteria(Criteria.where("supplier.$id").in(sids));
		List<Stock> stocks = this.mongoTemplate.find(sq, Stock.class);
		if (stocks == null || stocks.isEmpty()) {
			return Collections.emptyList();
		}
		return stocks.stream().map(s -> new ObjectId(s.getId())).collect(Collectors.toList());
	}

	/** 统计/预出库：排除 stock.$id 属于禁用供应商的记录；唯一 key 避免与 null-key criteria 冲突 */
	private void excludeDisabledByStockRef(Query query) {
		List<ObjectId> ids = disabledSupplierIds();
		if (!ids.isEmpty()) {
			query.addCriteria(norCriteria("stock.$id", ids, "__reportExcludeDisabledStockRef__"));
		}
	}

	/** 库存主表：排除 supplier.$id 属于禁用供应商的记录 */
	private void excludeDisabledDirect(Query query) {
		Query sq = new Query();
		sq.addCriteria(Criteria.where("isDisable").is(true));
		sq.addCriteria(Criteria.where("isDelete").is(false));
		List<Supplier> disabled = this.mongoTemplate.find(sq, Supplier.class);
		if (disabled == null || disabled.isEmpty()) {
			return;
		}
		List<ObjectId> sids = disabled.stream().map(s -> new ObjectId(s.getId())).collect(Collectors.toList());
		query.addCriteria(norCriteria("supplier.$id", sids, "__reportExcludeDisabledSupplier__"));
	}

	private static CriteriaDefinition norCriteria(final String field, final List<ObjectId> ids, final String key) {
		final Document nor = new Document("$nor",
				Collections.singletonList(new Document(field, new Document("$in", ids))));
		return new CriteriaDefinition() {
			@Override
			public Document getCriteriaObject() {
				return nor;
			}
			@Override
			public String getKey() {
				return key;
			}
		};
	}

	private List<StockStatistics> validStats(Query query, List<String> regionList) {
		query.addCriteria(Criteria.where("revoke").is(false));
		query.addCriteria(Criteria.where("byRevoke").is(false));
		applyRegion(query, regionList);
		excludeDisabledByStockRef(query);
		query.limit(MAX_STATS_ROWS);
		return this.mongoTemplate.find(query, StockStatistics.class);
	}

	private long countStats(Query query, List<String> regionList) {
		query.addCriteria(Criteria.where("revoke").is(false));
		query.addCriteria(Criteria.where("byRevoke").is(false));
		applyRegion(query, regionList);
		excludeDisabledByStockRef(query);
		return this.mongoTemplate.count(query, StockStatistics.class);
	}

	// ====================== 首页看板 ======================

	/** 从 DBRef / Document / Map / String 中取 ObjectId，避免加载实体 */
	private static ObjectId objectIdOf(Object v) {
		if (v == null) {
			return null;
		}
		if (v instanceof ObjectId) {
			return (ObjectId) v;
		}
		Object id = null;
		if (v instanceof com.mongodb.DBRef) {
			id = ((com.mongodb.DBRef) v).getId();
		} else if (v instanceof Map) {
			id = ((Map<?, ?>) v).get("$id");
		} else if (v instanceof String) {
			try {
				return new ObjectId((String) v);
			} catch (Exception e) {
				return null;
			}
		}
		if (id == null) {
			return null;
		}
		if (id instanceof ObjectId) {
			return (ObjectId) id;
		}
		try {
			return new ObjectId(id.toString());
		} catch (Exception e) {
			return null;
		}
	}

	private static Double doubleOf(Object v) {
		if (v == null) {
			return null;
		}
		if (v instanceof Number) {
			return ((Number) v).doubleValue();
		}
		try {
			return Double.valueOf(v.toString().trim());
		} catch (Exception e) {
			return null;
		}
	}

	private static boolean boolOf(Object v, boolean def) {
		return v instanceof Boolean ? (Boolean) v : def;
	}

	private List<ObjectId> disabledSupplierObjectIds() {
		Query q = new Query();
		q.addCriteria(Criteria.where("isDisable").is(true));
		q.addCriteria(Criteria.where("isDelete").is(false));
		List<Supplier> disabled = this.mongoTemplate.find(q, Supplier.class);
		if (disabled == null || disabled.isEmpty()) {
			return Collections.emptyList();
		}
		return disabled.stream().map(s -> new ObjectId(s.getId())).collect(Collectors.toList());
	}

	/** 查禁用供应商名下库存 ID（只取 _id，不加载实体 DBRef） */
	private List<ObjectId> disabledStockIdsOf(List<ObjectId> supplierIds) {
		if (supplierIds == null || supplierIds.isEmpty()) {
			return Collections.emptyList();
		}
		Query q = new Query();
		q.addCriteria(Criteria.where("supplier.$id").in(supplierIds));
		q.fields().include("_id");
		List<Document> stocks = this.mongoTemplate.find(q, Document.class, "stock");
		if (stocks == null || stocks.isEmpty()) {
			return Collections.emptyList();
		}
		List<ObjectId> ids = new ArrayList<>();
		for (Document sd : stocks) {
			ObjectId id = objectIdOf(sd.get("_id"));
			if (id != null) {
				ids.add(id);
			}
		}
		return ids;
	}

	/** 统计集合的公共条件：未撤销 + 区域权限 + 排除禁用供应商 */
	private Query statsRawQuery(List<ObjectId> areaIds, List<ObjectId> disabledStockIds) {
		Query q = new Query();
		q.addCriteria(Criteria.where("revoke").is(false));
		q.addCriteria(Criteria.where("byRevoke").is(false));
		if (areaIds != null) {
			q.addCriteria(Criteria.where("area.$id").in(areaIds));
		}
		if (!disabledStockIds.isEmpty()) {
			q.addCriteria(norCriteria("stock.$id", disabledStockIds, "__homeExcludeDisabledStockRef__"));
		}
		return q;
	}

	/** 库存主表公共条件：未删除 + 区域权限 + 排除禁用供应商 */
	private Query stockRawQuery(List<ObjectId> areaIds, List<ObjectId> disabledSupplierIds) {
		Query q = new Query();
		q.addCriteria(Criteria.where("isDelete").is(false));
		if (areaIds != null) {
			q.addCriteria(Criteria.where("area.$id").in(areaIds));
		}
		if (!disabledSupplierIds.isEmpty()) {
			q.addCriteria(norCriteria("supplier.$id", disabledSupplierIds, "__homeExcludeDisabledSupplier__"));
		}
		return q;
	}

	/** 按月结流水单价缺失时，批量取关联库存单价 */
	private Map<ObjectId, BigDecimal> loadStockPrices(List<Document> statDocs) {
		Set<ObjectId> sids = new HashSet<>();
		for (Document doc : statDocs) {
			if (parsePrice(str(doc.get("price"))) == null) {
				ObjectId sid = objectIdOf(doc.get("stock"));
				if (sid != null) {
					sids.add(sid);
				}
			}
		}
		Map<ObjectId, BigDecimal> prices = new HashMap<>();
		if (sids.isEmpty()) {
			return prices;
		}
		Query q = new Query(Criteria.where("_id").in(new ArrayList<>(sids)));
		q.fields().include("price");
		for (Document sd : this.mongoTemplate.find(q, Document.class, "stock")) {
			BigDecimal p = parsePrice(str(sd.get("price")));
			if (p != null) {
				ObjectId sid = objectIdOf(sd.get("_id"));
				if (sid != null) {
					prices.put(sid, p);
				}
			}
		}
		return prices;
	}

	/**
	 * 首页看板：指标与趋势直接读原始 BSON，避免 StockStatistics 上 12 个 @DBRef
	 * 带来的 N+1 查询；列表只查 6 条实体用于页面展示。
	 */
	public Map<String, Object> homeDashboard(List<String> regionList, String today) {
		Map<String, Object> model = new HashMap<>();
		if (today == null || today.length() < 10) {
			today = java.time.LocalDate.now().toString();
		}
		String day = today.substring(0, 10);
		String monthStart = day.substring(0, 7) + "-01";
		String monthEnd = day + " 23:59:59";

		// 权限范围与禁用供应商每次请求只计算一次
		List<ObjectId> areaIds = authorizedAreaIds(regionList);
		List<ObjectId> disabledSupplierIds = disabledSupplierObjectIds();
		List<ObjectId> disabledStockIds = disabledStockIdsOf(disabledSupplierIds);

		// 今日入库 / 出库（展示 6 条）
		Query todayInQ = statsRawQuery(areaIds, disabledStockIds);
		todayInQ.addCriteria(Criteria.where("inOrOut").is(true));
		todayInQ.addCriteria(Criteria.where("storageTime").regex(day));
		todayInQ.limit(6);
		model.put("in", this.mongoTemplate.find(todayInQ, StockStatistics.class));

		Query todayOutQ = statsRawQuery(areaIds, disabledStockIds);
		todayOutQ.addCriteria(Criteria.where("inOrOut").is(false));
		todayOutQ.addCriteria(Criteria.where("depotTime").regex(day));
		todayOutQ.limit(6);
		model.put("out", this.mongoTemplate.find(todayOutQ, StockStatistics.class));

		// 库存报警：精确计数 + 展示 6 条
		Query lowQ = stockRawQuery(areaIds, disabledSupplierIds);
		lowQ.addCriteria(Criteria.where("inventory").gt(0).lte(3));
		long lowCount = this.mongoTemplate.count(lowQ, "stock");
		lowQ.with(new Sort(new Order(Direction.ASC, "inventory")));
		lowQ.limit(6);
		model.put("low", this.mongoTemplate.find(lowQ, Stock.class));

		// 预入库：精确计数 + 展示 6 条
		Query preQ = new Query();
		preQ.addCriteria(Criteria.where("status").is(1));
		preQ.addCriteria(Criteria.where("isDelete").is(false));
		if (areaIds != null) {
			preQ.addCriteria(Criteria.where("area.$id").in(areaIds));
		}
		long preInCount = this.mongoTemplate.count(preQ, PreStock.class);
		preQ.limit(6);
		model.put("preStocks", this.mongoTemplate.find(preQ, PreStock.class));

		// 预出库：精确计数 + 展示 6 条（口径同原逻辑，不含 revoke 条件）
		Query pickQ = new Query();
		pickQ.addCriteria(Criteria.where("status").is(1));
		pickQ.addCriteria(Criteria.where("isDelete").is(false));
		if (areaIds != null) {
			pickQ.addCriteria(Criteria.where("area.$id").in(areaIds));
		}
		if (!disabledStockIds.isEmpty()) {
			pickQ.addCriteria(norCriteria("stock.$id", disabledStockIds, "__homeExcludeDisabledPickStock__"));
		}
		long preOutCount = this.mongoTemplate.count(pickQ, PickUpApplication.class);
		pickQ.limit(6);
		model.put("pickUpApplication", this.mongoTemplate.find(pickQ, PickUpApplication.class));

		// 本月入库 / 出库数量与金额（原生 BSON，按需补查库存单价）
		Query monthQ = statsRawQuery(areaIds, disabledStockIds);
		monthQ.addCriteria(new Criteria().orOperator(
				Criteria.where("storageTime").gte(monthStart).lte(monthEnd),
				Criteria.where("depotTime").gte(monthStart).lte(monthEnd)));
		monthQ.fields().include("num").include("inOrOut").include("price").include("stock");
		monthQ.limit(MAX_STATS_ROWS);
		List<Document> monthDocs = this.mongoTemplate.find(monthQ, Document.class, "stockStatistics");

		Map<ObjectId, BigDecimal> stockPrices = loadStockPrices(monthDocs);
		BigDecimal monthInQty = BigDecimal.ZERO.setScale(2);
		BigDecimal monthInAmt = BigDecimal.ZERO.setScale(2);
		BigDecimal monthOutQty = BigDecimal.ZERO.setScale(2);
		BigDecimal monthOutAmt = BigDecimal.ZERO.setScale(2);
		for (Document doc : monthDocs) {
			BigDecimal q = toDecimal2(doubleOf(doc.get("num")));
			BigDecimal p = parsePrice(str(doc.get("price")));
			if (p == null) {
				ObjectId sid = objectIdOf(doc.get("stock"));
				p = sid == null ? null : stockPrices.get(sid);
			}
			BigDecimal amt = money(q.multiply(p == null ? BigDecimal.ZERO : normalizePrice(p)));
			if (boolOf(doc.get("inOrOut"), false)) {
				monthInQty = monthInQty.add(q);
				monthInAmt = monthInAmt.add(amt);
			} else {
				monthOutQty = monthOutQty.add(q);
				monthOutAmt = monthOutAmt.add(amt);
			}
		}

		// 当前库存品类数、总数量、总金额（原生 BSON）
		Query stockKpiQ = stockRawQuery(areaIds, disabledSupplierIds);
		stockKpiQ.fields().include("inventory").include("price");
		List<Document> stockDocs = this.mongoTemplate.find(stockKpiQ, Document.class, "stock");
		BigDecimal stockQty = BigDecimal.ZERO.setScale(2);
		BigDecimal stockAmt = BigDecimal.ZERO.setScale(2);
		for (Document sd : stockDocs) {
			BigDecimal q = toDecimal2(doubleOf(sd.get("inventory")));
			BigDecimal p = parsePrice(str(sd.get("price")));
			stockQty = stockQty.add(q);
			stockAmt = stockAmt.add(money(q.multiply(p == null ? BigDecimal.ZERO : normalizePrice(p))));
		}

		// 未签名精确计数（只读 count，不反序列化实体）
		Query unsignQ = statsRawQuery(areaIds, disabledStockIds);
		unsignQ.addCriteria(Criteria.where("inOrOut").is(false));
		unsignQ.addCriteria(Criteria.where("mysign").exists(false));
		long unsignCount = this.mongoTemplate.count(unsignQ, "stockStatistics");

		model.put("kpiStockCount", stockDocs.size());
		model.put("kpiStockQty", stockQty.toPlainString());
		model.put("kpiStockAmount", money(stockAmt).toPlainString());
		model.put("kpiMonthInQty", monthInQty.toPlainString());
		model.put("kpiMonthInAmount", money(monthInAmt).toPlainString());
		model.put("kpiMonthOutQty", monthOutQty.toPlainString());
		model.put("kpiMonthOutAmount", money(monthOutAmt).toPlainString());
		model.put("kpiLowCount", lowCount);
		model.put("kpiPreInCount", preInCount);
		model.put("kpiPreOutCount", preOutCount);
		model.put("kpiUnsignCount", unsignCount);

		// 近 6 个月趋势：仅累加数量，原生 BSON
		List<String> trendMonths = new ArrayList<>();
		List<BigDecimal> trendIn = new ArrayList<>();
		List<BigDecimal> trendOut = new ArrayList<>();
		java.time.LocalDate d = java.time.LocalDate.now().withDayOfMonth(1);
		for (int i = 5; i >= 0; i--) {
			String ym = d.minusMonths(i).toString().substring(0, 7);
			String s = ym + "-01";
			String e = ym + "-31 23:59:59";
			Query q = statsRawQuery(areaIds, disabledStockIds);
			q.addCriteria(new Criteria().orOperator(
					Criteria.where("storageTime").gte(s).lte(e),
					Criteria.where("depotTime").gte(s).lte(e)));
			q.fields().include("num").include("inOrOut");
			q.limit(MAX_STATS_ROWS);
			List<Document> ms = this.mongoTemplate.find(q, Document.class, "stockStatistics");
			BigDecimal inQ = BigDecimal.ZERO.setScale(2);
			BigDecimal outQ = BigDecimal.ZERO.setScale(2);
			for (Document doc : ms) {
				BigDecimal n = toDecimal2(doubleOf(doc.get("num")));
				if (boolOf(doc.get("inOrOut"), false)) {
					inQ = inQ.add(n);
				} else {
					outQ = outQ.add(n);
				}
			}
			trendMonths.add(ym.substring(5) + "月");
			trendIn.add(inQ);
			trendOut.add(outQ);
		}
		BigDecimal maxTrend = BigDecimal.ONE;
		for (int i = 0; i < trendIn.size(); i++) {
			if (trendIn.get(i).compareTo(maxTrend) > 0) {
				maxTrend = trendIn.get(i);
			}
			if (trendOut.get(i).compareTo(maxTrend) > 0) {
				maxTrend = trendOut.get(i);
			}
		}
		List<String> trendInPct = new ArrayList<>();
		List<String> trendOutPct = new ArrayList<>();
		for (int i = 0; i < trendMonths.size(); i++) {
			trendInPct.add(trendIn.get(i).multiply(new BigDecimal("100"))
					.divide(maxTrend, 1, RoundingMode.HALF_UP).toPlainString());
			trendOutPct.add(trendOut.get(i).multiply(new BigDecimal("100"))
					.divide(maxTrend, 1, RoundingMode.HALF_UP).toPlainString());
		}
		model.put("trendMonths", trendMonths);
		model.put("trendIn", trendIn.stream().map(BigDecimal::toPlainString).collect(Collectors.toList()));
		model.put("trendOut", trendOut.stream().map(BigDecimal::toPlainString).collect(Collectors.toList()));
		model.put("trendInPct", trendInPct);
		model.put("trendOutPct", trendOutPct);
		return model;
	}

	private List<StockStatistics> limitStats(Query query, List<String> regionList, int limit) {
		List<StockStatistics> list = validStats(query, regionList);
		return list.subList(0, Math.min(limit, list.size()));
	}

	// ====================== 4 张报表 ======================

	/** type: monthly / ledger / summary / anomaly；返回 title、headers、rows、note */
	public Map<String, Object> reportData(String type, Map<String, String> params, List<String> regionList) {
		Map<String, Object> result = new LinkedHashMap<>();
		String start = param(params, "start");
		String end = param(params, "end");
		String search = param(params, "search");
		List<String> headers;
		List<List<String>> rows;
		if ("ledger".equals(type)) {
			result.put("title", "设备出入库台账");
			headers = Arrays.asList("日期", "类型", "区域", "设备名称", "型号", "数量", "单价", "金额", "项目", "签收人", "签字状态");
			rows = ledgerRows(start, end, search, regionList);
		} else if ("summary".equals(type)) {
			result.put("title", "区域 / 供应商库存汇总");
			headers = Arrays.asList("区域", "供应商", "品类数", "库存总数量", "库存总金额");
			rows = summaryRows(search, regionList);
		} else if ("anomaly".equals(type)) {
			result.put("title", "数据异常清单");
			headers = Arrays.asList("异常类型", "设备名称", "型号", "区域", "数量", "单价", "说明");
			rows = anomalyRows(param(params, "anomalyType"), search, regionList);
		} else {
			result.put("title", "月度收支汇总表");
			headers = Arrays.asList("区域", "设备名称", "型号", "期初数量", "本期入库", "入库金额", "本期出库", "出库金额", "期末数量");
			rows = monthlyRows(start, end, search, regionList);
		}
		result.put("headers", headers);
		result.put("rows", rows);
		result.put("note", "口径：按当前用户区域权限过滤，已排除禁用供应商；数量保留 2 位小数，金额 2 位小数，单价保留原值精度。日期留空默认当月，明细最多显示 1000 行，可缩小日期范围查询更多。");
		return result;
	}

	private static String param(Map<String, String> params, String key) {
		String v = params == null ? null : params.get(key);
		return v == null ? "" : v.trim();
	}

	private Query dateRangeQuery(String start, String end, boolean useOr) {
		Query q = new Query();
		String s = start;
		String e = end;
		if (s.isEmpty() || e.isEmpty()) {
			java.time.LocalDate now = java.time.LocalDate.now();
			s = now.withDayOfMonth(1).toString();
			e = now.toString();
		}
		String endDay = e.length() >= 10 ? e.substring(0, 10) + " 23:59:59" : e + " 23:59:59";
		if (useOr) {
			q.addCriteria(new Criteria().orOperator(
					Criteria.where("storageTime").gte(s).lte(endDay),
					Criteria.where("depotTime").gte(s).lte(endDay)));
		} else {
			q.addCriteria(Criteria.where("depotTime").gte(s).lte(endDay));
		}
		return q;
	}

	private List<List<String>> ledgerRows(String start, String end, String search, List<String> regionList) {
		Query q = dateRangeQuery(start, end, true);
		if (!search.isEmpty()) {
			q.addCriteria(new Criteria().orOperator(
					Criteria.where("stock.name").regex(search),
					Criteria.where("stock.model").regex(search),
					Criteria.where("projectName").regex(search)));
		}
		q.with(new Sort(new Order(Direction.DESC, "depotTime")));
		List<StockStatistics> list = validStats(q, regionList);
		List<List<String>> rows = new ArrayList<>();
		for (StockStatistics st : list) {
			BigDecimal qty = toDecimal2(st.getNum());
			BigDecimal amt = money(lineAmount(st, qty));
			String date = st.isInOrOut() ? str(st.getStorageTime()) : str(st.getDepotTime());
			if (date.length() > 10) {
				date = date.substring(0, 10);
			}
			Stock stock = st.getStock();
			BigDecimal price = parsePrice(st.getPrice());
			if (price == null && stock != null) {
				price = parsePrice(stock.getPrice());
			}
			rows.add(Arrays.asList(
					date,
					st.isInOrOut() ? "入库" : "出库",
					nameOf(st.getArea()),
					stock == null ? "" : str(stock.getName()),
					stock == null ? "" : str(stock.getModel()),
					qty.toPlainString(),
					price == null ? "" : normalizePrice(price).toPlainString(),
					amt.toPlainString(),
					str(st.getProjectName()),
					str(st.getAccepter()),
					st.getMysign() == null ? "未签名" : "已签名"));
		}
		return rows.size() > MAX_DISPLAY_ROWS ? rows.subList(0, MAX_DISPLAY_ROWS) : rows;
	}

	private List<List<String>> summaryRows(String search, List<String> regionList) {
		Query q = new Query();
		q.addCriteria(Criteria.where("isDelete").is(false));
		if (!search.isEmpty()) {
			q.addCriteria(new Criteria().orOperator(
					Criteria.where("name").regex(search),
					Criteria.where("supplier.name").regex(search)));
		}
		applyRegion(q, regionList);
		excludeDisabledDirect(q);
		List<Stock> stocks = this.mongoTemplate.find(q, Stock.class);
		Map<String, List<Stock>> groups = new LinkedHashMap<>();
		for (Stock s : stocks) {
			String key = nameOf(s.getArea()) + "|" + nameOf(s.getSupplier());
			groups.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
		}
		List<List<String>> rows = new ArrayList<>();
		for (Map.Entry<String, List<Stock>> e : groups.entrySet()) {
			String[] parts = e.getKey().split("\\|", 2);
			BigDecimal qty = BigDecimal.ZERO.setScale(2);
			BigDecimal amt = BigDecimal.ZERO.setScale(2);
			for (Stock s : e.getValue()) {
				BigDecimal sq = toDecimal2(s.getInventory());
				BigDecimal p = parsePrice(s.getPrice());
				qty = qty.add(sq);
				amt = amt.add(money(sq.multiply(p == null ? BigDecimal.ZERO : normalizePrice(p))));
			}
			rows.add(Arrays.asList(parts[0], parts.length > 1 ? parts[1] : "",
					String.valueOf(e.getValue().size()), qty.toPlainString(), money(amt).toPlainString()));
		}
		return rows;
	}

	private List<List<String>> monthlyRows(String start, String end, String search, List<String> regionList) {
		Query q = dateRangeQuery(start, end, true);
		if (!search.isEmpty()) {
			q.addCriteria(new Criteria().orOperator(
					Criteria.where("stock.name").regex(search),
					Criteria.where("stock.model").regex(search)));
		}
		List<StockStatistics> stats = validStats(q, regionList);
		Map<String, List<StockStatistics>> byStock = new LinkedHashMap<>();
		for (StockStatistics st : stats) {
			if (st.getStock() == null || st.getStock().getId() == null) {
				continue;
			}
			byStock.computeIfAbsent(st.getStock().getId(), k -> new ArrayList<>()).add(st);
		}
		String openingDate = start.isEmpty() ? java.time.LocalDate.now().withDayOfMonth(1).toString() : start;
		Map<String, Double> opening = new HashMap<>();
		if (!byStock.isEmpty()) {
			Query meQ = new Query();
			meQ.addCriteria(Criteria.where("date").lte(openingDate));
			meQ.addCriteria(Criteria.where("stock.$id").in(
					byStock.keySet().stream().map(ObjectId::new).collect(Collectors.toList())));
			meQ.with(new Sort(new Order(Direction.DESC, "date")));
			meQ.limit(MAX_STATS_ROWS);
			List<MonthEndStatistics> monthEnds = this.mongoTemplate.find(meQ, MonthEndStatistics.class);
			for (MonthEndStatistics me : monthEnds) {
				if (me.getStock() != null && me.getStock().getId() != null && me.getMonthEndStockNum() != null) {
					opening.putIfAbsent(me.getStock().getId(), me.getMonthEndStockNum());
				}
			}
		}
		List<List<String>> rows = new ArrayList<>();
		for (List<StockStatistics> group : byStock.values()) {
			Stock stock = group.get(0).getStock();
			BigDecimal inQ = BigDecimal.ZERO.setScale(2);
			BigDecimal inA = BigDecimal.ZERO.setScale(2);
			BigDecimal outQ = BigDecimal.ZERO.setScale(2);
			BigDecimal outA = BigDecimal.ZERO.setScale(2);
			for (StockStatistics st : group) {
				BigDecimal sq = toDecimal2(st.getNum());
				BigDecimal amt = money(lineAmount(st, sq));
				if (st.isInOrOut()) {
					inQ = inQ.add(sq);
					inA = inA.add(amt);
				} else {
					outQ = outQ.add(sq);
					outA = outA.add(amt);
				}
			}
			BigDecimal op = toDecimal2(opening.get(stock.getId()));
			BigDecimal endQ = op.add(inQ).subtract(outQ);
			rows.add(Arrays.asList(nameOf(stock.getArea()), str(stock.getName()), str(stock.getModel()),
					op.toPlainString(), inQ.toPlainString(), money(inA).toPlainString(),
					outQ.toPlainString(), money(outA).toPlainString(), endQ.toPlainString()));
		}
		return rows.size() > MAX_DISPLAY_ROWS ? rows.subList(0, MAX_DISPLAY_ROWS) : rows;
	}

	private List<List<String>> anomalyRows(String anomalyType, String search, List<String> regionList) {
		Query stockQ = new Query();
		stockQ.addCriteria(Criteria.where("isDelete").is(false));
		applyRegion(stockQ, regionList);
		excludeDisabledDirect(stockQ);
		if (!search.isEmpty()) {
			stockQ.addCriteria(new Criteria().orOperator(
					Criteria.where("name").regex(search),
					Criteria.where("model").regex(search)));
		}
		List<Stock> stocks = this.mongoTemplate.find(stockQ, Stock.class);
		List<List<String>> rows = new ArrayList<>();
		for (Stock s : stocks) {
			String name = str(s.getName());
			BigDecimal qty = toDecimal2(s.getInventory());
			BigDecimal p = parsePrice(s.getPrice());
			if ((anomalyType.isEmpty() || "price".equals(anomalyType))
					&& (p == null || p.compareTo(BigDecimal.ZERO) == 0)
					&& !name.contains("（") && !name.contains("(")) {
				rows.add(Arrays.asList("零/缺单价名称无括号", name, str(s.getModel()), nameOf(s.getArea()),
						qty.toPlainString(), p == null ? "" : p.toPlainString(), "单价为0或缺失且名称未带括号"));
			}
			if ((anomalyType.isEmpty() || "unit".equals(anomalyType)) && s.getUnit() == null) {
				rows.add(Arrays.asList("单位缺失", name, str(s.getModel()), nameOf(s.getArea()),
						qty.toPlainString(), p == null ? "" : p.toPlainString(), "未维护计量单位"));
			}
		}
		if (anomalyType.isEmpty() || "sign".equals(anomalyType)) {
			Query signQ = new Query();
			signQ.addCriteria(Criteria.where("inOrOut").is(false));
			signQ.addCriteria(Criteria.where("mysign").exists(false));
			for (StockStatistics st : validStats(signQ, regionList)) {
				Stock s = st.getStock();
				rows.add(Arrays.asList("出库未签名", s == null ? "" : str(s.getName()),
						s == null ? "" : str(s.getModel()), nameOf(st.getArea()),
						toDecimal2(st.getNum()).toPlainString(), "",
						"出库时间：" + str(st.getDepotTime())));
			}
		}
		return rows.size() > MAX_DISPLAY_ROWS ? rows.subList(0, MAX_DISPLAY_ROWS) : rows;
	}

	/** 生成统一的 Excel 报表 */
	public XSSFWorkbook exportWorkbook(String type, Map<String, String> params, List<String> regionList) {
		Map<String, Object> data = reportData(type, params, regionList);
		XSSFWorkbook wb = new XSSFWorkbook();
		String sheetName = str(data.get("title")).replaceAll("[\\\\/:*?\"\\[\\]]", "_");
		if (sheetName.length() > 31) {
			sheetName = sheetName.substring(0, 31);
		}
		Sheet sheet = wb.createSheet(sheetName.isEmpty() ? "库存报表" : sheetName);
		CellStyle headStyle = wb.createCellStyle();
		Font font = wb.createFont();
		font.setBold(true);
		headStyle.setFont(font);
		@SuppressWarnings("unchecked")
		List<String> headers = (List<String>) data.get("headers");
		@SuppressWarnings("unchecked")
		List<List<String>> rows = (List<List<String>>) data.get("rows");
		Row head = sheet.createRow(0);
		for (int i = 0; i < headers.size(); i++) {
			Cell c = head.createCell(i);
			c.setCellValue(headers.get(i));
			c.setCellStyle(headStyle);
		}
		for (int r = 0; r < rows.size(); r++) {
			Row row = sheet.createRow(r + 1);
			List<String> values = rows.get(r);
			for (int c = 0; c < values.size() && c < headers.size(); c++) {
				row.createCell(c).setCellValue(values.get(c));
			}
		}
		for (int i = 0; i < headers.size(); i++) {
			sheet.autoSizeColumn(i);
		}
		return wb;
	}
}
