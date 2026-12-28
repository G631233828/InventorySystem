package zhongchiedu.controller.inventory;

import java.beans.PropertyEditorSupport;
import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.shiro.authz.annotation.Logical;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.propertyeditors.CustomDateEditor;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.beans.propertyeditors.StringTrimmerEditor;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.common.utils.Contents;
import zhongchiedu.common.utils.FileOperateUtil;
import zhongchiedu.framework.pagination.Pagination;
import zhongchiedu.general.pojo.User;
import zhongchiedu.inventory.pojo.Area;
import zhongchiedu.inventory.pojo.NewCustomer;
import zhongchiedu.inventory.pojo.PickUpApplication;
import zhongchiedu.inventory.pojo.Pname;
import zhongchiedu.inventory.pojo.RequestBo;
import zhongchiedu.inventory.pojo.Sign;
import zhongchiedu.inventory.pojo.Stock;
import zhongchiedu.inventory.pojo.StockStatistics;
import zhongchiedu.inventory.pojo.SystemClassification;
import zhongchiedu.inventory.service.PickUpApplicationService;
import zhongchiedu.inventory.service.SignService;
import zhongchiedu.inventory.service.Impl.AreaServiceImpl;
import zhongchiedu.inventory.service.Impl.ColumnServiceImpl;
import zhongchiedu.inventory.service.Impl.PnameServiceImpl;
import zhongchiedu.inventory.service.Impl.StockServiceImpl;
import zhongchiedu.inventory.service.Impl.StockStatisticsServiceImpl;
import zhongchiedu.inventory.service.Impl.SystemClassificationServiceImpl;
import zhongchiedu.log.annotation.SystemControllerLog;

/**
 * 设备
 * 
 * @author fliay
 *
 */
@Controller
@Slf4j
public class StockStatisticsController {

	private @Autowired StockStatisticsServiceImpl stockStatisticsService;

	private @Autowired StockServiceImpl stockService;

	private @Autowired ColumnServiceImpl columnService;

	private @Autowired AreaServiceImpl areaService;

	private @Autowired SystemClassificationServiceImpl ssCService;
	
	private @Autowired PickUpApplicationService pickUpApplicationService;


	private @Autowired PnameServiceImpl pnameService;

	/**
	 * 自动去除所有入参字符串的前后空格，覆盖本模块全部搜索功能（列表分页、各导出入口
	 * 以及 RequestBo / 单体 @RequestParam 字符串参数），避免用户输入首尾空格导致
	 * 关键字/范围检索匹配不到数据。空字符串统一转为 null，与既有 isEmpty 判定一致。
	 */
	@InitBinder
	public void initBinder(WebDataBinder binder) {
		binder.registerCustomEditor(String.class, new StringTrimmerEditor(true));
	}

	/** 取当前登录用户的区域权限（浦东/奉贤等前缀），用于服务端强制过滤统计列表与导出 */
	private List<String> currentUserRegions(HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		return user == null ? null : user.getRegion();
	}

	/** 按用户区域权限过滤区域下拉，只返回有权限的区域（与库存管理 StockController 口径一致） */
	private List<Area> matchedAreasByRegions(List<String> regionList) {
		List<Area> all = this.areaService.findAllArea(false);
		List<Area> matched = new ArrayList<>();
		if (regionList == null || regionList.isEmpty() || all == null || all.isEmpty()) {
			return matched;
		}
		for (Area area : all) {
			String areaName = area.getName();
			if (areaName == null) {
				continue;
			}
			boolean isMatched = regionList.stream().filter(r -> r != null)
					.anyMatch(region -> areaName.contains(region));
			if (isMatched) {
				matched.add(area);
			}
		}
		return matched;
	}

	@GetMapping("stockStatisticss")
	@RequiresPermissions(value = "stockStatistics:list")
	@SystemControllerLog(description = "查询库存统计")
	public String list(@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
			@RequestParam(value = "pageSize", defaultValue = "50") Integer pageSize, HttpSession session,
//			@RequestParam(value = "search", defaultValue = "") String search,
			@ModelAttribute RequestBo requestBo
//			@RequestParam(value = "start", defaultValue = "") String start,
//			@RequestParam(value = "end", defaultValue = "") String end,
//			@RequestParam(value = "type", defaultValue = "") String type,
//			@RequestParam(value = "id", defaultValue = "") String id,
//			@RequestParam(value = "searchArea", defaultValue = "") String searchArea,
//			@RequestParam(value = "userId", defaultValue = "") String userId,
//			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
//			@RequestParam(value = "revoke", defaultValue = "2") String revoke,
//			@RequestParam(value = "confirm", defaultValue = "") String confirm,
//			@RequestParam(value = "ssC", defaultValue = "") String ssC
			)throws JsonProcessingException {
		// 区域
		if(Common.isEmpty(requestBo.getRevoke()))
			requestBo.setRevoke("2");
		// 区域权限：只显示当前用户被授权的区域下拉，并强制注入查询过滤条件
		List<String> regionList = currentUserRegions(session);
		requestBo.setRegionList(regionList);
		List<Area> areas = matchedAreasByRegions(regionList);
		model.addAttribute("areas", areas);
		List<Pname> pnames=this.pnameService.findAllName(false);
		model.addAttribute("pnames", pnames);
		ObjectMapper objectMapper=new ObjectMapper();
		String jsonString=objectMapper.writeValueAsString(requestBo);
		model.addAttribute("Bo",jsonString);
		model.addAttribute("requestBo",requestBo);
		List<SystemClassification>  ssCs=this.ssCService.findAllSystemClassification(false);
		model.addAttribute("ssCs",ssCs);

//		revoke="2";默认都是正常 隐藏 已撤销
//		Pagination<StockStatistics> pagination = this.stockStatisticsService.findpagination(pageNo, pageSize, search,
//				start, end, type, id, searchArea, searchAgent,userId,revoke,confirm,ssC);
		Pagination<StockStatistics> pagination = this.stockStatisticsService.findpagination(pageNo,pageSize,requestBo);
		model.addAttribute("pageList", pagination);
		// 生成出库单/下载取货二维码/出库二维码按钮：按「项目+客户+领料人+出库日期」分组，
		// 与后端 findStockStatisticsToCreateQrcode 生成单据的口径一致——同一张出库单只出一组按钮，
		// 每个项目（每张出库单）在当前页各有一组按钮，而不是整页只有一组或每行都重复。
		List<String> outboundButtonIds = new ArrayList<>();
		Set<String> outboundGroups = new HashSet<>();
		if (pagination != null && pagination.getDatas() != null) {
			for (StockStatistics ss : pagination.getDatas()) {
				if (ss == null || ss.getId() == null || ss.getDepotTime() == null) {
					continue;
				}
				// 与页面按钮的显示条件保持一致：已核对/已签名撤销的单不显示
				if (Boolean.TRUE.equals(ss.getConfirm())) {
					continue;
				}
				if (ss.isRevoke() && "one".equals(ss.getSign())) {
					continue;
				}
				String pnameId = (ss.getPname() != null && ss.getPname().getId() != null) ? ss.getPname().getId() : "";
				String customerId = (ss.getNewCustomer() != null && ss.getNewCustomer().getId() != null)
						? ss.getNewCustomer().getId() : "";
				String accepter = ss.getAccepter() == null ? "" : ss.getAccepter().trim();
				String depotTime = ss.getDepotTime().length() >= 10
						? ss.getDepotTime().substring(0, 10) : ss.getDepotTime();
				if (outboundGroups.add(pnameId + "|" + customerId + "|" + accepter + "|" + depotTime)) {
					outboundButtonIds.add(ss.getId());
				}
			}
		}
		model.addAttribute("outboundButtonIds", outboundButtonIds);
//		double sum = pagination.getDatas().stream().mapToDouble(StockStatistics::getInprice).sum();
//		model.addAttribute("sum", sum);
//		List<StockStatistics> datas = pagination.getDatas();
//		model.addAttribute("stlist", datas);
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		List<String> listColums = this.columnService.findColumns("stockStatistics",user.getId());


		model.addAttribute("listColums", listColums);

//		model.addAttribute("search", search);
//		model.addAttribute("revoke", revoke);
//		model.addAttribute("start", start);
//		model.addAttribute("end", end);
//		model.addAttribute("id", id);
//		model.addAttribute("type", type);
		model.addAttribute("pageSize", pageSize);
//		model.addAttribute("searchArea", searchArea);
//		model.addAttribute("ssC",ssC);
//		model.addAttribute("searchAgent", searchAgent);
//		model.addAttribute("userId", userId);
//		model.addAttribute("confirm",confirm);

		return "admin/stockStatistics/list";
	}

	@RequestMapping(value = "/stockStatistics/in", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
//	@RequiresPermissions(value = "stockStatistics:in")
	@SystemControllerLog(description = "设备入库")
	public BasicDataResult in(@ModelAttribute("stockStatistics") StockStatistics stockStatistics, HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		return this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);
	}

	@RequestMapping(value = "/stockStatistics/out", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
//	@RequiresPermissions(value = "stockStatistics:out")
	@SystemControllerLog(description = "设备出库")
	public BasicDataResult out(@ModelAttribute("stockStatistics") StockStatistics stockStatistics,
			HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
//		String orderNum = Common.getOrderNum();
//		stockStatistics.setOutboundOrder(orderNum);
		return this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);

	}

	@RequestMapping(value = "/stockStatistics/batchOut", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
//	@RequiresPermissions(value = {"stockStatistics:out","stockStatistics:yout"},logical = Logical.OR)
	@SystemControllerLog(description = "设备出库")
	public BasicDataResult batchOut(@RequestParam("batchid") String batchid, @RequestParam("batchnum") String batchnum,
			@RequestParam("batchdescription") String batchdescription, @RequestParam("personInCharge") String personInCharge,
			@RequestParam("pname") String pname, @RequestParam("newCustomer") String newCustomer,
			@RequestParam("accepter") String accepter, HttpSession session) {

		String[] ids = batchid.split(",");
		String[] nums = batchnum.split(",");
		List<String> batchidList = Arrays.asList(ids);
		List<String> batchnumList = Arrays.asList(nums);
		
		
		if(Common.isEmpty(pname)) {
			return new BasicDataResult(400, "项目名称不能为空", "");
		}
		if(Common.isEmpty(newCustomer)) {
			return new BasicDataResult(400, "客户不能为空", "");
		}
		if(Common.isEmpty(accepter)) {
			return new BasicDataResult(400, "领料人不能为空", "");
		}

		if (batchidList.size() != batchnumList.size()) {
			return new BasicDataResult(400, "出库商品与id不匹配", "");
		}
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		//String orderNum = Common.getOrderNum();
		List<Object> list = new ArrayList<>();

		StringBuilder failMsg = new StringBuilder();
		for (int i = 0; i < batchidList.size(); i++) {
			Stock stock = this.stockService.findOneById(batchidList.get(i), Stock.class);
			if (stock == null) {
				failMsg.append("设备[").append(batchidList.get(i)).append("]不存在；");
				continue;
			}
			StockStatistics st = new StockStatistics();
			st.setStock(stock);
			try {
				st.setNum(Double.valueOf(batchnumList.get(i)));
			} catch (NumberFormatException e) {
				failMsg.append("设备[").append(stock.getName()).append("]出库数量不合法；");
				continue;
			}
			st.setAccepter(accepter);
			st.setPersonInCharge(personInCharge);
//			st.setProjectName(batchprojectName);
//			st.setCustomer(batchcustomer);
			Pname p = new Pname();
			p.setId(pname);
			st.setPname(p);
			NewCustomer c = new NewCustomer();
			c.setId(newCustomer);
			st.setNewCustomer(c);
			st.setDescription(batchdescription);
			st.setInOrOut(false);
			//st.setOutboundOrder(orderNum);
			BasicDataResult r = this.stockStatisticsService.inOrOutstockStatistics(st, user);
			if (r == null || r.getStatus() != 200 || r.getData() == null) {
				failMsg.append("设备[").append(stock.getName()).append("]出库失败：")
						.append(r == null ? "未知错误" : r.getMsg()).append("；");
				continue;
			}
			StockStatistics statics = (StockStatistics) r.getData();

			List<PickUpApplication> pickUpApplication = this.pickUpApplicationService.findPickUpApplicationsByStockId(stock.getId());
			
//			Double ycknum = pickUpApplication.stream().map(PickUpApplication::getEstimatedIssueQuantity).reduce((double) 0,Double::sum);
//			Double acnum = pickUpApplication.stream().map(PickUpApplication::getActualIssueQuantity).reduce((double) 0,Double::sum);
			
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
			
			
			
			StockStatistics s = new StockStatistics();
			s.setId(statics.getStock().getId());
			s.setNewNum(statics.getNewNum());
			s.setRemainingNum(statics.getNewNum()-(ycknum-acnum));
			list.add(s);
		}
		// 出库成功清除session
		session.removeAttribute(Contents.STOCK_LIST);

		if (list.isEmpty()) {
			return new BasicDataResult(400,
					failMsg.length() > 0 ? failMsg.toString() : "批量出库失败，请检查出库数量与库存！", null);
		}
		String msg = "批量出库成功!";
		if (failMsg.length() > 0) {
			msg = "部分设备出库成功，以下未出库：" + failMsg.toString();
		}
		return new BasicDataResult(200, msg, list);
	}

	@RequestMapping(value = "/stockStatistics/findStock", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult getStock(@RequestParam(value = "id", defaultValue = "") String id) {
		return this.stockService.findOneById(id);
	}

	@RequestMapping(value = "/stockStatistics/columns", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult editColumns(@RequestParam(value = "column", defaultValue = "") String column,
			@RequestParam(value = "flag", defaultValue = "") boolean flag,HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		
		return this.columnService.editColumns("stockStatistics", column, flag,user.getId());
	}

	/**
	 * 一键预设（入库显示列 / 出库显示列）的批量端点。
	 * 前端一次请求提交「要隐藏的列」和「要显示的列」，后端原子写入唯一一条记录，
	 * 避免旧实现中循环 selectColumn 并发发 20+ 个请求造成的丢失更新。
	 */
	@RequestMapping(value = "/stockStatistics/columnsBatch", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	public BasicDataResult columnsBatch(
			@RequestParam(value = "clear", defaultValue = "") String clear,
			@RequestParam(value = "show", defaultValue = "") String show,
			HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		if (user == null) {
			return BasicDataResult.build(400, "登录已失效", "");
		}
		return this.columnService.setColumns("stockStatistics", clear, show, user.getId());
	}

	@RequestMapping(value = "/stockStatistics/revoke", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	@SystemControllerLog(description = "出入库撤销")
//	@RequiresPermissions(value = "stockStatistics:revoke")
	public BasicDataResult revoke(@RequestParam(value = "", defaultValue = "") String id,@RequestParam(value = "num", defaultValue = "0") String num,HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		return this.stockStatisticsService.revoke(id,Double.valueOf(num),user);
	}

	@RequestMapping(value = "/stockStatistics/confirm", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	@SystemControllerLog(description = "核对")
//	@RequiresPermissions(value = "stockStatistics:confirm")
	public BasicDataResult confirm(@RequestParam(value = "id", defaultValue = "") String id) {
		if(id.contains(",")){
			String[] ids = id.split(",");
			for (String newid: ids) {
				StockStatistics st = this.stockStatisticsService.findOneById(newid, StockStatistics.class);
				st.setConfirm(true);
				this.stockStatisticsService.save(st);
			}
			return BasicDataResult.build(200, "已核对", "");
		}else{
			return this.stockStatisticsService.confirm(id);
		}
	}


	/**
	 * 导出excel
	 */
	@RequestMapping(value = "/stockStatistics/export", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@SystemControllerLog(description = "")
	public void exportStock (
//			@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
//			@RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize, HttpSession session,
//			@RequestParam(value = "search", defaultValue = "") String search,
//			@RequestParam(value = "start", defaultValue = "") String start,
//			@RequestParam(value = "end", defaultValue = "") String end,
//			@RequestParam(value = "type", defaultValue = "") String type,
//			@RequestParam(value = "id", defaultValue = "") String id,
//			@RequestParam(value = "areaId", defaultValue = "") String areaId,
//			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
			HttpServletResponse response,
			HttpServletRequest request,
			HttpSession session,
				@ModelAttribute RequestBo bo
	) throws Exception{
	
		bo.setRegionList(currentUserRegions(session));
		String exportName = Common.fromDateYMD() + "库存统计";

		response.setContentType("application/vnd.ms-excel");
		String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
		response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xlsx");
		Workbook newExport = this.stockStatisticsService.newExport(request, bo);

		OutputStream out = response.getOutputStream();
		newExport.write(out);
		out.flush();
		out.close();
		
		
		
	}

	/**
	 * 导出金蝶适配excel的报表
	 */
	@RequestMapping(value = "/stockStatistics/toJD", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@SystemControllerLog(description = "")
	public void exportJD (
//			                 @RequestParam(value = "search", defaultValue = "") String search,
//							 @RequestParam(value = "start", defaultValue = "") String start,
//							 @RequestParam(value = "end", defaultValue = "") String end,
//							 @RequestParam(value = "type", defaultValue = "") String type,
//							 @RequestParam(value = "id", defaultValue = "") String id,
//							 @RequestParam(value = "areaId", defaultValue = "") String areaId,
//							 @RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
							@ModelAttribute RequestBo requestBo,
							   HttpServletResponse response,
							 HttpServletRequest request,
							 HttpSession session) throws Exception{

		requestBo.setRegionList(currentUserRegions(session));
		String exportName = Common.fromDateYMD() + "库存统计";

		response.setContentType("application/vnd.ms-excel");
		String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
		response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xlsx");
		Workbook newExport = this.stockStatisticsService.toJD(request, requestBo);

		OutputStream out = response.getOutputStream();
		newExport.write(out);
		out.flush();
		out.close();



	}
	
	/**
	 * 导出excel（新）
	 */
	@RequestMapping(value = "/stockStatistics/exportNew", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@SystemControllerLog(description = "")
	public void exportNew (
//			@RequestParam(value = "search", defaultValue = "") String search,
//			@RequestParam(value = "start", defaultValue = "") String start,
//			@RequestParam(value = "end", defaultValue = "") String end,
//			@RequestParam(value = "type", defaultValue = "") String type,
//			@RequestParam(value = "id", defaultValue = "") String id,
//			@RequestParam(value = "areaId", defaultValue = "") String areaId,
//			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent,
			@ModelAttribute RequestBo bo,
			HttpServletResponse response,
			HttpServletRequest request,
			HttpSession session) throws Exception{
		
		bo.setRegionList(currentUserRegions(session));
		String exportName = bo.getStart()+"~"+bo.getEnd()+"库存统计";
		
		response.setContentType("application/vnd.ms-excel");
		String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
		response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xlsx");
		Workbook newExport = this.stockStatisticsService.newExport2(request,bo);
		
		OutputStream out = response.getOutputStream();
		newExport.write(out);
		out.flush();
		out.close();
		
		
		
	}
	
	@RequestMapping(value = "/stockStatistics/exportNew3", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@SystemControllerLog(description = "")
	public void exportNew3 (@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
			@RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize, HttpSession session,
			@RequestParam(value = "search", defaultValue = "") String search,
			@RequestParam(value = "start", defaultValue = "") String start,
			@RequestParam(value = "end", defaultValue = "") String end,
			@RequestParam(value = "type", defaultValue = "") String type,
			@RequestParam(value = "id", defaultValue = "") String id,
			@RequestParam(value = "areaId", defaultValue = "") String areaId,
			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent, HttpServletResponse response,
			HttpServletRequest request) throws Exception{
		
		String exportName = start+"~"+end+"库存统计";
		
		response.setContentType("application/vnd.ms-excel");
		String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
		response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xlsx");
		Workbook newExport = this.stockStatisticsService.newExport3(request, search, start, end, type, fileName, areaId,
				searchAgent, currentUserRegions(session));
		
		OutputStream out = response.getOutputStream();
		newExport.write(out);
		out.flush();
		out.close();
		
		
		
	}
//	/**
//	 * 导出excel
//	 */
//	@RequestMapping(value = "/stockStatistics/export", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
//	@SystemControllerLog(description = "")
//	public void exportStock(@RequestParam(value = "pageNo", defaultValue = "1") Integer pageNo, Model model,
//			@RequestParam(value = "pageSize", defaultValue = "10") Integer pageSize, HttpSession session,
//			@RequestParam(value = "search", defaultValue = "") String search,
//			@RequestParam(value = "start", defaultValue = "") String start,
//			@RequestParam(value = "end", defaultValue = "") String end,
//			@RequestParam(value = "type", defaultValue = "") String type,
//			@RequestParam(value = "id", defaultValue = "") String id,
//			@RequestParam(value = "areaId", defaultValue = "") String areaId,
//			@RequestParam(value = "searchAgent", defaultValue = "") String searchAgent, HttpServletResponse response) {
//		try {
//			
//			String name = "";
//			if (type.equals("in")) {
//				name = "入库统计记录";
//			} else if (type.equals("out")) {
//				name = "出库统计记录";
//			} else {
//				name = "出库入库统计记录";
//			}
//			String exportName = Common.fromDateYMD() + name;
//			
//			HSSFWorkbook wb = this.stockStatisticsService.export(search, start, end, type, exportName, areaId,
//					searchAgent);
//			response.setContentType("application/vnd.ms-excel");
//			String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
//			response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xls");
//			OutputStream ouputStream = response.getOutputStream();
//			wb.write(ouputStream);
//			ouputStream.flush();
//			ouputStream.close();
//			
//		} catch (IOException e) {
//			// TODO Auto-generated catch block
//			e.printStackTrace();
//		}
//	}

	/**
	 * 导出excel生成出库单
	 * 
	 * @throws Exception
	 */
	@RequestMapping(value = "/stockStatistics/exportOutBoundOrder", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@SystemControllerLog(description = "")
	public void exportOutBoundOrder(@RequestParam(value = "id", defaultValue = "") String id,
			HttpServletRequest request, HttpSession session, HttpServletResponse response) throws Exception {

		String exportName = Common.fromDateYMD() + "销货单";

		response.setContentType("application/vnd.ms-word;charset=utf-8");
		String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
		response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".docx");
		byte[] exportWord = this.stockStatisticsService.exportWord(id, request, session);
		if (exportWord == null) {
			response.setContentType("text/html;charset=utf-8");
			response.getWriter().write("无权限导出该区域的销货单");
			return;
		}

		OutputStream out = response.getOutputStream();
		out.write(exportWord);
		out.flush();
		out.close();

	}

	@RequestMapping(value = "/stockStatistics/update", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
	@ResponseBody
	@SystemControllerLog(description = "更新数据状态")
	public String updateAgent() {

		List<StockStatistics> stocks = this.stockStatisticsService.find(new Query(), StockStatistics.class);
		StringBuffer buf = new StringBuffer();
		stocks.forEach(s -> {
			System.out.println(s.getStock() == null);
			if (s.getStock() != null) {
				System.out.println("修复：" + s.getId() + s.getStock().getName() + "数据" + s.isAgent() + "</br>");
				buf.append("修复：" + s.getStock().getName() + "数据" + s.isAgent() + "</br>");
				s.setAgent(s.getStock().isAgent());
				this.stockStatisticsService.save(s);
			}

		});

		return buf.toString();
	}

	/**
	 * 下载二维码
	 * 
	 */
	@RequestMapping(value = "stockStatistics/downloadQRcode")
	@SystemControllerLog(description = "下载二维码")
	public ModelAndView download(HttpServletRequest request, HttpServletResponse response, String id) throws Exception {

		StockStatistics stockStatistics = this.stockStatisticsService.createStockStatisticsQrCodeAndDownload(id);
		String contentType = "application/octet-stream";

		try {
			String downLoadPath = stockStatistics.getQrCode().getQrcode().getDir()
					+ stockStatistics.getQrCode().getQrcode().getSavePath()
					+ stockStatistics.getQrCode().getQrcode().getOriginalName();
			FileOperateUtil.downloadbyFilePath(request, response,
					stockStatistics.getQrCode().getName()
							+ stockStatistics.getQrCode().getQrcode().getExtension(),
					contentType, new File(downLoadPath));
		} catch (Exception e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}

//		//根据id获取当前选择的库存统计项
//		StockStatistics stock = this.stockStatisticsService.findOneById(id, StockStatistics.class);
//		//获取当前库存统计中一同出库的内容    
//		String contentType = "application/octet-stream";
//		if (list.size() == 1) {
//			try {
//				String downLoadPath = list.get(0).getQrCode().getQrcode().getDir()
//						+ list.get(0).getQrCode().getQrcode().getSavePath()
//						+ list.get(0).getQrCode().getQrcode().getOriginalName();
//				FileOperateUtil.downloadbyFilePath(request, response,
//						list.get(0).getName() + list.get(0).getQrCode().getQrcode().getExtension(), contentType,
//						new File(downLoadPath));
//			} catch (Exception e) {
//				// TODO Auto-generated catch block
//				e.printStackTrace();
//			}
//		} else {
//			// 如果下载的二维码数量大于1 那么久压缩下载
//			List<File> file = new ArrayList();
//			list.forEach(stock -> {
//				// 获取所有下载文件file
//				String downLoadPath = stock.getQrCode().getQrcode().getDir()
//						+ stock.getQrCode().getQrcode().getSavePath()
//						+ stock.getQrCode().getQrcode().getOriginalName();
//				file.add(new File(downLoadPath));
//
//			});
//
//			// 获取临时压缩文件
//			String storeName = ZipCompress.getZipFilename();
//			log.info("压缩文件：" + storeName);
//			File zipfile = new File(dir + qrcodepath + storeName);
//			ZipCompress.zipFile(file, zipfile);
//
//			try {
//				FileOperateUtil.downloadbyFilePath(request, response, storeName, contentType, zipfile);
//			} catch (Exception e) {
//				e.printStackTrace();
//			} finally {
//
//				ZipCompress.deleteFile(zipfile);
//			}
//		}
//
		return null;
	}

	
	
	
	@RequestMapping(value = "/stockStatistics/getQRCode", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult getQRCode(HttpSession session,
			@RequestParam(value = "id", defaultValue = "") String id) {
		
		StockStatistics stockStatistics = this.stockStatisticsService.createStockStatisticsQrCodeAndDownload(id);

			String downLoadPath = stockStatistics.getQrCode().getQrcode().getSavePath()
					+ stockStatistics.getQrCode().getQrcode().getOriginalName();
		
		
		return new BasicDataResult(200, "success", downLoadPath.trim());
		
	}
	
	
	
	
	
	
//	@Autowired
//	private SignService signService;
//
//	@RequestMapping(value = "/stockStatistics/updateSign", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
//	@ResponseBody
//	@SystemControllerLog(description = "修复签名数据")
//	public BasicDataResult updateSign() {
//		Query query = new Query();
//		query.addCriteria(Criteria.where("outboundOrder").exists(true));
//		List<StockStatistics> st = this.stockStatisticsService.find(query, StockStatistics.class);
//		Set<String> outbound = new HashSet<>();
//
//		st.forEach(s -> {
//			outbound.add(s.getOutboundOrder());
//		});
//
//		Iterator<String> it = outbound.iterator();
//		while (it.hasNext()) {
//			// 获取所有相同订单的数据，并且判断有没有签名，如果有签名，获取签名并且将签名保存到mysign中去
//			List<StockStatistics> stock = this.stockStatisticsService.findByoutboundOrder(it.next());
//			String sign = stock.get(0).getSign();
//
//			if (Common.isNotEmpty(sign)) {
//				Sign s = new Sign();
//				s.setSign(sign);
//				this.signService.save(s);
//				
//				stock.forEach(a -> {
//					a.setMysign(s);
//					a.setSign("");
//					this.stockStatisticsService.save(a);
//				});
//
//			}
//
//		}
//
//		return new BasicDataResult().ok();
//
//	}

	
	
	@RequestMapping(value = "/stockStatistics/batchEditStockStatistics", method = RequestMethod.POST)
	@ResponseBody
	public BasicDataResult batchPaymentOrderNo(HttpSession session,
			@RequestParam(value = "stockid", defaultValue = "") String stockid,
			@RequestParam(value = "inprice", defaultValue = "null") String inprice,
			@RequestParam(value = "price", defaultValue = "null") String price,
			@RequestParam(value = "purchaseInvoiceNo", defaultValue = "null") String purchaseInvoiceNo,
			@RequestParam(value = "receiptNo", defaultValue = "null") String receiptNo,
			@RequestParam(value = "paymentOrderNo", defaultValue = "null") String paymentOrderNo,
			@RequestParam(value = "sailesInvoiceNo", defaultValue = "null") String sailesInvoiceNo,
			@RequestParam(value = "sailesInvoiceDate", defaultValue = "null") String sailesInvoiceDate,
			@RequestParam(value = "purchaseInvoiceDate", defaultValue = "null") String purchaseInvoiceDate,
			@RequestParam(value = "sailPrice", defaultValue = "null") String sailPrice,
			@RequestParam(value = "newItemNo", defaultValue = "null") String newItemNo,
			@RequestParam(value = "description", defaultValue = "null") String description
			) {
		
			Double dinprice=null;
			Double dsailPrice=null;
			try {
				if(!inprice.equals("null")) {
					dinprice = Double.parseDouble(inprice);
				}else {
					dinprice=null;
				}
			}catch(Exception e) {
				e.printStackTrace();
				return new BasicDataResult(400, "入库金额输入有误，请输入正确的数字", "");
				
			}

		try {
			if(!sailPrice.equals("null")) {
				dsailPrice = Double.parseDouble(sailPrice);
			}else {
				dsailPrice=null;
			}
		}catch(Exception e) {
			e.printStackTrace();
			return new BasicDataResult(400, "销售金额输入有误，请输入正确的数字", "");

		}
			User user = (User) session.getAttribute(Contents.USER_SESSION);
			this.stockStatisticsService.updateStockStatistics(stockid,price, dinprice, purchaseInvoiceNo, receiptNo, paymentOrderNo,sailesInvoiceNo,sailesInvoiceDate,user,
					purchaseInvoiceDate,dsailPrice,newItemNo,description);
			
			return new BasicDataResult(200, "修改统计数据成功", "");
		
	}


	
	
	
/**
 * 导出项目统计exportProjectStockStatistics
 */
@RequestMapping(value = "/stockStatistics/exportProjectStockStatistics", method = RequestMethod.GET, produces = "application/json;charset=UTF-8")
@SystemControllerLog(description = "")
public void exportProjectStockStatistics (
		@RequestParam(value = "start", defaultValue = "") String start,
		@RequestParam(value = "end", defaultValue = "") String end,
		HttpServletResponse response,
		HttpServletRequest request,
		HttpSession session) throws Exception{
	
	String exportName = start+"~"+end+"项目统计";
	
	response.setContentType("application/vnd.ms-excel");
	String fileName = new String((exportName).getBytes("gb2312"), "ISO8859-1");
	response.setHeader("Content-disposition", "attachment;filename=" + fileName + ".xlsx");
	Workbook newExport = this.stockStatisticsService.exportStockStatistics(request,start,end,
			currentUserRegions(session));
	
	OutputStream out = response.getOutputStream();
	newExport.write(out);
	out.flush();
	out.close();
	
	
	
}
	
	
	
	
}
	
	
	
	
	
	

