package zhongchiedu.inventory.service;

import java.util.List;

import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.framework.service.GeneralService;
import zhongchiedu.inventory.pojo.Column;

public interface ColumnService extends GeneralService<Column> {
	
	public List<String> findColumns(String name,String userId);
	
	public BasicDataResult editColumns(String name,String showcolumn,boolean flag,String userId);

	/**
	 * 一次性设置整组显示列（用于「入库显示列 / 出库显示列」这类一键预设）。
	 * clearCsv 中的列全部隐藏、showCsv 中的列全部显示，其余列保持现状；
	 * 整组在一次请求内原子写入，避免前端并发发 N 个请求导致丢失更新。
	 */
	public BasicDataResult setColumns(String name,String clearCsv,String showCsv,String userId);
	
	
	
	
	
	
	
	
	
}
