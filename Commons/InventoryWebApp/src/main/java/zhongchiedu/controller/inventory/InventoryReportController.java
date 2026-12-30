package zhongchiedu.controller.inventory;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import zhongchiedu.common.utils.Contents;
import zhongchiedu.general.pojo.User;
import zhongchiedu.inventory.pojo.Area;
import zhongchiedu.inventory.service.AreaService;
import zhongchiedu.inventory.service.Impl.InventoryReportServiceImpl;

/** 库存报表中心：月度收支汇总、设备出入库台账、区域/供应商汇总、数据异常清单 */
@Controller
public class InventoryReportController {

	@Autowired
	private InventoryReportServiceImpl inventoryReportService;
	@Autowired
	private AreaService areaService;

	private List<String> currentUserRegions(HttpSession session) {
		User user = (User) session.getAttribute(Contents.USER_SESSION);
		return user == null ? null : user.getRegion();
	}

	private List<Area> matchedAreasByRegions(List<String> regionList) {
		List<Area> all = this.areaService.findAllArea(false);
		List<Area> matched = new ArrayList<>();
		if (regionList == null || regionList.isEmpty() || all == null) {
			return matched;
		}
		for (Area area : all) {
			if (area.getName() == null) {
				continue;
			}
			for (String r : regionList) {
				if (r != null && area.getName().contains(r)) {
					matched.add(area);
					break;
				}
			}
		}
		return matched;
	}

	private static String normalizeType(String type) {
		if ("ledger".equals(type) || "summary".equals(type) || "anomaly".equals(type)) {
			return type;
		}
		return "monthly";
	}

	@GetMapping("/reports")
	@RequiresPermissions("reports:list")
	public String list(@RequestParam(value = "type", defaultValue = "monthly") String type,
			@RequestParam(value = "start", defaultValue = "") String start,
			@RequestParam(value = "end", defaultValue = "") String end,
			@RequestParam(value = "search", defaultValue = "") String search,
			@RequestParam(value = "anomalyType", defaultValue = "") String anomalyType,
			HttpSession session, Model model) {
		String reportType = normalizeType(type);
		List<String> regionList = currentUserRegions(session);
		Map<String, String> params = new LinkedHashMap<>();
		params.put("start", start);
		params.put("end", end);
		params.put("search", search);
		params.put("anomalyType", anomalyType);
		Map<String, Object> report = this.inventoryReportService.reportData(reportType, params, regionList);
		model.addAttribute("reportType", reportType);
		model.addAttribute("report", report);
		model.addAttribute("params", params);
		model.addAttribute("areas", matchedAreasByRegions(regionList));
		return "admin/report/list";
	}

	@GetMapping("/reports/export")
	@RequiresPermissions("reports:list")
	public void export(@RequestParam(value = "type", defaultValue = "monthly") String type,
			@RequestParam(value = "start", defaultValue = "") String start,
			@RequestParam(value = "end", defaultValue = "") String end,
			@RequestParam(value = "search", defaultValue = "") String search,
			@RequestParam(value = "anomalyType", defaultValue = "") String anomalyType,
			HttpSession session, HttpServletResponse response) throws Exception {
		String reportType = normalizeType(type);
		Map<String, String> params = new HashMap<>();
		params.put("start", start);
		params.put("end", end);
		params.put("search", search);
		params.put("anomalyType", anomalyType);
		List<String> regionList = currentUserRegions(session);
		Map<String, Object> report = this.inventoryReportService.reportData(reportType, params, regionList);
		String fileName = String.valueOf(report.get("title")) + ".xlsx";
		response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
		response.setHeader("Content-disposition", "attachment;filename=" + new String(fileName.getBytes("gb2312"), "ISO8859-1"));
		Workbook wb = this.inventoryReportService.exportWorkbook(reportType, params, regionList);
		OutputStream out = response.getOutputStream();
		wb.write(out);
		out.flush();
		out.close();
	}
}
