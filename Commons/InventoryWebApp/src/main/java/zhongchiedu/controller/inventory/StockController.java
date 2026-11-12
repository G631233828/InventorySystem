package zhongchiedu.controller.inventory;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.collections4.map.HashedMap;
import org.apache.commons.lang.StringUtils;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.util.SystemOutLogger;
import org.apache.shiro.authz.annotation.Logical;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.extern.slf4j.Slf4j;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.common.utils.Contents;
import zhongchiedu.common.utils.FileOperateUtil;
import zhongchiedu.common.utils.ZipCompress;
import zhongchiedu.framework.pagination.Pagination;
import zhongchiedu.general.pojo.User;
import zhongchiedu.inventory.pojo.*;
import zhongchiedu.inventory.service.PickUpApplicationService;
import zhongchiedu.inventory.service.Impl.*;
import zhongchiedu.log.annotation.SystemControllerLog;

/**
 * 设备
 * 
 * @author fliay
 *
 */
@Controller
@Slf4j
public class StockController {

	private @Autowired StockServiceImpl stockService;

	private @Autowired ColumnServiceImpl columnService;

	private @Autowired GoodsStorageServiceImpl goodsStorageService;

	private @Autowired SupplierServiceImpl supplierService;

	private @Autowired UnitServiceImpl unitService;

	private @Autowired AreaServiceImpl areaService;

	private @Autowired BrandServiceImpl brandService;

	private @Autowired SystemClassificationServiceImpl ssCService;

	private @Autowired PickUpApplicationService pickUpApplicationService;

	@Autowired
	private NewCustomerServiceImpl newCustomerService;

	@Autowired
	private PnameServiceImpl pnameService;

	@GetMapping("stocks")
	@RequiresPermissions(value = "stock:list")
	@SystemControllerLog(description = "查询所有库存管理")
	public String list(@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
			@RequestParam(value = "pageSize", defaultValue = "50") Integer pageSize, HttpSession session,
			@ModelAttribute("errorImport") String errorImport,
			@RequestParam(value = "search", defaultValue = "") String search,
//			@RequestParam(value = "searchArea", defaultValue = "") String searchArea,
			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
			@RequestParam(value = "stockType", defaultValue = "1") Integer stockType,
//			@RequestParam(value = "ssC", defaultValue = "") String ssC,
			@ModelAttribute RequestBo requestBo) throws JsonProcessingException {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
//		List<String> regionList = user.getRegion();
//		
//		// 区域
//		List<Area> areas = this.areaService.findAllArea(false);
//		List<Area> matchedAreas = new ArrayList<>();
//		
//		
//		if (regionList != null && !regionList.isEmpty() && areas != null) {
//		    // 转为HashSet提升查找效率
//		    Set<String> regionSet = new HashSet<>(regionList);
//		    for (Area area : areas) {
//		        if (area.getName() != null && regionSet.contains(area.getName())) {
//		            matchedAreas.add(area);
//		        }
//		    }
//		}
		List<String> regionList = user.getRegion();
		List<Area> areas = this.areaService.findAllArea(false);
		List<Area> matchedAreas = new ArrayList<>();

		// 非空判断：避免空指针异常
		if (regionList != null && !regionList.isEmpty() && areas != null && !areas.isEmpty()) {
		    // 遍历所有区域
		    for (Area area : areas) {
		        String areaName = area.getName();
		        // 跳过名称为null的区域
		        if (areaName == null) {
		            continue;
		        }
		        // 检查当前区域名称是否包含regionList中的任意一个前缀
		        boolean isMatched = regionList.stream()
		                // 过滤掉region为null的情况（避免空指针）
		                .filter(region -> region != null)
		                // 判断区域名称是否包含当前region
		                .anyMatch(region -> areaName.contains(region));
		        
		        // 如果匹配到，加入结果集
		        if (isMatched) {
		            matchedAreas.add(area);
		        }
		    }
		}

		// 后续使用 matchedAreas 处理结果

		// 后续可使用 matchedAreas 处理匹配结果
		model.addAttribute("areas", matchedAreas);
		
		
		List<NewCustomer> customers = this.newCustomerService.findAllCustomer(false);
		model.addAttribute("customers", customers);
		List<Pname> pnames = this.pnameService.findAllName(false);
		model.addAttribute("pnames", pnames);
		ObjectMapper objectMapper = new ObjectMapper();
		String jsonString = objectMapper.writeValueAsString(requestBo);
		model.addAttribute("Bo", jsonString);
		model.addAttribute("requestBo", requestBo);
		List<SystemClassification> ssCs = this.ssCService.findAllSystemClassification(false);
		model.addAttribute("ssCs", ssCs);

		model.addAttribute("errorImport", errorImport);
//		Pagination<Stock> pagination = this.stockService.findpagination(pageNo, pageSize, search, searchArea,searchAgent,ssC);
		// 假设 user.getRegion() 返回的是 List<String>
		if (regionList != null && !regionList.isEmpty()) {
		    // 用逗号拼接列表元素为字符串（例如：["浦东", "奉贤"] → "浦东,奉贤"）
		   // String searchArea = String.join(",", regionList);
		    requestBo.setStockArea(regionList);
		} else {
		    // 处理空列表的情况（如赋值空字符串）
		    requestBo.setStockArea(null);
		}
		
		
		Pagination<Stock> pagination = this.stockService.findpagination(pageNo, pageSize, requestBo);

		List<Stock> datas = pagination.getDatas();

		datas.stream().map(stock -> {
			List<PickUpApplication> pickUpApplication = this.pickUpApplicationService
					.findPickUpApplicationsByStockId(stock.getId());
		
//			Double num = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((double) 0,
//					Double::sum);
//			Double acnum = pickUpApplication.stream().map(PickUpApplication::getActualIssueQuantity).reduce((double) 0,
//					Double::sum);
			// 计算预计数量总和（过滤null元素和null结果）
			Double num = pickUpApplication.stream()
			        // 过滤集合中的null对象
			        .filter(Objects::nonNull)
			        // 映射为数量，并过滤null结果
			        .map(PickUpApplication::getEstimatedIssueQuantity)
			        .filter(Objects::nonNull)
			        // 累加（初始值0.0，避免空流时返回null）
			        .reduce(0.0, Double::sum);

			// 计算实际数量总和（同理）
			Double acnum = pickUpApplication.stream()
			        .filter(Objects::nonNull)
			        .map(PickUpApplication::getActualIssueQuantity)
			        .filter(Objects::nonNull)
			        .reduce(0.0, Double::sum);
			stock.setRemainingNum(stock.getInventory() - (num - acnum));
			return stock;
		}).collect(Collectors.toList());

		model.addAttribute("pageList", pagination);
	
		List<String> listColums = this.columnService.findColumns("stock", user.getId());
		model.addAttribute("listColums", listColums);

		session.setAttribute("pageNo", pageNo);
		session.setAttribute("pageSize", pageSize);
		session.setAttribute("search", search);
		session.setAttribute("stockType", requestBo.getStockType());
		session.setAttribute("stockArea", requestBo.getStockArea());
//		session.setAttribute("searchArea", searchArea);
		session.setAttribute("searchAgent", searchAgent);
//		session.setAttribute("ssC",ssC);

		model.addAttribute("pageSize", pageSize);
		model.addAttribute("search", search);
//		model.addAttribute("searchArea", searchArea);
		model.addAttribute("searchAgent", searchAgent);
//		model.addAttribute("ssC",ssC);
		return "admin/stock/list";
	}

//	@GetMapping("prestock")
//	@RequiresPermissions(value = "stock:list")
//	@SystemControllerLog(description = "查询所有预库存管理")
//	public String prestock(@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
//			@RequestParam(value = "pageSize", defaultValue = "20") Integer pageSize, HttpSession session) {
//
//		Pagination<Stock> pagination = this.stockService.findEstimeate(pageNo, pageSize);
//
//		model.addAttribute("pageList", pagination);
//		return "admin/stock/preStock";
//	}

	/**
	 * 跳转到添加页面
	 */
	@GetMapping("/stock")
	@RequiresPermissions(value = "stock:add")
	public String addPage(Model model) {
//		// 所有货架
//		List<GoodsStorage> list = this.goodsStorageService.findAllGoodsStorage(false);
//		model.addAttribute("goodsStorages", list);
		// 所有供应商
		List<Supplier> syslist = this.supplierService.findAllSupplier(false);
		model.addAttribute("suppliers", syslist);
		// 获取所有品牌
		List<Brand> brands = this.brandService.findAllBrand(false);
		model.addAttribute("brands", brands);
		// 区域
		List<Area> areas = this.areaService.findAllArea(false);
		model.addAttribute("areas", areas);
		// 计量单位
		List<Unit> listUnits = this.unitService.findAllUnit(false);
		model.addAttribute("units", listUnits);

		List<SystemClassification> ssCs = this.ssCService.findAllSystemClassification(false);
		model.addAttribute("ssCs", ssCs);
		
		List<Pname> pnames = this.pnameService.findAllName(false);
		model.addAttribute("pnames", pnames);

		return "admin/stock/add";
	}

//	/**
//	 * 跳转到预库存添加页面
//	 */
//	@GetMapping("/stockestimate")
//	@RequiresPermissions(value = "stock:add")
//	public String addEstimatePage(Model model) {
//		// 所有供应商
//		List<Supplier> syslist = this.supplierService.findAllSupplier(false);
//		model.addAttribute("suppliers", syslist);
//		// 区域
//		List<Area> areas = this.areaService.findAllArea(false);
//		model.addAttribute("areas", areas);
//		// 计量单位
//		List<Unit> listUnits = this.unitService.findAllUnit(false);
//		model.addAttribute("units", listUnits);
//		return "admin/stock/preStockAdd";
//	}

	/**
	 * 跳转到预库存添加页面
	 */
//	@GetMapping("/stockestimate{id}")
//	@RequiresPermissions(value = "stock:add")
//	public String editEstimatePage(Model model, @PathVariable String id) {
//		// 所有供应商
//		List<Supplier> syslist = this.supplierService.findAllSupplier(false);
//		model.addAttribute("suppliers", syslist);
//		// 区域
//		List<Area> areas = this.areaService.findAllArea(false);
//		model.addAttribute("areas", areas);
//		Stock stock = this.stockService.findOneById(id, Stock.class);
//		model.addAttribute("stock", stock);
//		// 计量单位
//		List<Unit> listUnits = this.unitService.findAllUnit(false);
//		model.addAttribute("units", listUnits);
//		return "admin/stock/preStockAdd";
//	}

	@PostMapping("/stock")
	@RequiresPermissions(value = "stock:add")
	@SystemControllerLog(description = "添加设备")
	public String addUser(@ModelAttribute("stock") Stock stock, HttpSession session, RedirectAttributes attr)

			throws UnsupportedEncodingException {
		// 入库校验：单价为零(或为空)时，设备名称必须带括号（）以区分有单价的同类产品
		String priceCheck = checkPriceZeroRequiresBracket(stock.getPrice(), stock.getName());
		if (priceCheck != null) {
			attr.addFlashAttribute("errorMsg", priceCheck);
			attr.addFlashAttribute("stock", stock);
			return "redirect:/stock";
		}
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		stock.setPublisher(user);// 发布人
		this.stockService.saveOrUpdate(stock);
		Integer pageNo = (Integer) session.getAttribute("pageNo");
		Integer pageSize = (Integer) session.getAttribute("pageSize");
		String search = (String) session.getAttribute("search");
		String searchArea = (String) session.getAttribute("searchArea");
		String ssC = (String) session.getAttribute("ssC");
		return "redirect:/stocks?pageNo=" + pageNo + "&pageSize=" + pageSize + "&search="
				+ URLEncoder.encode(search, "UTF-8") + "&searchArea=" + searchArea + "&ssC=" + ssC;

	}

	@GetMapping("/copyStock")
	@RequiresPermissions(value = "stock:copy")
	@SystemControllerLog(description = "复制设备")
	public String addUser(String id, HttpSession session) throws UnsupportedEncodingException {

		this.stockService.copyStock(id, session);

		Integer pageNo = (Integer) session.getAttribute("pageNo");
		Integer pageSize = (Integer) session.getAttribute("pageSize");
		String search = (String) session.getAttribute("search");
		String searchArea = (String) session.getAttribute("searchArea");
		String ssC = (String) session.getAttribute("ssC");

		return "redirect:/stocks?pageNo=" + pageNo + "&pageSize=" + pageSize + "&search="
				+ URLEncoder.encode(search, "UTF-8") + "&searchArea=" + searchArea + "&ssC=" + ssC;

	}

	@PutMapping("/stock")
	@RequiresPermissions(value = "stock:edit")
	@SystemControllerLog(description = "修改设备")
	public String edit(@ModelAttribute("stock") Stock stock, HttpSession session, RedirectAttributes attr) throws UnsupportedEncodingException {
		// 入库校验：单价为零(或为空)时，设备名称必须带括号（）以区分有单价的同类产品
		String priceCheck = checkPriceZeroRequiresBracket(stock.getPrice(), stock.getName());
		if (priceCheck != null) {
			attr.addFlashAttribute("errorMsg", priceCheck);
			attr.addFlashAttribute("stock", stock);
			return "redirect:/stock" + (stock.getId() != null ? stock.getId() : "");
		}
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		stock.setPublisher(user);// 发布人
		Integer pageNo = (Integer) session.getAttribute("pageNo");
		Integer pageSize = (Integer) session.getAttribute("pageSize");
		String search = (String) session.getAttribute("search");
		String searchArea = (String) session.getAttribute("searchArea");
		String ssC = (String) session.getAttribute("ssC");

		this.stockService.saveOrUpdate(stock);

		return "redirect:/stocks?pageNo=" + pageNo + "&pageSize=" + pageSize + "&search="
				+ URLEncoder.encode(search, "UTF-8") + "&searchArea=" + searchArea + "&ssC=" + ssC;

	}

	/**
	 * 跳转到编辑界面
	 * 
	 * @return
	 */
	@GetMapping("/stock{id}")
	@RequiresPermissions(value = "stock:edit")
	@SystemControllerLog(description = "编辑设备")
	public String toeditPage(@PathVariable("id") String id, Model model) {
		Stock stock = this.stockService.findOneById(id, Stock.class);
		model.addAttribute("stock", stock);
		if (Common.isNotEmpty(stock.getArea())) {
			// 所有货架
			List<GoodsStorage> list = this.goodsStorageService.findAllGoodsStorage(false, stock.getArea().getId());
			model.addAttribute("goodsStorages", list);
		}
		// 所有供应商
		List<Supplier> syslist = this.supplierService.findAllSupplier(false);
		model.addAttribute("suppliers", syslist);
		// 获取所有品牌
		List<Brand> brands = this.brandService.findAllBrand(false);
		model.addAttribute("brands", brands);

		List<SystemClassification> ssCs = this.ssCService.findAllSystemClassification(false);
		model.addAttribute("ssCs", ssCs);
		// 区域
		List<Area> areas = this.areaService.findAllArea(false);
		model.addAttribute("areas", areas);
		// 计量单位
		List<Unit> listUnits = this.unitService.findAllUnit(false);
		model.addAttribute("units", listUnits);
//		model.addAttribute("isestimate", false);// 预入库存标记
		return "admin/stock/add";

	}

	@RequestMapping("/stock/clearSearch")
//	@RequiresPermissions(value = "projectStock:delete")
	public String clearSearch(HttpSession session) {
		session.removeAttribute("pageNo");
		session.removeAttribute("pageSize");
		session.removeAttribute("search");
		session.removeAttribute("searchArea");
		return "redirect:/stocks";

	}

	@DeleteMapping("/stock/{id}")
	@RequiresPermissions(value = "stock:delete")
	@SystemControllerLog(description = "删除设备")
	public String delete(@PathVariable("id") String id, HttpSession session) throws UnsupportedEncodingException {
		Integer pageNo = (Integer) session.getAttribute("pageNo");
		Integer pageSize = (Integer) session.getAttribute("pageSize");
		String search = (String) session.getAttribute("search");
		String searchArea = (String) session.getAttribute("searchArea");
		log.info("删除设备" + id);
		this.stockService.delete(id);
		log.info("删除设备" + id + "成功");
		String ssC = (String) session.getAttribute("ssC");

		return "redirect:/stocks?pageNo=" + pageNo + "&pageSize=" + pageSize + "&search="
				+ URLEncoder.encode(search, "UTF-8") + "&searchArea=" + searchArea + "&ssC=" + ssC;
	}

	/**
	 * 通过ajax获取是否存在重复账号的信息
	 * 
	 * @param printWriter
	 * @param session
	 * @param response
	 */
	@RequestMapping(value = "/stock/ajaxgetRepletes", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult ajaxgetRepletes(@RequestParam(value = "name", defaultValue = "") String name,
			@RequestParam(value = "areaId", defaultValue = "") String areaId,
			@RequestParam(value = "supplierId", defaultValue = "") String supplierId,
			@RequestParam(value = "model", defaultValue = "") String model) {
		return this.stockService.ajaxgetRepletes(name, areaId, model, supplierId);
	}

	/**
	 * 根据选择的目录获取菜单
	 * 
	 * @param parentId
	 * @return
	 */
	@RequestMapping(value = "/getStorages", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult getparentmenu(@RequestParam(value = "areaId", defaultValue = "") String areaId) {

		List<GoodsStorage> list = this.goodsStorageService.findStorages(areaId);

		return list != null ? BasicDataResult.build(200, "success", list) : BasicDataResult.build(400, "error", null);
	}

	@RequestMapping(value = "/stock/disable", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult toDisable(@RequestParam(value = "id", defaultValue = "") String id) {
		return this.stockService.todisable(id);
	}

	/**
	 * 模版下载
	 * 
	 * @param request
	 * @param response
	 * @return
	 * @throws Exception
	 */
	@RequestMapping(value = "/stock/download")
	@SystemControllerLog(description = "下载库存管理导入模版")
	public ModelAndView download(HttpServletRequest request, HttpServletResponse response) throws Exception {
		String storeName = "库存管理模版.xlsx";
		String contentType = "application/octet-stream";
		String UPLOAD = "Templates/";
		FileOperateUtil.download(request, response, storeName, contentType, UPLOAD);
		return null;
	}

	/***
	 * 文件上传
	 * 
	 * @param request
	 * @return
	 * @throws Exception
	 */
	@RequestMapping(value = "/stock/upload")
	@SystemControllerLog(description = "批量导入库存管理")
	@RequiresPermissions(value = "stock:batch")
	public ModelAndView upload(HttpServletRequest request, HttpSession session, RedirectAttributes attr) {
		log.info("开始上传文件");
		ModelAndView modelAndView = new ModelAndView();
		modelAndView.setViewName("redirect:/stocks");
		String error = this.stockService.upload(request, session);
		attr.addFlashAttribute("errorImport", error);
		return modelAndView;

	}

	/**
	 * process 获取进度
	 * 
	 * @param request
	 * @param response
	 * @return
	 * @throws Exception
	 */
	@RequestMapping(value = "/stock/uploadprocess")
	@ResponseBody
	public Object process(HttpServletRequest request, HttpServletResponse response) throws Exception {
		return this.stockService.findproInfo(request);
	}

	@RequestMapping(value = "/stock/columns", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult editColumns(@RequestParam(value = "column", defaultValue = "") String column,
			@RequestParam(value = "flag", defaultValue = "") boolean flag, HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		return this.columnService.editColumns("stock", column, flag, user.getId());
	}

	@RequestMapping(value = "/stock/getSupplier", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult getSupplier(@RequestParam(value = "id", defaultValue = "") String id) {
		return this.supplierService.findOneById(id);
	}

	@RequestMapping(value = "/stock/getProjectNames", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult getProjectNames() {

		Set<String> projectNames = this.stockService.findProjectNames();

		return new BasicDataResult(200, "查询成功", projectNames);
	}

	/**
	 * 导出excel
	 */
	@RequestMapping(value = "/stock/export")
	public void exportStock(HttpServletResponse response,
			@RequestParam(value = "areaId", defaultValue = "") String areaId,
			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent) {
		try {
			response.setContentType("application/vnd.ms-excel");
			String name = Common.fromDateYM() + "库存报表";
			String fileName = new String((name).getBytes("gb2312"), "ISO8859-1");
			HSSFWorkbook wb = this.stockService.export(name, areaId, searchAgent);
			response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xls");
			OutputStream ouputStream = response.getOutputStream();
			wb.write(ouputStream);
			ouputStream.flush();
			ouputStream.close();
		} catch (IOException e) {
			e.printStackTrace();
		}

	}

	/**
	 * 导出库存报表库存量统计
	 * 
	 * @param response // * @param areaId // * @param searchAgent
	 */
	@RequestMapping(value = "/stock/exportTJ")
	public void exportStockTJ(HttpServletResponse response,
//							@RequestParam(value = "areaId", defaultValue = "") String areaId,
//							  @RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
			@ModelAttribute RequestBo bo,@RequestParam(value = "stockType", defaultValue = "") Integer stockType) {
		try {
			response.setContentType("application/vnd.ms-excel");
			String name = Common.fromDateYM() + "库存报表TJ";
			String fileName = new String((name).getBytes("gb2312"), "ISO8859-1");

			System.out.println("stocktype是:"+stockType);
			bo.setStockType(stockType);
			HSSFWorkbook wb = this.stockService.exportTJ(name, bo);
			response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xls");
			OutputStream ouputStream = response.getOutputStream();
			wb.write(ouputStream);
			ouputStream.flush();
			ouputStream.close();
		} catch (IOException e) {
			e.printStackTrace();
		}

	}

	/**
	 * 导出库存报表（分）：未合并版本，复刻合并前的原始数据口径
	 */
	@RequestMapping(value = "/stock/exportTJSplit")
	public void exportStockTJSplit(HttpServletResponse response,
			@ModelAttribute RequestBo bo,
			@RequestParam(value = "stockType", defaultValue = "") Integer stockType) {
		try {
			response.setContentType("application/vnd.ms-excel");
			String name = Common.fromDateYM() + "库存报表TJ分";
			String fileName = new String((name).getBytes("gb2312"), "ISO8859-1");
			bo.setStockType(stockType);
			HSSFWorkbook wb = this.stockService.exportTJSplit(name, bo);
			response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xls");
			OutputStream ouputStream = response.getOutputStream();
			wb.write(ouputStream);
			ouputStream.flush();
			ouputStream.close();
		} catch (IOException e) {
			e.printStackTrace();
		}

	}

	@Value("${upload.savedir}")
	private String dir;
	@Value("${qrcode.qrcodepath}")
	private String qrcodepath;

	/**
	 * 下载二维码
	 * 
	 */
	@RequestMapping(value = "stock/downloadQRcode")
	@SystemControllerLog(description = "下载二维码")
	public ModelAndView download(HttpServletRequest request, HttpServletResponse response, String id, String search)
			throws Exception {

		List<Stock> list = null;

		if (Common.isEmpty(search)) {
			list = this.stockService.findStockByIds(id);
		} else if ("所有库存二维码".equals(search.trim())) {
			// 获取所有库存二维码
			list = this.stockService.findStockByType("1");
		} else if ("有库存二维码".equals(search.trim())) {
			list = this.stockService.findStockByType("2");
		} else {
			list = this.stockService.findStockByIds(id);
		}

		String contentType = "application/octet-stream";
		if (list.size() == 1) {
			try {
				String downLoadPath = list.get(0).getQrCode().getQrcode().getDir()
						+ list.get(0).getQrCode().getQrcode().getSavePath()
						+ list.get(0).getQrCode().getQrcode().getOriginalName();
				FileOperateUtil.downloadbyFilePath(request, response,
						list.get(0).getName() + list.get(0).getQrCode().getQrcode().getExtension(), contentType,
						new File(downLoadPath));
			} catch (Exception e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		} else {
			// 如果下载的二维码数量大于1 那么久压缩下载
			List<File> file = new ArrayList();
			list.forEach(stock -> {
				// 获取所有下载文件file
				String downLoadPath = stock.getQrCode().getQrcode().getDir()
						+ stock.getQrCode().getQrcode().getSavePath() + stock.getQrCode().getQrcode().getOriginalName();
				file.add(new File(downLoadPath));

			});

			// 获取临时压缩文件
			String storeName = ZipCompress.getZipFilename();
			log.info("压缩文件：" + storeName);
			File zipfile = new File(dir + qrcodepath + storeName);
			ZipCompress.zipFile(file, zipfile);

			try {
				FileOperateUtil.downloadbyFilePath(request, response, storeName, contentType, zipfile);
			} catch (Exception e) {
				e.printStackTrace();
			} finally {

				ZipCompress.deleteFile(zipfile);
			}
		}

		return null;
	}

	// 修复数据
	@RequestMapping(value = "stock/update")
	@ResponseBody
	@SystemControllerLog(description = "数据修复代理商品数据")
	public String updateagent() {
		List<Stock> stocks = this.stockService.find(new Query(), Stock.class);
		StringBuffer buf = new StringBuffer();
		stocks.forEach(s -> {

			if (!s.isAgent()) {
				buf.append("修复：" + s.getName() + "数据" + s.isAgent() + "</br>");
				s.setAgent(false);
				this.stockService.save(s);
			}
		});

		return buf.toString();

	}

	@RequestMapping(value = "/stock/addToStocklist", method = RequestMethod.POST)
//	@RequiresPermissions(value = "stockStatistics:out")
	@ResponseBody
	public BasicDataResult addToStocklist(HttpSession session,
			@RequestParam(value = "id", defaultValue = "") String id) {

		if (Common.isNotEmpty(id)) {
			Stock stock = this.stockService.findOneById(id, Stock.class);
			// 判断库存数量是否>0
			if (stock.getInventory() <= 0) {
				return new BasicDataResult(400, "当前商品库存数量为0,加入出列表失败！", "");
			}

			List getstockSession = (List) session.getAttribute(Contents.STOCK_LIST);

			if (getstockSession == null) {
				List list = new ArrayList<>();
				list.add(id);
				session.setAttribute(Contents.STOCK_LIST, list);
			} else {
				if (getstockSession.contains(id)) {
					return new BasicDataResult(200, "出库列表已存在，无需重复添加", "");
				}

				getstockSession.add(id);
				session.setAttribute(Contents.STOCK_LIST, getstockSession);
			}
			return new BasicDataResult(200, "已加入出库列表", "");

		}
		return new BasicDataResult(400, "加入出库列表失败", "");

	}

	@RequestMapping(value = "/stock/batchOut", method = RequestMethod.POST)
	@ResponseBody
//	@RequiresPermissions(value = {"stockStatistics:out","stockStatistics:yout"},logical = Logical.OR)
	public BasicDataResult batchOut(HttpSession session, @RequestParam("id") String id) {
		List list = (List) session.getAttribute(Contents.STOCK_LIST);
		if (list == null && Common.isEmpty(id)) {
			return new BasicDataResult(400, "获取出库列表失败，请先添加或选中出库商品！", null);
		}
		if (Common.isNotEmpty(id)) {
			list = Arrays.asList(id.split(","));
			list.forEach(o -> {
				List getstockSession = (List) session.getAttribute(Contents.STOCK_LIST);

				if (getstockSession == null) {
					List listid = new ArrayList<>();
					listid.add(o);
					session.setAttribute(Contents.STOCK_LIST, listid);
				} else {
					if (!getstockSession.contains(id)) {
						getstockSession.add(o);
						session.setAttribute(Contents.STOCK_LIST, getstockSession);
					}
				}
			});
		}
		if (Common.isNotEmpty(list) && list.size() > 0) {
			List<Stock> stocks = this.stockService.findStocksByIds(list);
			List<Stock> liststock = new ArrayList<>();
			// 便利 数据过滤
			stocks.forEach(s -> {
				Stock stock = new Stock();
				stock.setName(s.getName());
				stock.setInventory(s.getInventory());
				stock.setModel(s.getModel());
				stock.setId(s.getId());
				List<PickUpApplication> pickUpApplication = this.pickUpApplicationService
						.findPickUpApplicationsByStockId(s.getId());
//				Double num = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((double) 0,
//						Double::sum);
//				Double acnum = pickUpApplication.stream().map(PickUpApplication::getActualIssueQuantity).reduce((double) 0,
//						Double::sum);
				
				Double num = pickUpApplication.stream()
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
				
				
				
				
				stock.setRemainingNum(stock.getInventory() - (num - acnum));
				liststock.add(stock);
			});

//			liststock.stream().map(stock->{
//				List<PickUpApplication> pickUpApplication = this.pickUpApplicationService.findPickUpApplicationsByStockId(stock.getId());
//				long num = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((long) 0,Long::sum);
//				stock.setRemainingNum(stock.getInventory()-num);
//				return stock;
//			}).collect(Collectors.toList());

			return new BasicDataResult(200, "获取出库列表", liststock);
		} else {
			return new BasicDataResult(400, "获取出库列表失败，请先添加出库商品！", null);
		}

	}

	@RequestMapping(value = "/stock/deleteInSession", method = RequestMethod.POST)
	@ResponseBody
//	@RequiresPermissions(value = "stockStatistics:out")
	public BasicDataResult delStockInSession(HttpSession session,
			@RequestParam(value = "id", defaultValue = "") String id) {

		if (Common.isNotEmpty(id)) {
			List list = (List) session.getAttribute(Contents.STOCK_LIST);
			if (list == null) {
				return new BasicDataResult(400, "库列表未获取到商品！", "");
			}
			list.remove(id);
			session.setAttribute(Contents.STOCK_LIST, list);
			return new BasicDataResult(200, "库列表删除成功！", id);
		}

		return new BasicDataResult(400, "库列表删除失败！", "");
	}

	@RequestMapping(value = "/stock/checkNum", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult checkNum(HttpSession session, @RequestParam(value = "id", defaultValue = "") String id,
			@RequestParam(value = "num", defaultValue = "") String num) {
		if (Common.isNotEmpty(id)) {
			boolean isnum = Common.isValidDecimal(num);
			if (!isnum) {
				return new BasicDataResult(400, "请输入有效的出库数量，小数点只支持2位！", "");
			}
			// 根据id获取库存商品
			Stock stock = this.stockService.findOneById(id, Stock.class);
			List<PickUpApplication> pickUpApplication = this.pickUpApplicationService
					.findPickUpApplicationsByStockId(id);
//			Double ycknum = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((double) 0,
//					Double::sum);
//			Double acnum = pickUpApplication.stream().map(PickUpApplication::getActualIssueQuantity).reduce((double) 0,
//					Double::sum);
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

			if ((stock.getInventory() - (ycknum - acnum)) < Double.valueOf(num)) {
				return new BasicDataResult(400, "出库数量大于库存数量，请检查！", "");
			}
			return new BasicDataResult(200, "库存无误！", "");
		}

		return new BasicDataResult(400, "获取库存信息失败", "");
	}

	@RequestMapping(value = "/stock/getQRCode", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult getQRCode(HttpSession session, @RequestParam(value = "id", defaultValue = "") String id) {
		List<Stock> list = this.stockService.findStockByIds(id);
		String downLoadPath = list.get(0).getQrCode().getQrcode().getSavePath()
				+ list.get(0).getQrCode().getQrcode().getOriginalName();

		return new BasicDataResult(200, "success", downLoadPath);

	}

	@RequestMapping(value = "/stock/batchPaymentOrderNo", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult batchPaymentOrderNo(HttpSession session,
			@RequestParam(value = "stockid", defaultValue = "") String stockid,
			@RequestParam(value = "itemNo", defaultValue = "") String itemNo) {

		try {
			this.stockService.updateItemNo(stockid, itemNo);
			return new BasicDataResult(200, "批量修改采购付款申请单成功", itemNo);

		} catch (Exception e) {
			e.printStackTrace();
		}
		return new BasicDataResult(400, "批量修改采购付款申请单出现问题，请联系管理员", itemNo);

	}

	/**
	 * 跳转到预库存添加页面
	 */
	@GetMapping("/topreStock{id}")
	@RequiresPermissions(value = "preStock:in")
	public String editEstimatePage(Model model, @PathVariable("id") String id) {
		// 所有供应商
		List<Supplier> syslist = this.supplierService.findAllSupplier(false);
		model.addAttribute("suppliers", syslist);
		// 区域
		List<Area> areas = this.areaService.findAllArea(false);
		model.addAttribute("areas", areas);

		Stock stock = this.stockService.findOneById(id, Stock.class);
		stock.setId(null);
		PreStock pstock = new PreStock();
		BeanUtils.copyProperties(stock, pstock);
		model.addAttribute("stock", pstock);
		List<SystemClassification> ssCs = this.ssCService.findAllSystemClassification(false);
		model.addAttribute("ssCs", ssCs);
		if (Common.isNotEmpty(stock.getArea())) {
			// 所有货架
			List<GoodsStorage> list = this.goodsStorageService.findAllGoodsStorage(false, stock.getArea().getId());
			model.addAttribute("goodsStorages", list);
		}

		// 计量单位
		List<Unit> listUnits = this.unitService.findAllUnit(false);
		model.addAttribute("units", listUnits);
		return "admin/preStock/add";
	}

	@RequestMapping(value = "/stock/batchEditStocks", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult batchEditStocks(HttpSession session,
			@RequestParam(value = "stockid", defaultValue = "") String stockid,
			@RequestParam(value = "price", defaultValue = "0") String price) {
		try {
			Stock stock = this.stockService.findOneById(stockid, Stock.class);
			stock.setPrice(price);
			this.stockService.saveOrUpdate(stock);
			return new BasicDataResult(200, "修改数据成功", "");
		}catch(Exception e) {
			e.printStackTrace();
		}
	
		return new BasicDataResult(400, "修改数据失败", "");
	}
	
	@RequestMapping(value = "/stock/batchEditStock", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult batchEditStock(HttpSession session,
			@RequestParam(value = "", defaultValue = "") String editstockid,
		Stock stock) {
		
		try {
			Arrays.stream( editstockid.split(",")).collect(Collectors.toList()).forEach(id->{
				Stock getstock = stockService.findOneById(id,Stock.class);
				getstock.setArea(stock.getArea());
				this.stockService.save(getstock);
			});
		}catch (Exception e) {
			return new BasicDataResult(400, "修改数据失败","");
		}
		 
		 
		return new BasicDataResult(200, "修改数据成功", "");
	}

	/**
	 * 入库校验：单价为零(或为空)时，设备名称必须带括号（）以区分有单价的同类产品。
	 * @param price 单价字符串（Stock.price）
	 * @param name  设备名称（Stock.name）
	 * @return 错误提示信息；为 null 表示校验通过
	 */
	private static String checkPriceZeroRequiresBracket(String price, String name) {
		boolean priceZero;
		if (price == null || price.trim().isEmpty()) {
			priceZero = true; // 单价空视为零
		} else {
			try {
				priceZero = Double.parseDouble(price.trim()) == 0.0;
			} catch (NumberFormatException e) {
				priceZero = false; // 非数字不在此拦截，交由后续流程处理
			}
		}
		if (!priceZero) {
			return null;
		}
		boolean hasBracket = name != null
				&& (name.contains("（") || name.contains("(") || name.contains("）") || name.contains(")"));
		if (!hasBracket) {
			return "单价为零时，设备名称必须带括号（）以区分有单价的同类产品！";
		}
		return null;
	}
	
	
	
	
	
	
	
	
	
	

}
