package zhongchiedu.inventory.service.Impl;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.poi.hssf.usermodel.HSSFCell;
import org.apache.poi.hssf.usermodel.HSSFCellStyle;
import org.apache.poi.hssf.usermodel.HSSFFont;
import org.apache.poi.hssf.usermodel.HSSFRow;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.bson.types.ObjectId;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;

import lombok.extern.slf4j.Slf4j;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.common.utils.Contents;
import zhongchiedu.common.utils.ExcelReadUtil;
import zhongchiedu.common.utils.FileOperateUtil;
import zhongchiedu.common.utils.MatrixToImageWriter;
import zhongchiedu.framework.pagination.Pagination;
import zhongchiedu.framework.service.GeneralServiceImpl;
import zhongchiedu.general.pojo.MultiMedia;
import zhongchiedu.general.pojo.User;
import zhongchiedu.general.service.MultiMediaService;
import zhongchiedu.inventory.pojo.*;
import zhongchiedu.inventory.service.AreaService;
import zhongchiedu.inventory.service.InventoryRoleService;
import zhongchiedu.inventory.service.PickUpApplicationService;
import zhongchiedu.inventory.service.PreStockService;
import zhongchiedu.inventory.service.QrCodeService;
import zhongchiedu.inventory.service.StockService;
import zhongchiedu.inventory.service.StockStatisticsService;
import zhongchiedu.log.annotation.SystemServiceLog;

@Service
@Slf4j
public class StockServiceImpl extends GeneralServiceImpl<Stock> implements StockService {

	private @Autowired SupplierServiceImpl supplierService;

	private @Autowired UnitServiceImpl unitService;

	private @Autowired SystemClassificationServiceImpl systemClassificationService;

	private @Autowired CategoryServiceImpl categoryService;

	private @Autowired GoodsStorageServiceImpl goodsStorageService;

	private @Autowired BrandServiceImpl brandService;

	private @Autowired AreaService areaService;

	private @Autowired StockStatisticsService stockStatisticsService;

	private @Autowired PreStockService preStockService;

	private @Autowired InventoryRoleService inventoryRoleService;

	private @Autowired PickUpApplicationService pickUpApplicationService;

	@Autowired
	private PnameServiceImpl pnameService;

	@Autowired
	private MultiMediaService multiMediaService;

	@Autowired
	private RedisTemplate redisTemplate;
	@Autowired
	private QrCodeService qrCodeServce;

	@Override
	@SystemServiceLog(description = "编辑库存信息")
	public void saveOrUpdate(Stock stock) {
		if (Common.isNotEmpty(stock)) {
			if (Common.isNotEmpty(stock.getId())) {
				// update
				Stock ed = this.findOneById(stock.getId(), Stock.class);
				stock.setInventory(Math.round(ed.getInventory() * 100) / 100.0);
				stock.setUpdateTime(new Date());
				BeanUtils.copyProperties(stock, ed);
				this.save(stock);
			} else {
				// insert
				// 新增时前端可能回传 id=""；非 null 的空串会让 Mongo 直接写入 _id:""，
				// 后续所有按 id 查询（如统计剩余可领数）都会抛 invalid hexadecimal ObjectId。
				// 统一置 null，交给 Mongo 自动生成 ObjectId。
				stock.setId(null);
				stock.setUpdateTime(new Date());
				stock.setInventory(Math.round(stock.getInventory() * 100) / 100.0);
				this.insert(stock);
			}
		}
	}

	/**
	 * 单个添加时判断是否存在库存
	 * 
	 * @param stock
	 */
	@Override
	public void saveOrExist(Stock stock) {
		if (Common.isNotEmpty(stock)) {
			return;
		} else {
			Stock stock1 = this.findByNameSupplier(stock.getArea().getName(), stock.getName(), stock.getModel(),
					stock.getSupplier().getName());

		}
	}

	@Override
	@SystemServiceLog(description = "获取所有非禁用库存信息")
	public List<Stock> findAllStock(boolean isdisable, String areaId, String searchAgent) {
		Query query = new Query();
		if (Common.isNotEmpty(areaId)) {
			query.addCriteria(Criteria.where("area.$id").is(new ObjectId(areaId)));
		}

		if (Common.isNotEmpty(searchAgent)) {
			query = query.addCriteria(Criteria.where("agent").is(Boolean.valueOf(searchAgent)));
		}
		query.addCriteria(Criteria.where("isDisable").is(isdisable == true ? true : false));
		query.addCriteria(Criteria.where("isDelete").is(false));
		excludeDisabledSupplier(query);

		List<Stock> list = this.find(query, Stock.class);
		List<Stock> rlist = new ArrayList<Stock>();
		list.forEach(s -> {
			Stock stock = new Stock();
			stock.setName(s.getName());
			stock.setModel(s.getModel());
			stock.setId(s.getId());
			stock.setScope(s.getScope());
			stock.setGoodsStorage(s.getGoodsStorage());
			stock.setUnit(s.getUnit());
			stock.setPrice(s.getPrice());
			stock.setInventory(s.getInventory());
			stock.setArea(s.getArea());
			stock.setAgent(s.isAgent());
			rlist.add(stock);
		});

		return rlist;
	}

	private Lock lock = new ReentrantLock();

	@Override
	@SystemServiceLog(description = "删除库存信息")
	public String delete(String id) {
		try {
			lock.lock();
			List<String> ids = Arrays.asList(id.split(","));
			for (String edid : ids) {
				Stock de = this.findOneById(edid, Stock.class);
				de.setIsDelete(true);
				this.save(de);
			}
			return "success";
		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			lock.unlock();
		}
		return "error";
	}

	@Override
	@SystemServiceLog(description = "分页查询库存信息")
	public Pagination<Stock> findpagination(Integer pageNo, Integer pageSize, String search, String searchArea,
			String searchAgent, String ssC) {
		// 分页查询数据
		Pagination<Stock> pagination = null;
		try {
			Query query = new Query();

			if (Common.isNotEmpty(searchArea)) {
				query = query.addCriteria(Criteria.where("area.$id").is(new ObjectId(searchArea)));
			}

			if (Common.isNotEmpty(ssC)) {
				query = query.addCriteria(Criteria.where("systemClassification.$id").is(new ObjectId(ssC)));
			}

			if (Common.isNotEmpty(searchAgent)) {
				query = query.addCriteria(Criteria.where("agent").is(Boolean.valueOf(searchAgent)));
			}

			if (Common.isNotEmpty(search)) {
				query = this.findbySearch(search, query);
			}
			query.addCriteria(Criteria.where("isDelete").is(false));
			excludeDisabledSupplier(query);
			query.with(new Sort(new Order(Direction.DESC, "createTime")));
//			query.with(new Sort(new Order(Direction.DESC, "updateTime")));
//			query.with(new Sort(new Order(Direction.DESC, "inventory"))); 按库存量排序
			pagination = this.findPaginationByQuery(query, pageNo, pageSize, Stock.class);
			if (pagination == null)
				pagination = new Pagination<Stock>();
			return pagination;
		} catch (Exception e) {
			e.printStackTrace();
		}
		return pagination;
	}

	public Pagination<Stock> findpagination(Integer pageNo, Integer pageSize, RequestBo requestBo) {
		Pagination<Stock> pagination = null;
		try {
			Query query = new Query();
			if(requestBo.getStockArea()==null) {
				query.addCriteria(Criteria.where("inventory").is(-999));
				return this.findPaginationByQuery(query, pageNo, pageSize, Stock.class);
			}
			
			if (Common.isNotEmpty(requestBo.getItemNo())) {
				query = query.addCriteria(Criteria.where("itemNo").regex(requestBo.getItemNo(), "i"));
			}
			query = this.findByRequestBo(requestBo, query);
			query.addCriteria(Criteria.where("isDelete").is(false));
			// 默认查询库存量大于0的设备
			if (requestBo.getStockType() == 1 || requestBo.getStockType() == 0) {
				query.addCriteria(Criteria.where("inventory").gt(0));
			} else if (requestBo.getStockType() == 2) {
				query.addCriteria(Criteria.where("inventory").is(0));
			}

			query.with(new Sort(new Order(Direction.DESC, "updateTime")));
			pagination = this.findPaginationByQuery(query, pageNo, pageSize, Stock.class);
			
			if (pagination == null)
				pagination = new Pagination<Stock>();
			return pagination;
		} catch (Exception e) {
			e.printStackTrace();
		}
		return pagination;

	}
	
	
	/**
	 * 获取被禁用供应商的 ObjectId 列表（isDisable=true 且未删除）。
	 * 与列表明细行 th:if="${stock?.supplier?.isDisable == false || stock?.supplier == null}" 口径一致：
	 * 只有供应商被禁用的库存才排除，无供应商的库存保留。
	 */
	private List<ObjectId> disabledSupplierIds() {
		Query sq = new Query();
		sq.addCriteria(Criteria.where("isDisable").is(true));
		sq.addCriteria(Criteria.where("isDelete").is(false));
		List<Supplier> disabled = this.supplierService.find(sq, Supplier.class);
		List<ObjectId> ids = new ArrayList<>();
		if (disabled != null) {
			for (Supplier s : disabled) {
				ids.add(new ObjectId(s.getId()));
			}
		}
		return ids;
	}

	/**
	 * 排除禁用供应商的库存：supplier.$id not in (禁用供应商 id 列表)。
	 * 采用 $nor + $in 形式，避免与查询中已有的 supplier.$id in (...) 条件冲突被覆盖。
	 * 注意：Spring Data MongoDB 2.0.8 的 Query.addCriteria 以 getKey() 去重，
	 * norOperator/andOperator/orOperator 构造的 Criteria 的 key 均为 null，
	 * 一个 Query 只允许存在一个 null-key criteria。此处用自定义 CriteriaDefinition
	 * 提供唯一 key，仅在 getCriteriaObject() 输出 $nor，避免与调用方已有的 $and/$or 冲突。
	 * 挂载后列表明细、合计栏、导出口径天然一致（合计栏基于同一份 datas 求和）。
	 */
	private Query excludeDisabledSupplier(Query query) {
		List<ObjectId> disabledIds = disabledSupplierIds();
		if (!disabledIds.isEmpty()) {
			final org.bson.Document nor = new org.bson.Document("$nor",
					java.util.Collections.singletonList(new org.bson.Document("supplier.$id",
							new org.bson.Document("$in", disabledIds))));
			query.addCriteria(new org.springframework.data.mongodb.core.query.CriteriaDefinition() {
				@Override
				public org.bson.Document getCriteriaObject() {
					return nor;
				}
				@Override
				public String getKey() {
					return "__excludeDisabledSupplier__";
				}
			});
		}
		return query;
	}

	//stockArea  0 所有区域 1 浦东 2 奉贤
	public Query findByRequestBo(RequestBo requestBo, Query query) {
		Criteria ca = new Criteria();
//		query.addCriteria(Criteria.where("isDelete").is(false));
		if (Common.isNotEmpty(requestBo.getName())) {
			query = query.addCriteria(
					Criteria.where("name").regex(Common.escapeExprSpecialWord(requestBo.getName()), "i"));
		}
		if (Common.isNotEmpty(requestBo.getEntryName())) {
			query = query.addCriteria(Criteria.where("entryName")
					.regex(Common.escapeExprSpecialWord(requestBo.getEntryName()), "i"));
		}
		if (Common.isNotEmpty(requestBo.getModel())) {
			query = query.addCriteria(
					Criteria.where("model").regex(Common.escapeExprSpecialWord(requestBo.getModel()), "i"));
		}
		if (Common.isNotEmpty(requestBo.getSsC())) {
			String[] ssCs = requestBo.getSsC().split(",");
			query = query.addCriteria(Criteria.where("systemClassification.$id")
					.in(Arrays.stream(ssCs).map(str -> new ObjectId(str)).collect(Collectors.toList())));
		}
		
		List listsearchAreaId = new ArrayList<>();
		
		if (Common.isNotEmpty(requestBo.getSearchArea())) {
			String[] sas = requestBo.getSearchArea().split(",");
			
			listsearchAreaId = Arrays.stream(sas).map(str-> new ObjectId(str)).collect(Collectors.toList());
			
//			query = query.addCriteria(Criteria.where("area.$id")
//					.in(Arrays.stream(sas).map(str -> new ObjectId(str)).collect(Collectors.toList())));
		}
		
		
		List findIdsByName=new ArrayList<>();
		

		// 获取区域列表
		List<String> stockAreas = requestBo.getStockArea();
		// 非空判断（避免空指针）
		if (stockAreas != null && !stockAreas.isEmpty()) {
		    // 遍历所有区域
		    for (String area : stockAreas) {
		        // 调用服务获取当前区域的ID，并添加到集合中
		        // 假设findIdsByName是List类型，且areaService.findIdsByName返回的也是List
		        findIdsByName.addAll(this.areaService.findIdsByName(area));
		    }
		}
		
//		if(requestBo.getStockArea()!="") {
//			//针对区域的数据
//			switch (requestBo.getStockArea()) {
//			case "浦东":
//				findIdsByName = this.areaService.findIdsByName("浦东");
//				 break;
//			case "奉贤":
//				findIdsByName = this.areaService.findIdsByName("奉贤");
//			default:
//				break;
//			}
//		}
//		listsearchAreaId.addAll(findIdsByName);
		if(listsearchAreaId.size()>0) {
			query = query.addCriteria(Criteria.where("area.$id").in(listsearchAreaId));
		}else if(findIdsByName.size()>0) {
			query = query.addCriteria(Criteria.where("area.$id").in(findIdsByName));
			
		}
		

		if (Common.isNotEmpty(requestBo.getSupplier())) {
			Query squery = new Query();
			squery.addCriteria(Criteria.where("name").regex(requestBo.getSupplier(), "i"));
			List<Supplier> supplierList = this.supplierService.find(squery, Supplier.class);
			if (!supplierList.isEmpty()) {
				ca.orOperator(Criteria.where("supplier.$id").in(supplierList.stream()
						.map(supplier -> new ObjectId(supplier.getId())).collect(Collectors.toList())));
				query.addCriteria(ca);
			}
		}
		// 列表明细、合计栏（基于 datas 求和）、exportTJ/exportTJSplit 共用此方法，统一排除禁用供应商
		excludeDisabledSupplier(query);
		return query;
	}

	@SystemServiceLog(description = "查询库存信息")
	public Query findbySearch(String search, Query query) {
		if (Common.isNotEmpty(search)) {
			List<Object> systemClassification = this.findSystemClassificationIds(search);
			List<Object> brand = this.findBrandIds(search);
			List<Object> goodsStorage = this.findGoodsStorageIds(search);
			List<Object> category = this.findCategoryIds(search);
			List<Object> suppliersId = this.findSuppliersId(search, systemClassification, category, brand);
			Criteria ca = new Criteria();
			query.addCriteria(ca.orOperator(Criteria.where("goodsStorage.$id").in(goodsStorage),
					Criteria.where("supplier.$id").in(suppliersId), Criteria.where("brand.$id").in(brand),
					Criteria.where("name").regex(search, "i"),
					Criteria.where("model").regex(Common.escapeExprSpecialWord(search), "i"),
					Criteria.where("scope").regex(search), Criteria.where("entryName").regex(search),
					Criteria.where("itemNo").regex(search), Criteria.where("projectLeader").regex(search)));
		}

		return query;

	}

	/**
	 * 模糊匹配系统分类的Id
	 * 
	 * @param search
	 * @return
	 */
	@SystemServiceLog(description = "查询系统分类信息")
	public List<Object> findSystemClassificationIds(String search) {
		List<Object> list = new ArrayList<>();
		Query query = new Query();
		query.addCriteria(Criteria.where("name").regex(search));
		query.addCriteria(Criteria.where("isDelete").is(false));
		List<SystemClassification> lists = this.systemClassificationService.find(query, SystemClassification.class);
		for (SystemClassification li : lists) {
			list.add(new ObjectId(li.getId()));
		}
		return list;

	}

	/**
	 * 模糊匹配类目的Id
	 * 
	 * @param search
	 * @return
	 */
	@SystemServiceLog(description = "查询品牌信息")
	public List<Object> findBrandIds(String search) {
		List<Object> list = new ArrayList<>();
		Query query = new Query();
		query.addCriteria(Criteria.where("name").regex(search));
		query.addCriteria(Criteria.where("isDelete").is(false));
		List<Brand> lists = this.brandService.find(query, Brand.class);
		for (Brand li : lists) {
			list.add(new ObjectId(li.getId()));
		}
		return list;
	}

	/**
	 * 模糊匹配货架号的Id
	 * 
	 * @param search
	 * @return
	 */
	@SystemServiceLog(description = "查询货架信息")
	public List<Object> findGoodsStorageIds(String search) {
		List<Object> list = new ArrayList<>();
		Query query = new Query();
		Criteria ca = new Criteria();
		if (search.contains("/")) {
			query.addCriteria(ca.orOperator(Criteria.where("address").regex(search),
					Criteria.where("shelfNumber").is(search.split("/")[0]),
					Criteria.where("shelflevel").is(search.split("/")[1])));
		} else {
			query.addCriteria(ca.orOperator(Criteria.where("address").regex(search),
					Criteria.where("shelfNumber").regex(search), Criteria.where("shelflevel").regex(search)));
		}

		query.addCriteria(Criteria.where("isDelete").is(false));
		List<GoodsStorage> lists = this.goodsStorageService.find(query, GoodsStorage.class);
		for (GoodsStorage li : lists) {
			list.add(new ObjectId(li.getId()));
		}
		return list;
	}

	/**
	 * 模糊匹配品牌的Id
	 * 
	 * @param search
	 * @return
	 */
	@SystemServiceLog(description = "查询类目信息")
	public List<Object> findCategoryIds(String search) {
		List<Object> list = new ArrayList<>();
		Query query = new Query();
		query.addCriteria(Criteria.where("name").regex(search));
		query.addCriteria(Criteria.where("isDelete").is(false));
		List<Category> lists = this.categoryService.find(query, Category.class);
		for (Category li : lists) {
			list.add(new ObjectId(li.getId()));
		}
		return list;
	}

	/**
	 * 模糊匹配查过供应商以及供应商设备信息Id
	 * 
	 * @param search
	 * @return
	 */
	@SystemServiceLog(description = "查询供应商信息")
	public List<Object> findSuppliersId(String search, List<Object> systemClassification, List<Object> categorys,
			List<Object> brands) {
		List<Object> list = new ArrayList<>();
		Query query = new Query();
		Criteria ca = new Criteria();
		query.addCriteria(ca.orOperator(Criteria.where("price").regex(search), Criteria.where("wechat").regex(search),
				Criteria.where("qq").regex(search), Criteria.where("afterSaleService").regex(search),
				Criteria.where("introducer").regex(search), Criteria.where("name").regex(search),
				Criteria.where("address").regex(search), Criteria.where("email").regex(search),
				Criteria.where("contact").regex(search), Criteria.where("contactNumber").regex(search),
				Criteria.where("systemClassification.$id").in(systemClassification),
				Criteria.where("categorys.$id").in(categorys), Criteria.where("brand.$id").in(brands)));

		query.addCriteria(Criteria.where("isDelete").is(false));
		List<Supplier> lists = this.supplierService.find(query, Supplier.class);
		for (Supplier li : lists) {
			list.add(new ObjectId(li.getId()));
		}
		return list;
	}

	@Override
	@SystemServiceLog(description = "根据名称查询库存信息")
	public BasicDataResult ajaxgetRepletes(String name, String areaId, String model, String supplierId) {
		Query query = new Query();

		if (Common.isNotEmpty(name) && Common.isNotEmpty(areaId) && Common.isNotEmpty(supplierId)
				&& Common.isNotEmpty(model)) {
			query.addCriteria(Criteria.where("isDelete").is(false));
			query.addCriteria(Criteria.where("name").is(name));
			query.addCriteria(Criteria.where("area.$id").is(new ObjectId(areaId)));
			query.addCriteria(Criteria.where("supplier.$id").is(new ObjectId(supplierId)));
			query.addCriteria(Criteria.where("model").is(Common.escapeExprSpecialWord(model)));
			Stock stock = this.findOneByQuery(query, Stock.class);
			return stock != null ? BasicDataResult.build(206, "当前供应商信息已经存在，请检查", null) : BasicDataResult.ok();
		}
		return BasicDataResult.ok();
	}

	@Override
	@SystemServiceLog(description = "启用禁用库存信息")
	public BasicDataResult todisable(String id) {

		if (Common.isEmpty(id)) {
			return BasicDataResult.build(400, "无法禁用，请求出现问题，请刷新界面!", null);
		}
		Stock stock = this.findOneById(id, Stock.class);
		if (stock == null) {
			return BasicDataResult.build(400, "无法获取到供应商信息，该用户可能已经被删除", null);
		}
		stock.setIsDisable(stock.getIsDisable().equals(true) ? false : true);
		this.save(stock);

		return BasicDataResult.build(200, stock.getIsDisable().equals(true) ? "禁用成功" : "启用成功", stock.getIsDisable());

	}

	@SystemServiceLog(description = "批量导入库存信息")
	public String BatchImport(File file, int row, HttpSession session) {
		String error = "";
		String[][] resultexcel = null;
		try {
			resultexcel = ExcelReadUtil.readExcel(file, 0);
		} catch (IOException e) {
			e.printStackTrace();
		}
		int rowLength = resultexcel.length;
		ProcessInfo pri = new ProcessInfo();
		pri.allnum = rowLength;
		List<Stock> list = new ArrayList<>();
		for (int i = 1; i < rowLength; i++) {
			Stock importStock = new Stock();

			pri.nownum = i;
			pri.lastnum = rowLength - i;
			session.setAttribute("proInfo", pri);
			int j = 0;
			try {

				Stock stock = null; // 库存信息
				Supplier supplier = null;
				Unit unit = null;
				Brand brand = null;
				SystemClassification ssC = null;
				String areaName = resultexcel[i][j].trim();// 区域名称
				// 通过区域名称查询区域是否存在
				Area getarea = this.areaService.findByName(areaName);
				if (Common.isEmpty(getarea)) {
					error += "<span class='entypo-attention'></span>导入文件过程中，第<b>&nbsp&nbsp" + (i + 1)
							+ "行出现未添加的区域，请手动去修改该条信息或创建区域！&nbsp&nbsp</b></br>";
					continue;
//					return error;
				}
				importStock.setArea(getarea);
				String name = resultexcel[i][j + 1].trim().replaceAll(" ", "");// 设备名称
				if (Common.isEmpty(name)) {
					error += "<span class='entypo-attention'></span>导入文件过程中出现设备名称为空，第<b>&nbsp&nbsp" + (i + 1)
							+ "请手动去修改该条信息！&nbsp&nbsp</b></br>";
					continue;
				}

				importStock.setName(name.replaceAll("/", "^")); // 设备名称

				String model = resultexcel[i][j + 2].trim();
				if (Common.isEmpty(model)) {
					error += "<span class='entypo-attention'></span>导入文件过程中出现设备型号为空，第<b>&nbsp&nbsp" + (i + 1)
							+ "请手动去修改该条信息！&nbsp&nbsp</b></br>";
					continue;
				}
				importStock.setModel(model);// 设备型号

				String brandname = resultexcel[i][j + 3].trim().replaceAll(" ", "");

				if (Common.isNotEmpty(brandname)) {
					// 根据供应商名称查找，看供应商是否存在
					brand = this.brandService.findByName(brandname);
					if (Common.isEmpty(brand)) {
						error += "<span class='entypo-attention'></span>导入文件过程中出现不存在的品牌<b>&nbsp;&nbsp;" + brandname
								+ "&nbsp;&nbsp;</b>，<b>&nbsp&nbsp" + (i + 1)
								+ "已经自动创建该品牌，如有问题 请手动修改！&nbsp&nbsp</b></br>";
						continue;
					}
				}

				importStock.setBrand(brand);

				// 新添加了入库数量
				importStock.setStocknum(Double.valueOf(resultexcel[i][j + 4].trim()));

				String n = resultexcel[i][j + 5].trim().replaceAll(" ", "");
//				String c=resultexcel[i][j + 5];
//				if (Common.isEmpty(n)) {
//					error += "<span class='entypo-attention'></span>导入文件过程中出现价格为空，第<b>&nbsp&nbsp" + (i + 1)
//							+ "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
//					continue;
//				}

				boolean num = Common.isInteger(n);
				if (num) {
					importStock.setPrice(n);// 价格
				} else {
					error += "<span class='entypo-attention'></span>导入文件过程中出现不合法的金额<b>&nbsp;&nbsp;" + n
							+ "&nbsp;&nbsp;</b>，第<b>&nbsp&nbsp" + (i + 1) + "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
					continue;
				}

				String unitName = resultexcel[i][j + 6].trim();
				if (Common.isNotEmpty(unitName)) {
					// 根据供应商名称查找，看供应商是否存在
					unit = this.unitService.findByName(unitName);
				}
				importStock.setUnit(unit);
				String entryName = resultexcel[i][j + 7].trim();
				// 项目名称必须写入 stock.entryName：库存管理列表按该字段展示。
				// 历史版本此行被注释、只设了 @Transient 的 pname（仅给库存统计用，不入库），
				// 导致批量导入的库存记录项目名称永远为空。
				importStock.setEntryName(entryName);
				//用到新项目管理 去匹配项目名称
				Pname pname = null;
				if (Common.isNotEmpty(entryName)) {
					// 根据供应商名称查找，看供应商是否存在
					 pname = pnameService.findByName(entryName);
					if (Common.isEmpty(pname)) {
						error += "<span class='entypo-attention'></span>导入文件过程中出现不存在的项目名称<b>&nbsp;&nbsp;" + entryName
								+ "&nbsp;&nbsp;</b>，请先添加项目能吃，第<b>&nbsp&nbsp" + (i + 1)
								+ "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
						continue;
					}
				} /*
					 * else { error +=
					 * "<span class='entypo-attention'></span>导入文件过程中出现项目名称为空<b>&nbsp;&nbsp;" +
					 * entryName + "&nbsp;&nbsp;</b>，请添加项目名称，第<b>&nbsp&nbsp" + (i + 1) +
					 * "行请手动去修改该条信息！&nbsp&nbsp</b></br>"; continue; }
					 */
				importStock.setPname(pname);

				
				
				importStock.setItemNo(resultexcel[i][j + 8].trim());// 项目编号
				String supplierName = resultexcel[i][j + 9].trim();// 供应商名称

				if (Common.isNotEmpty(supplierName)) {
					// 根据供应商名称查找，看供应商是否存在
					supplier = this.supplierService.findByName(supplierName);
					if (Common.isEmpty(supplier)) {
						error += "<span class='entypo-attention'></span>导入文件过程中出现不存在的供应商<b>&nbsp;&nbsp;" + supplierName
								+ "&nbsp;&nbsp;</b>，请先添加供应商，第<b>&nbsp&nbsp" + (i + 1)
								+ "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
						continue;
					}
				} else {
					error += "<span class='entypo-attention'></span>导入文件过程中出现供应商为空<b>&nbsp;&nbsp;" + supplierName
							+ "&nbsp;&nbsp;</b>，请添加对应供应商，第<b>&nbsp&nbsp" + (i + 1) + "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
					continue;
				}
				importStock.setSupplier(supplier);
				// 新添加 是否代理商品
				String agent = resultexcel[i][j + 10].trim();// 获取是否代理商品
				importStock.setAgent(agent == "是");

				// 添加系统分类
//				String ssCName = resultexcel[i][j + 11].trim();// 系统分类
//				if (Common.isNotEmpty(ssCName)) {
//					// 根据供应商名称查找，看供应商是否存在
//					ssC = this.systemClassificationService.findByName(ssCName);
//					if (Common.isEmpty(supplier)) {
//						error += "<span class='entypo-attention'></span>导入文件过程中出现不存在的系统分类<b>&nbsp;&nbsp;" + ssCName
//								+ "&nbsp;&nbsp;</b>，请先添加系统分类，第<b>&nbsp&nbsp" + (i + 1)
//								+ "请手动去修改该条信息！&nbsp&nbsp</b></br>";
//						continue;
//					}
//				}
//				importStock.setSystemClassification(ssC);

				// 根据供应商名称判断供应商是否存在
//				Supplier getsupplier = this.supplierService.findByName(supplierName);
//
//				if (Common.isEmpty(getsupplier)) {
//					error += "<span class='entypo-attention'></span>导入文件过程中出现不存在的供应商<b>&nbsp;&nbsp;" + supplierName
//							+ "&nbsp;&nbsp;</b>，请先添加供应商，第<b>&nbsp&nbsp" + (i + 1) + "行请手动去修改该条信息！&nbsp&nbsp</b></br>";
//					continue;
//				}

//				stock = this.findByNameSupplier(areaName, name, model, supplierName);

//				 StockStatistics stockStatistics = new StockStatistics();//
//				 stockStatistics.setNum(importStock.getStocknum());//
//			        stockStatistics.setInOrOut(true);//true为入库//
//				if (Common.isNotEmpty(stock)) {
				// 对于已经存在设备执行入库操作
//					 stockStatistics.setStock(stock);//
				// 设备已存在
//					error += "<span class='entypo-attention'></span>导入文件过程中第<b>&nbsp&nbsp" + (i + 1)
//							+ "设备已经存在，设备名称<b>&nbsp;&nbsp;" + stock.getName() + "&nbsp;&nbsp;</b>无需再次导入！&nbsp&nbsp</b></br>";
//					 continue;
//					list.add(importStock);
//				} else {
				// 添加新设备
//					importStock.setUpdateTime(new Date());
//					list.add(importStock);
				// this.insert(importStock);
//					//设备添加完成之后执行入库操作 获取入库数据如果>0
//					if(importStock.getStocknum()>0) {
//						//读取session中的用户    
//				        User user = (User) session.getAttribute(Contents.USER_SESSION);  
//				        StockStatistics stockStatistics = new StockStatistics();
//				        stockStatistics.setNum(importStock.getStocknum());
//				        stockStatistics.setInOrOut(true);//true为入库
//				        stockStatistics.setStock(importStock);
//				        this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);
//					}
//				        stockStatistics.setStock(importStock);//
//				}

				// 2024年6月27日10:01:31 改成从list中拿数据判断在保存
//				//设备添加完成之后执行入库操作 获取入库数据如果>0
//				if(importStock.getStocknum()>0) {
//					//读取session中的用户    
//			        User user = (User) session.getAttribute(Contents.USER_SESSION);  
//			       
//			        this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);
//				}
				list.add(importStock);
				// 捕捉批量导入过程中遇到的错误，记录错误行数继续执行下去
			} catch (Exception e) {
				log.debug("导入文件过程中出现错误第" + (i + 1) + "行出现错误" + e);
				String aa = e.getLocalizedMessage();
				String b = aa.substring(aa.indexOf(":") + 1, aa.length()).replaceAll("\"", "");
				error += "<span class='entypo-attention'></span>导入文件过程中出现错误第<b>&nbsp&nbsp" + (i + 1)
						+ "&nbsp&nbsp</b>行出现错误<b>&nbsp&nbsp" + b + "&nbsp&nbsp</b> 请检查</br> ";
				if ((i + 1) < rowLength) {
					continue;
				}

			}
		}

		if (error == "") {
			User user = (User) session.getAttribute(Contents.USER_SESSION);
			// 逆序
			Collections.reverse(list);
			list.forEach(p -> {
				StockStatistics stockStatistics = new StockStatistics();//
				Stock stock = this.findByNameSupplier(p.getArea().getName(), p.getName(), p.getModel(),
						p.getSupplier().getName());
				if (Common.isNotEmpty(stock)) {
					stockStatistics.setStock(stock);//
//				 设备已存在
//				error += "<span class='entypo-attention'></span>导入文件过程中<b>&nbsp&nbsp设备已经存在，设备名称<b>&nbsp;&nbsp;" + stock.getName() + "&nbsp;&nbsp;</b>无需再次导入！&nbsp&nbsp</b></br>";
				} else {
					this.insert(p);
					stockStatistics.setStock(p);//
				}

				if (p.getStocknum() > 0) {
					stockStatistics.setPrice(p.getPrice());
		                // 2. 设置发布人
		            stockStatistics.setPublisher(user);
		            stockStatistics.setPname(p.getPname());
					stockStatistics.setNum(p.getStocknum());//
					stockStatistics.setInOrOut(true);// true为入库//
					
					// 读取session中的用户
				
					this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);
				}

			});
		}

		log.info(error);
		return error;
	}

	/**
	 * 执行上传文件，返回错误消息
	 */
	@SystemServiceLog(description = "上传库存信息")
	public String upload(HttpServletRequest request, HttpSession session) {
		String error = "";
		try {
			Map<String, Object> map = new HashMap<String, Object>();
			// 别名
			String upname = File.separator + "FileUpload" + File.separator + "category";

			// 可以上传的文件格式
			log.info("准备上传类目数据");
			String filetype[] = { "xls,xlsx" };
			List<Map<String, Object>> result = FileOperateUtil.upload(request, upname, filetype);
			log.info("上传文件成功");
			boolean has = (Boolean) result.get(0).get("hassuffix");

			if (has != false) {
				// 获得上传的xls文件路径
				String path = (String) result.get(0).get("savepath");
				File file = new File(path);
				// 知道导入返回导入结果
				error = this.BatchImport(file, 1, session);
			}
		} catch (Exception e) {
			return e.toString();
		}
		return error;

	}

	/**
	 * 上传进度
	 */
	@Override
	public ProcessInfo findproInfo(HttpServletRequest request) {

		return (ProcessInfo) request.getSession().getAttribute("proInfo");

	}

	/**
	 * 查找区域信息，设备名称，型号是否有冲突
	 */

	@Override
	public Stock findByName(String areaName, String name, String model, String entryName) {
		//Area area = this.areaService.findByName(areaName);

		Query query = new Query();
//		if (Common.isNotEmpty(area.getId())) {
//			query.addCriteria(Criteria.where("area.$id").is(new ObjectId(area.getId())));
//		}

		query.addCriteria(Criteria.where("name").is(name));
		query.addCriteria(Criteria.where("model").is(Common.escapeExprSpecialWord(model)));

		if (Common.isNotEmpty(entryName)) {
			query.addCriteria(Criteria.where("entryName").is(entryName));
		}

		query.addCriteria(Criteria.where("isDelete").is(false));
		Stock stock = this.findOneByQuery(query, Stock.class);
		/*
		 * if(Common.isEmpty(stock)){ Stock ca = new Stock(); ca.setName(name);
		 * this.insert(ca); return ca; }
		 */
		return stock;
	}

	/**
	 * 根据区域，设备名称、型号，供应商
	 */
	@Override
	public Stock findByNameSupplier(String areaName, String name, String model, String supplierName) {
		
		// 获取areaid信息
		Area area = this.areaService.findByName(areaName);
		Supplier supplier = this.supplierService.findByName(supplierName);
		Query query = new Query();
		if (Common.isNotEmpty(area.getId())) {
			query.addCriteria(Criteria.where("area.$id").is(new ObjectId(area.getId())));
		}
		if (Common.isNotEmpty(supplier.getId())) {
			query.addCriteria(Criteria.where("supplier.$id").is(new ObjectId(supplier.getId())));
		}

		query.addCriteria(Criteria.where("name").is(name));
		query.addCriteria(Criteria.where("model").is(model));

		query.addCriteria(Criteria.where("isDelete").is(false));
		Stock stock = this.findOneByQuery(query, Stock.class);
		/*
		 * if(Common.isEmpty(stock)){ Stock ca = new Stock(); ca.setName(name);
		 * this.insert(ca); return ca; }
		 */
		return stock;
	}

	@SystemServiceLog(description = "根据id查询库存信息")
	public BasicDataResult findOneById(String id) {

		List<PickUpApplication> pickUpApplication = this.pickUpApplicationService.findPickUpApplicationsByStockId(id);
		
//		Double ycknum = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((double) 0,
//				Double::sum);
//		Double acnum = pickUpApplication.stream().map(PickUpApplication::getActualIssueQuantity).reduce((double) 0,
//				Double::sum);
		
		Double ycknum = pickUpApplication.stream()
			        // 过滤集合中的null对象
			        .filter(Objects::nonNull)
			        // 映射为数量，并过滤null结果
			        .map(PickUpApplication::getEstimatedIssueQuantity)
			        .filter(Objects::nonNull)
			        // 累加（初始值0.0，避免空流时返回null）
			        .reduce(0.0, Double::sum);
			
		Double acnum = pickUpApplication.stream()
			        .filter(Objects::nonNull)
			        .map(PickUpApplication::getActualIssueQuantity)
			        .filter(Objects::nonNull)
			        .reduce(0.0, Double::sum);
		
		

		Stock getstock = new Stock();
		Stock stock = this.findOneById(id, Stock.class);
		getstock.setName(stock.getName());
		getstock.setInventory(stock.getInventory() - (ycknum - acnum));
		getstock.setDescription(stock.getDescription());
		getstock.setId(stock.getId());

		return Common.isNotEmpty(getstock) ? BasicDataResult.build(200, "查询成功", getstock)
				: BasicDataResult.build(400, "查询失败", null);
	}

	@Override
	@SystemServiceLog(description = "导出库存信息")
	public HSSFWorkbook export(String name, String areaId, String searchAgent) {
		HSSFWorkbook wb = new HSSFWorkbook();

		// 创建sheet
		HSSFSheet sheet = wb.createSheet(name);
		HSSFCellStyle style = createStyle(wb);
		List<String> title = this.title(true);
		this.createHead(sheet, title, style, name);
		this.createTitle(sheet, title, style);
		this.createStock(sheet, title, style, areaId, searchAgent);
		sheet.setDefaultColumnWidth(12);
		sheet.autoSizeColumn(1, true);
		return wb;
	}

	@Override
	@SystemServiceLog(description = "导出库存量总和表")
	public HSSFWorkbook exportTJ(String name, RequestBo bo) {
		HSSFWorkbook wb = new HSSFWorkbook();
		// 创建sheet
		HSSFSheet sheet = wb.createSheet(name);
		HSSFCellStyle style = createStyle(wb);
		List<String> title = this.title(false);
		this.createHead(sheet, title, style, name);
		this.createTitle(sheet, title, style);
		this.createStockTJ(sheet, title, style, bo);
		sheet.setDefaultColumnWidth(12);
		sheet.autoSizeColumn(1, true);
		return wb;
	}

	/**
	 * 导出库存报表（分）：完全复刻"未要求合并之前"的导出结果。
	 * 表头/列与合并版一致，仅分组口径回到原始版本。
	 */
	public HSSFWorkbook exportTJSplit(String name, RequestBo bo) {
		HSSFWorkbook wb = new HSSFWorkbook();
		HSSFSheet sheet = wb.createSheet(name);
		HSSFCellStyle style = createStyle(wb);
		List<String> title = this.title(false);
		this.createHead(sheet, title, style, name);
		this.createTitle(sheet, title, style);
		this.createStockTJSplit(sheet, title, style, bo);
		sheet.setDefaultColumnWidth(12);
		sheet.autoSizeColumn(1, true);
		return wb;
	}

	/**
	 * 创建样式
	 * 
	 * @param wb
	 * @return
	 */
	public HSSFCellStyle createStyle(HSSFWorkbook wb) {

		HSSFCellStyle style = wb.createCellStyle();
		// 设置边框
		style.setBorderTop(HSSFCellStyle.BORDER_THIN);
		style.setBorderBottom(HSSFCellStyle.BORDER_THIN);
		style.setBorderLeft(HSSFCellStyle.BORDER_THIN);
		style.setBorderRight(HSSFCellStyle.BORDER_THIN);
		HSSFFont font = wb.createFont();
		font.setFontName("宋体");
		font.setFontHeightInPoints((short) 9);
		style.setFont(font);
		style.setAlignment(HSSFCellStyle.ALIGN_CENTER); // 水平布局：居
		return style;

	}

	/**
	 * 创建第一行
	 * 
	 * @param sheet
	 */
	public void createHead(HSSFSheet sheet, List<String> title, HSSFCellStyle style, String name) {
		HSSFRow row = sheet.createRow(0);// 初始化excel第一行
		HSSFCell cell = row.createCell(0);
		cell.setCellValue(name);
		cell.setCellStyle(style);
		sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, title.size() - 1));
		for (int a = 1; a < title.size(); a++) {
			cell = row.createCell(a);
			cell.setCellStyle(style);
		}
	}

	/**
	 * 创建第二行 创建所有的title
	 * 
	 * @param sheet
	 */
	public void createTitle(HSSFSheet sheet, List<String> title, HSSFCellStyle style) {
		HSSFRow row = sheet.createRow(1);
		for (int a = 0; a < title.size(); a++) {
			HSSFCell cell = row.createCell(a);
			cell.setCellValue(title.get(a));
			cell.setCellStyle(style);
		}
	}

	/**
	 * 创建第三行 创建数据
	 * 
	 * @param sheet
	 */
	public void createStock(HSSFSheet sheet, List<String> title, HSSFCellStyle style, String areaId,
			String searchAgent) {

		int j = 1;
		// 获取所有的库存
		List<Stock> list = this.findAllStock(false, areaId, searchAgent);

		for (Stock stock : list) {
			// 获取所有的设备
			HSSFRow row = sheet.createRow(j + 1);

			HSSFCell cell = row.createCell(0);
			cell.setCellStyle(style);
			if (stock.getArea() != null) {
				cell.setCellValue(stock.getArea().getName());
			} else {
				cell.setCellValue("");

			}
			cell = row.createCell(1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.getId());

			cell = row.createCell(1 + 1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.getName());

			cell = row.createCell(2 + 1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.getModel());

			cell = row.createCell(3 + 1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.getScope());

			cell = row.createCell(4 + 1);
			cell.setCellStyle(style);
			if (Common.isNotEmpty(stock.getGoodsStorage())) {
				String level = "";
				if (Common.isEmpty(stock.getGoodsStorage().getShelflevel())) {
					level = "/" + stock.getGoodsStorage().getShelflevel();
				}
				cell.setCellValue(stock.getGoodsStorage().getShelfNumber() + level);
			} else {
				cell.setCellValue("-/-");

			}
			cell = row.createCell(5 + 1);
			cell.setCellStyle(style);
			if (Common.isNotEmpty(stock.getUnit())) {
				cell.setCellValue(stock.getUnit().getName());
			} else {
				cell.setCellValue("");
			}

			cell = row.createCell(6 + 1);
			cell.setCellStyle(style);
			if (Common.isNotEmpty(stock.getPrice())) {
				cell.setCellValue(stock.getPrice());
			} else {
				cell.setCellValue("");
			}

			cell = row.createCell(7 + 1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.getInventory());

			cell = row.createCell(8 + 1);
			cell.setCellStyle(style);
			if (Common.isNotEmpty(stock.getInventory()) && Common.isNotEmpty(stock.getPrice())) {
				cell.setCellValue(stock.getInventory() * Double.valueOf(stock.getPrice()));
			} else {
				cell.setCellValue("");
			}

			cell = row.createCell(9 + 1);
			cell.setCellStyle(style);
			cell.setCellValue(stock.isAgent() == true ? "是" : "否");

			j++;
		}

	}

	public void createStockTJ(HSSFSheet sheet, List<String> title, HSSFCellStyle style, RequestBo bo) {

		int j = 1;
		// 获取所有的库存
//		List<Stock> list = this.findAllStock(false, areaId,searchAgent);
		Query query = new Query();
		query = this.findByRequestBo(bo, query);
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.with(new Sort(new Order(Direction.DESC, "createTime")));
		Integer stocktype=bo.getStockType();
		if (stocktype != null) {
			if (stocktype == 1) {
				// 当 stocktype 为 1 时，查询 inventory > 0 的数据
				query.addCriteria(Criteria.where("inventory").gt(0.0));
			} else if (stocktype == 2) {
				// 当 stocktype 为 2 时，查询 inventory = 0 的数据
				query.addCriteria(Criteria.where("inventory").is(0.0));
			}
			// 当 stocktype 为 3 或其他值时，不添加关于 inventory 的查询条件，即查询所有情况
		}
		List<Stock> list = this.find(query, Stock.class);

		Map<String, List<Stock>> stocks = list.stream().collect(Collectors.groupingBy(stock -> fetchGroupKey(stock)));

		for (String key : stocks.keySet()) {
			// 区域+设备名称(去后缀)+型号 相同的记录合并为一行，数量累加（仅跨单价合并）
			if (Common.isNotEmpty(key)) {
				List<Stock> group = stocks.get(key);
				Double sums = group.stream().mapToDouble(Stock::getInventory).sum();
				String[] ss = key.split("<<<");
				String area = ss[0];
				String name = ss[1];
				String model = Common.isNotEmpty(ss[2]) ? ss[2] : "";

				// 合并后单价可能有多值（同区域同名同型号但采购单价不同），用"/"拼接展示
				String price = group.stream()
						.map(s -> Common.isNotEmpty(s.getPrice()) ? s.getPrice() : "")
						.filter(p -> Common.isNotEmpty(p))
						.distinct().collect(Collectors.joining("/"));
				if (Common.isEmpty(price)) price = "";

				String unit = Common.isNotEmpty(group.get(0).getUnit())
						? group.get(0).getUnit().getName()
						: "单位空";

				HSSFRow row = sheet.createRow(j + 1);

				HSSFCell cell = row.createCell(0);
				cell.setCellStyle(style);
				cell.setCellValue(area);

				cell = row.createCell(1);
				cell.setCellStyle(style);
				cell.setCellValue(name);

				cell = row.createCell(2);
				cell.setCellStyle(style);
				cell.setCellValue(model);

				cell = row.createCell(3);
				cell.setCellStyle(style);
				cell.setCellValue(unit);

				cell = row.createCell(4);
				cell.setCellStyle(style);
				cell.setCellValue(sums);

				cell = row.createCell(5);
				cell.setCellStyle(style);
				cell.setCellValue(price);
				j++;
			}
		}

	}

	/**
	 * 根据区域，设备名称和设备型号分组
	 * 
	 * @param stock
	 * @return
	 */
	private String fetchGroupKey(Stock stock) {
		// 合并键：区域 + 设备名称(去后缀) + 型号。
		// 按区域拆开（同名同型号跨区域保留为不同行）；仅在"同区域+同名+同型号、只是单价不同"时合并为一行并累加数量。
		String areaname = (stock.getArea() != null && Common.isNotEmpty(stock.getArea().getName()))
				? stock.getArea().getName() : "";
		String name = Common.isNotEmpty(stock.getName()) ? stock.getName() : "设备名为空";
		// 忽略入库类型后缀，使"正常/退回入库/赠送/退回"的同名同型号记录合并为一行。
		// 后缀可能以全角（）或半角()包围，且含「退回入库」「赠送」「退回」三种形态，统一从末尾剥离（"退货"退款不在范围内，不处理）。
		name = name.replaceAll("\\s*[（(](退回入库|赠送|退回)[）)]\\s*$", "");
		if (Common.isEmpty(name)) name = "设备名为空";
		String model = Common.isNotEmpty(stock.getModel()) ? stock.getModel() : "设备型号为空";
		return areaname + "<<<" + name + "<<<" + model;
	}

	/**
	 * 导出库存报表（分）：合并前的原始分组与展示逻辑。
	 * 分组键 = 区域<<设备名称(原始，保留退回/赠送后缀)<<型号<<单价；
	 * 即同名但单价不同、或带不同后缀的记录各自成行，仅同键记录数量累加。
	 */
	public void createStockTJSplit(HSSFSheet sheet, List<String> title, HSSFCellStyle style, RequestBo bo) {
		int j = 1;
		Query query = new Query();
		query = this.findByRequestBo(bo, query);
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.with(new Sort(new Order(Direction.DESC, "createTime")));
		Integer stocktype = bo.getStockType();
		if (stocktype != null) {
			if (stocktype == 1) {
				query.addCriteria(Criteria.where("inventory").gt(0.0));
			} else if (stocktype == 2) {
				query.addCriteria(Criteria.where("inventory").is(0.0));
			}
		}
		List<Stock> list = this.find(query, Stock.class);

		Map<String, List<Stock>> stocks = list.stream()
				.collect(Collectors.groupingBy(stock -> fetchGroupKeySplit(stock)));

		for (String key : stocks.keySet()) {
			if (Common.isNotEmpty(key)) {
				List<Stock> group = stocks.get(key);
				Double sums = group.stream().mapToDouble(Stock::getInventory).sum();
				String[] ss = key.split("<<");
				String area = ss[0];
				String name = ss[1];
				String model = Common.isNotEmpty(ss[2]) ? ss[2] : "";
				String price = ss.length > 3 ? ss[3] : "";
				String unit = Common.isNotEmpty(group.get(0).getUnit())
						? group.get(0).getUnit().getName()
						: "单位空";

				HSSFRow row = sheet.createRow(j + 1);
				HSSFCell cell = row.createCell(0);
				cell.setCellStyle(style);
				cell.setCellValue(area);
				cell = row.createCell(1);
				cell.setCellStyle(style);
				cell.setCellValue(name);
				cell = row.createCell(2);
				cell.setCellStyle(style);
				cell.setCellValue(model);
				cell = row.createCell(3);
				cell.setCellStyle(style);
				cell.setCellValue(unit);
				cell = row.createCell(4);
				cell.setCellStyle(style);
				cell.setCellValue(sums);
				cell = row.createCell(5);
				cell.setCellStyle(style);
				cell.setCellValue(price);
				j++;
			}
		}
	}

	/**
	 * 合并前的原始分组键：区域<<设备名称(原始)<<型号<<单价
	 */
	private String fetchGroupKeySplit(Stock stock) {
		String areaname = (stock.getArea() != null && Common.isNotEmpty(stock.getArea().getName()))
				? stock.getArea().getName() : "区域空";
		String name = Common.isNotEmpty(stock.getName()) ? stock.getName() : "设备名为空";
		String model = Common.isNotEmpty(stock.getModel()) ? stock.getModel() : "设备型号为空";
		String price = Common.isNotEmpty(stock.getPrice()) ? stock.getPrice() : "单价没填写";
		return areaname + "<<" + name + "<<" + model + "<<" + price;
	}

	/**
	 * 设置title
	 * 
	 * @return
	 */
	public List<String> title(boolean a) {
		List<String> list = new ArrayList<>();
		if (a) {
			list.add("区域");
			list.add("物料代码(*)");
			list.add("设备名称");
			list.add("设备型号");
			list.add("使用范围");
			list.add("货架号/层");
			list.add("计量单位 ");
			list.add("单价");
			list.add("当前库存");
			list.add("总价");
			list.add("代理商品");
		} else {
			list.add("区域");
			list.add("设备名称");
			list.add("设备型号");
			list.add("计量单位");
			list.add("当前库存");
			list.add("单价");
		}
		return list;
	}

	@Override
	@SystemServiceLog(description = "查询低库存量信息")
	public List<Stock> findLowStock(int num) {

		Query query = new Query();
		if (num >= 0) {
			query.addCriteria(Criteria.where("inventory").lte(num));
			query.addCriteria(Criteria.where("isDelete").is(false));
			query.with(new Sort(new Order(Direction.ASC, "inventory")));
			List<Stock> list = this.find(query, Stock.class);
			return list;
		}

		return null;
	}

	@Override
	public Set<String> findProjectNames() {
		Set<String> projects = new HashSet<>();

		Set<String> set = (Set<String>) this.redisTemplate.opsForValue().get("projectNames");
		if (Common.isNotEmpty(set)) {
			return set;
		}
		List<StockStatistics> findAllStockStatics = this.stockStatisticsService.findAllStockStatics();
		for (StockStatistics stocks : findAllStockStatics) {
			if (Common.isNotEmpty(stocks.getProjectName())) {
				projects.add(stocks.getProjectName());
			}
		}
		this.redisTemplate.opsForValue().set("projectNames", projects);
		return projects;
	}

	/***
	 * 预库存入库
	 * 
	 * @param preStock 预库存参数
	 * @param actnum   预库存的实际已经入库的数量
	 */
	@Override
	public void preStockToStock(PreStock preStock, Double actnum) {
		String preStockId = preStock.getId();
		// 防重复入库：原子 CAS 抢占（status 1->9 处理中）。并发下仅一个请求能成功抢占，其余返回 null 被拒；
		// 串行分批入库（上次部分入库后 status 恢复为 1）仍可再次进入，不破坏分批业务。
		Query claimQuery = new Query(Criteria.where("_id").is(preStockId).and("status").is(1));
		Update claimUpdate = new Update().set("status", 9);
		if (this.preStockService.findAndModify(claimQuery, claimUpdate, PreStock.class) == null) {
			throw new RuntimeException("该预入库单正在处理中或已完成，请勿重复提交");
		}
		try {
		String areaId = preStock.getArea().getId();
		String name = preStock.getName();
		String model = preStock.getModel();
		String supperId = preStock.getSupplier().getId();
		// 1.通过区域、设备名称、设备型号,和项目名称 判断设备是否在库存中已经存在
		StockStatistics stockStatistics = new StockStatistics();
		// 字段绑定
		if (Common.isNotEmpty(preStock)) {
			stockStatistics.setUser(preStock.getHandler());// 操作人
			stockStatistics.setPublisher(preStock.getPublisher());
			stockStatistics.setPreStock(true);// 预入库方式入库
			stockStatistics.setInOrOut(true);
			stockStatistics.setPreStockId(preStock.getId());
			stockStatistics.setNum(preStock.getActualReceiptQuantity());// 设置实际入库数量

			if (Common.isNotEmpty(preStock.getPrice())) {
				stockStatistics.setPrice(preStock.getPrice());
			}
			if (Common.isNotEmpty(preStock.getInprice())) {
				stockStatistics.setInprice(preStock.getInprice());// 入库总金额
			}
			if (Common.isNotEmpty(preStock.getEntryName())) { // 库存统计添加项目名称（新）
				Pname pname = this.pnameService.findByName(preStock.getEntryName());
				if (Common.isNotEmpty(pname)) {
					stockStatistics.setPname(pname);
				}
			}
			if (Common.isNotEmpty(preStock.getPurchaseInvoiceNo())) {
				stockStatistics.setPurchaseInvoiceNo(preStock.getPurchaseInvoiceNo());// 采购发票号
			}

			if (Common.isNotEmpty(preStock.getPaymentOrderNo())) {
				stockStatistics.setPaymentOrderNo(preStock.getPaymentOrderNo());// 银行付款日期
			}
			if (Common.isNotEmpty(preStock.getPurchaseInvoiceDate())) {
				stockStatistics.setPurchaseInvoiceDate(preStock.getPurchaseInvoiceDate());// 采购发票到票时间
			}
			if (Common.isNotEmpty(preStock.getItemNo())) {
				stockStatistics.setNewItemNo(preStock.getItemNo());// 采购付款单编码（新）
			}
			if (Common.isNotEmpty(preStock.getDescription())) {
				stockStatistics.setDescription(preStock.getDescription());// 备注
			}
		}
		// 根据同一名字、同一型号、同一供应商、同一区域叠加。
		Stock stock = this.findByAreaNameModel(areaId, name, model, supperId);
//		Stock stock = this.findByNameSupplier(preStock.getArea().getName(),preStock.getName(),preStock.getModel(),preStock.getSupplier().getName());
		if (Common.isNotEmpty(stock)) {
			if (Common.isNotEmpty(preStock.getSystemClassification())
					&& Common.isEmpty(stock.getSystemClassification())) {
				stock.setSystemClassification(preStock.getSystemClassification());
			}
			if(StringUtils.isBlank(stock.getPrice())){
				stock.setPrice(preStock.getPrice());
			}
			this.saveOrUpdate(stock);
		} // 这一步是将库存管理中 分类没设置的库存 设置 为预库存的 分类。

		// 2.如果已经存在 执行入库操作添加库存数量
		if (Common.isNotEmpty(stock)) {
			stockStatistics.setStock(stock);
			// 調用库存统计模块进行入库操作
			this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, preStock.getHandler());
		} else {
			// 3.如果不存在则执行新商品入库
			stock = new Stock();
			stock.setArea(preStock.getArea());
			stock.setName(preStock.getName());
			stock.setModel(preStock.getModel());
			stock.setSystemClassification(preStock.getSystemClassification());
			// stock.setScope(preStock.getScope());
			stock.setGoodsStorage(preStock.getGoodsStorage());
			stock.setPrice(preStock.getPrice());
			stock.setUnit(preStock.getUnit());
			// stock.setMaintenance(preStock.getMaintenance());
			stock.setEntryName(preStock.getEntryName());
			stock.setItemNo(preStock.getItemNo());
			stock.setSupplier(preStock.getSupplier());
			stock.setType("1");// 1电脑端 2手机端 添加
			stock.setPublisher(preStock.getPublisher());
			this.saveOrUpdate(stock);
			// 创建完库存之后在执行入库操作
			stockStatistics.setStock(stock);
			this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, preStock.getHandler());
		}

		// 修改预库存状态
		// 预入库
		Double estimatedInventoryQuantity = preStock.getEstimatedInventoryQuantity();
		// 实际入库=之前入库的加现在入库的
		Double actualReceiptQuantity = actnum + preStock.getActualReceiptQuantity();

//		if (estimatedInventoryQuantity >= actualReceiptQuantity) {
//			preStock.setStatus(2);
//		} else if (estimatedInventoryQuantity > actualReceiptQuantity) {
//			// 预入库>大于实际入库
//			preStock.setStatus(3);// 部分入库
//		} else if (estimatedInventoryQuantity < actualReceiptQuantity) {
//			// 实际入库>预入库
//			preStock.setStatus(4);// 超量入库
//		}
		// 入满判定改为容差比较，避免浮点误差(如0.1+0.2≠0.3)导致记录永远卡在待入库
		if (estimatedInventoryQuantity - actualReceiptQuantity <= 1e-9) {
			// 实际入库量≥预计量(含少量超收)即视为入库完成
			preStock.setStatus(2);
		} else {
			// 部分入库：恢复为待入库，允许下一批次继续入库（同时覆盖 CAS 临时状态 9）
			preStock.setStatus(1);
		}
		preStock.setActualReceiptQuantity(actualReceiptQuantity);
		this.preStockService.saveOrUpdate(preStock);
		} catch (Exception e) {
			// 异常兜底：将处理中状态(9)恢复为待入库(1)，避免单据卡死
			try {
				Query rbQuery = new Query(Criteria.where("_id").is(preStockId).and("status").is(9));
				Update rbUpdate = new Update().set("status", 1);
				this.preStockService.updateFirst(rbQuery, rbUpdate, PreStock.class);
			} catch (Exception ignore) {
			}
			throw new RuntimeException(e);
		}
	}

	@Override
	public Stock findByAreaNameModel(String areaId, String name, String model, String supplieId) {
		Query query = new Query();

		if (Common.isNotEmpty(name)) {
			query.addCriteria(Criteria.where("isDelete").is(false));
			query.addCriteria(Criteria.where("name").is(name));
			if (Common.isNotEmpty(areaId)) {
				query.addCriteria(Criteria.where("area.$id").is(new ObjectId(areaId)));
			}
			if (Common.isNotEmpty(model)) {
				query.addCriteria(Criteria.where("model").is(model));
			}
			if (Common.isNotEmpty(supplieId)) {
				query.addCriteria(Criteria.where("supplier.$id").is(new ObjectId(supplieId)));
			}
			return this.findOneByQuery(query, Stock.class);
		}
		return null;

	}

	@Override
	public BasicDataResult pickUpApplicationToStock(PickUpApplication pickUpApplication) {

		Stock stock = this.findOneById(pickUpApplication.getStock().getId(), Stock.class);
		if (stock == null) {
			return new BasicDataResult().build(400, "未能找到库存商品，出库失败！", null);
		}

//		List<PickUpApplication> pickUpApplicationlist = this.pickUpApplicationService.findPickUpApplicationsByStockId(stock.getId());
//		long ycknum = pickUpApplicationlist.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((long) 0,Long::sum);

		Double inventory = stock.getInventory();// 获取库存数量
		if (inventory <= 0.0) {
			return new BasicDataResult().build(400, "库存数量不足", null);
		}
		Double num = pickUpApplication.getNum();
		if (num > inventory) {
			return new BasicDataResult().build(400, "库存数量不足,剩余库存:" + inventory, null);
		}

		// 1.通过区域、设备名称、设备型号判断设备是否在库存中已经存在
		StockStatistics stockStatistics = new StockStatistics();
		// 字段绑定
		if (Common.isNotEmpty(pickUpApplication)) {
			stockStatistics.setUser(pickUpApplication.getHandler());// 操作人
			stockStatistics.setPublisher(pickUpApplication.getPublisher());
			stockStatistics.setInOrOut(false);
			stockStatistics.setNum(pickUpApplication.getNum());// 设置实际出库数量
			stockStatistics.setProjectName(pickUpApplication.getProjectName());
			stockStatistics.setPersonInCharge(pickUpApplication.getPersonInCharge());
			stockStatistics.setCustomer(pickUpApplication.getCustomer());
			stockStatistics.setNewCustomer(pickUpApplication.getNewCustomer());// 客户
			stockStatistics.setPname(pickUpApplication.getPname());// 项目
			stockStatistics.setDescription(pickUpApplication.getDescription());
			stockStatistics.setAccepter(pickUpApplication.getAccepter());// 领料人
			stockStatistics.setYck(true);
			stockStatistics.setStock(stock);
		}
		// 总出库数量 = 实际出库数量 + num
		Double allNum = (pickUpApplication.getActualIssueQuantity()!=null? pickUpApplication.getActualIssueQuantity():0.0) + pickUpApplication.getNum();
		// 如果总出库数量等于预出库数量 设置状态为2
		if (allNum.equals(pickUpApplication.getEstimatedIssueQuantity())) {
			// 出库完成修改出库状态
			pickUpApplication.setStatus(2);
		} else if (allNum < pickUpApplication.getEstimatedIssueQuantity()) {
			pickUpApplication.setStatus(3);
		}

		pickUpApplication.setActualIssueQuantity(allNum);
		this.pickUpApplicationService.saveOrUpdate(pickUpApplication);
		BasicDataResult res =this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, pickUpApplication.getHandler());


		return res;
	}

	@Value("${qrcode.weburl}")
	private String weburl;
	@Value("${qrcode.height}")
	private int height;
	@Value("${qrcode.width}")
	private int width;
	@Value("${upload.savedir}")
	private String dir;
	@Value("${qrcode.qrcodepath}")
	private String qrcodepath;
	@Value("${qrcode.format}")
	private String format;

	@Override
	public QrCode createStockQrCode(String stockId) {
		Stock stock = null;
		if (Common.isNotEmpty(stockId)) {
			stock = this.findOneById(stockId, Stock.class);
			if (stock.getQrCode() != null) {
				// 判断二维码是否存在，不存在则重新创建
				String downLoadPath = stock.getQrCode().getQrcode().getDir()
						+ stock.getQrCode().getQrcode().getSavePath() + stock.getQrCode().getQrcode().getOriginalName();
				File f = new File(downLoadPath);
				if (!f.exists()) {
					stock.setQrCode(null);
				}
			}

		}
		if (stock == null) {
			return null;
		}

		QrCode qrcode = null;
		if (stock.getQrCode() == null) {
			qrcode = new QrCode();
			try {
				Hashtable<EncodeHintType, String> hints = new Hashtable<EncodeHintType, String>();
				hints.put(EncodeHintType.CHARACTER_SET, "utf-8"); // 内容所使用字符集编码
				String urlpath = "wechat/cargoFromStorage/" + stockId;
				String url = weburl + urlpath;
				BitMatrix bitMatrix = new MultiFormatWriter().encode(url, BarcodeFormat.QR_CODE, width, height, hints);
				// 生成二维码
				String path = dir + qrcodepath + File.separator;
				Common.checkPathAndMkdirs(path);
				String fn = (stock.getName() + stock.getModel()).replace("\\", "").replace("/", "").replace("*", "x")
						.replace(":", "").replace("\"", "").replace("|", "").replace("<", "").replace(">", "");
				File outputFile = new File(path + fn + stock.getId() + ".png");
				MatrixToImageWriter.writeToFile(bitMatrix, format, outputFile);
				// 保存图片信息
				MultiMedia saveQrCode = this.multiMediaService.saveQrCode(outputFile, dir, qrcodepath, "PHOTO");
				qrcode.setQrcode(saveQrCode);
				qrcode.setPath(urlpath);
//				qrcode.setStock(stock);
				qrcode.setName(stock.getName());
				qrcode.setType("STOCK");
				this.qrCodeServce.insert(qrcode);
				stock.setQrCode(qrcode);
				this.save(stock);
			} catch (WriterException | IOException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		}

		return stock.getQrCode();
	}

	@Override
	public List<Stock> findStockByIds(String id) {

		Query query = new Query();
		String[] split = id.split(",");
		List<String> array = Arrays.asList(split);
		array.forEach(s -> {
			this.createStockQrCode(s);
		});

		query.addCriteria(Criteria.where("_id").in(array));
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		return this.find(query, Stock.class);

	}

	@Override
	public List<Stock> findStocksByIds(List ids) {
		Query query = new Query();
		query.addCriteria(Criteria.where("_id").in(ids));
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		return this.find(query, Stock.class);
	}

	@Override
	public void copyStock(String id, HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);

		Stock ed = this.findOneById(id, Stock.class);

		if (ed != null) {
			ed.setCreateDate(new Date().toString());
			ed.setCreateTime(new Date());
			ed.setId(null);
			ed.setQrCode(null);
			ed.setInventory(0.0);
			ed.setUpdateTime(new Date());
			ed.setPublisher(user);// 发布人
			Stock stock = new Stock();
			BeanUtils.copyProperties(ed, stock);
			this.insert(stock);
		}

	}

	@Override
	public void updateItemNo(String ids, String itemNo) {
		List<String> array = Arrays.asList(ids.split(","));

		for (String id : array) {
			Stock stock = this.findOneById(id, Stock.class);
			stock.setItemNo(itemNo);
			this.save(stock);
		}

	}

	@Override
	public List<Stock> findStockByType(String type) {
		Query query = new Query();
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		if ("1".equals(type)) {
			// 获取所有二维码
		} else if ("2".equals(type)) {
			query.addCriteria(Criteria.where("inventory").gt(0.0));
		}

		List<Stock> list = this.find(query, Stock.class);

		list.forEach(s -> {
			this.createStockQrCode(s.getId());
		});

		return list;

	}

	@Override
	public List<Stock> findAllStock() {
		Query query = new Query();
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		query.addCriteria(Criteria.where("inventory").gt(0.0));
		return this.find(query, Stock.class);
	}

	@Override
	public List<ObjectId> findByModelName(String model) {
		
		Query query = new Query();
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		if(Common.isNotEmpty(model)) {
			query.addCriteria(Criteria.where("model").regex(model));
		}
		
		 return this.find(query, Stock.class)
	               .stream()
	               .map(Stock::getId)
	               .map(ObjectId::new)  // 将String ID转换为ObjectId
	               .collect(Collectors.toList());
		
	}

	@Override
	public List<ObjectId> findByStockName(String searchStock) {
		Query query = new Query();
		query.addCriteria(Criteria.where("isDelete").is(false));
		query.addCriteria(Criteria.where("isDisable").is(false));
		if(Common.isNotEmpty(searchStock)) {
			query.addCriteria(Criteria.where("name").regex(searchStock));
		}
		 return this.find(query, Stock.class)
	               .stream()
	               .map(Stock::getId)
	               .map(ObjectId::new)  // 将String ID转换为ObjectId
	               .collect(Collectors.toList());
		
	}
}
