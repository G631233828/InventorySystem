package zhongchiedu.inventory.service;

import java.text.ParseException;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;

import org.apache.poi.ss.usermodel.Workbook;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.framework.pagination.Pagination;
import zhongchiedu.framework.service.GeneralService;
import zhongchiedu.inventory.pojo.PickUpApplication;
import zhongchiedu.inventory.pojo.Pname;
import zhongchiedu.inventory.pojo.ProcessInfo;

public interface PickUpApplicationService extends GeneralService<PickUpApplication> {
	
	public Pagination<PickUpApplication> findpagination(Integer pageNo,Integer pageSize,String searchArea,String status,String pnameid,String customerid,String stockid,String modelid,String publisherid,String searchModel,String searchStock,String searchManager,String searchAccepter);
	
	public void saveOrUpdate(PickUpApplication stock);
	
	public BasicDataResult disable(String id);
	
	public List<PickUpApplication> findAllPickUpApplication(boolean isdisable,String areaId);
	
	public String delete(String id);
	
	public BasicDataResult todisable(String id);
	
	public List<PickUpApplication> findAllPickUpApplicationByStatus(boolean isdisable,int status);
	
	public List<PickUpApplication> findPickUpApplicationsByStockId(String stockId);

	public String upload(HttpServletRequest request, HttpSession session);
	
	public ProcessInfo findproInfo(HttpServletRequest request);

	public List<PickUpApplication> getbatchByids(List ids);

	public Workbook export(HttpServletRequest request) throws ParseException;

	public List<Pname> findDistinctPnameByPickIds(List<String> idList);
	
}
