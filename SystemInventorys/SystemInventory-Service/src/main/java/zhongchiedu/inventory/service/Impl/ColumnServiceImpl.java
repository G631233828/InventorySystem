package zhongchiedu.inventory.service.Impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.framework.service.GeneralServiceImpl;
import zhongchiedu.inventory.pojo.Column;
import zhongchiedu.inventory.service.ColumnService;
import zhongchiedu.log.annotation.SystemServiceLog;

/**
 * 列表「显示列」设置（按 模块 name + 用户 userId 持久化到 Mongo.column）。
 *
 * 重写要点（2026-11-12）：
 * 1. 设置存在数据库里，刷新页面 / 退出重新登录后读的还是同一份（不再依赖前端临时 show/hide）；
 * 2. flag 语义统一：true=显示该列，false=隐藏该列，严格按 flag 增删；
 * 3. 首次设置时以「该模块全部可选列」为基线再增删；没有记录时默认「全部列都显示」；
 * 4. 2026-11-12 二次修复：所有写操作改为「先删除该用户该模块的全部记录，再插入唯一一条」，
 *    并用 synchronized 串行化。原因：旧实现是「读整条 → 改一列 → 整条 save」的非原子读改写，
 *    前端「入库显示列 / 出库显示列」一键预设会并发发 20+ 个请求，导致丢失更新（最终只存下
 *    残缺的列集合）以及并发 insert 产生同一 (name,userId) 的多条重复记录；
 *    重复记录又让 findOne 每次命中的记录不固定，表现为「搜索 / 刷新后显示列变了」。
 *    现在保证每个 (name,userId) 在库中恒为一条记录，读取结果唯一确定。
 */
@Service
@Slf4j
public class ColumnServiceImpl extends GeneralServiceImpl<Column> implements ColumnService {

	/** 各模块全部可选列（从对应 list.html / column.html 提取）。未配置的模块退回只含 name。 */
	private static final Map<String, List<String>> ALL_COLUMNS = new HashMap<String, List<String>>();

	static {
		put("stock", "area,brand,entryName,goodsStorage,inventory,itemNo,model,name,price,"
				+ "purchaseInvoiceNo,remainingNum,ssC,supplier,unit");
		put("stockStatistics", "accepter,area,brand,customer,depotTime,description,inNum,itemNo,"
				+ "newCustomer,newItemNo,newNum,outNum,outboundOrder,personInCharge,pname,price,"
				+ "purchaseInvoiceDate,revoke,revokeNum,ssC,ssaccepter,sscustomer,ssentryName,"
				+ "ssitemNo,ssmodel,ssname,sssupplier,stockModel,stockName,storageTime,supplier,unit,user");
		put("prestock", "acquantity,area,createTime,eaquantity,entryName,esquantity,handler,itemNo,"
				+ "model,name,paymentOrderNo,price,purchaseInvoiceDate,purchaseInvoiceNo,ssC,status,supplier,unit");
		put("pickUpApplication", "pname,newCustomer,area,stockName,stockModel,accepter,personInCharge,"
				+ "estimatedIssueQuantity,actualIssueQuantity,unit,publisher,handler,pickUpTime,createTime,status,description");
		put("supplier", "address,afterSaleService,brand,categorys,contact,contactNumber,email,introducer,"
				+ "name,payMent,productQuality,qq,supplyPeriod,systemClassification,wechat,wyid");
		put("projectStock", "actualPurchaseQuantity,area,estimatedUnitPrice,inventory,model,name,num,"
				+ "paymentAmount,paymentTime,projectName,projectedProcurementVolume,projectedTotalPurchasePrice,"
				+ "realCostUnitPrice,scope,supplier,totalActualCost");
		put("projectStockStatistics", "area,customer,depotTime,inNum,newNum,outNum,personInCharge,"
				+ "projectName,revoke,revokeNum,stockModel,stockName,storageTime,user");
		put("repairManagement", "address,dateOfSending,description,mailingOrderNo,name,picker,pickingDate,"
				+ "quantityDate,quantityResurned,recipientName,recipientTel,repairNum,returnProcessing,source");
		put("inventoryTransfer", "contactNumber,customer,entryName,inventoryTransferDate,itemNo,maintenance,"
				+ "model,name,personInCharge,price,receivables,scope,supplier,transferQuantity,unit");
	}

	private static void put(String name, String csv) {
		ALL_COLUMNS.put(name, Arrays.asList(csv.split(",")));
	}

	/** 默认显示列：没有用户记录时显示全部可选列 */
	private List<String> defaultColumns(String name) {
		List<String> all = ALL_COLUMNS.get(name);
		if (all == null || all.isEmpty()) {
			return new ArrayList<String>(Collections.singletonList("name"));
		}
		return new ArrayList<String>(all);
	}

	private Query queryByNameAndUser(String name, String userId) {
		Query query = new Query();
		query.addCriteria(Criteria.where("name").is(name));
		query.addCriteria(Criteria.where("userId").is(userId));
		return query;
	}

	/** 把 "a,b,c" 解析为去空白、去重复、去空项的列清单 */
	private List<String> parseCsv(String csv) {
		List<String> result = new ArrayList<String>();
		if (Common.isEmpty(csv)) {
			return result;
		}
		String[] parts = csv.split(",");
		for (String part : parts) {
			if (part == null) {
				continue;
			}
			String col = part.trim();
			if (!col.isEmpty() && !result.contains(col)) {
				result.add(col);
			}
		}
		return result;
	}

	/**
	 * 读取当前用户当前模块的列集合。
	 * 兼容历史遗留的重复记录：取自然顺序（=插入顺序）的最后一条，即最新写入的那份。
	 */
	private List<String> currentColumns(String name, String userId) {
		List<Column> all = this.find(queryByNameAndUser(name, userId), Column.class);
		if (all == null || all.isEmpty()) {
			return defaultColumns(name);
		}
		Column latest = all.get(all.size() - 1);
		if (latest.getColumns() == null || latest.getColumns().isEmpty()) {
			return defaultColumns(name);
		}
		return new ArrayList<String>(latest.getColumns());
	}

	/**
	 * 写入唯一一条记录：保留最新的一条作为主记录并更新其 columns，
	 * 其余历史重复记录删除。不做「全删再插」，避免出现无记录的瞬时空档。
	 * 调用方必须持有本实例的 synchronized 锁，保证同一 JVM 内不会并发读改写。
	 */
	private void writeUnique(String name, String userId, List<String> columns) {
		List<Column> all = this.find(queryByNameAndUser(name, userId), Column.class);
		boolean isNew = (all == null || all.isEmpty());
		Column keep;
		if (isNew) {
			keep = new Column();
			keep.setName(name);
			keep.setUserId(userId);
		} else {
			keep = all.get(all.size() - 1);
			for (int i = 0; i < all.size() - 1; i++) {
				this.remove(all.get(i));
			}
		}
		keep.setColumns(new ArrayList<String>(columns));
		if (isNew) {
			this.insert(keep);
		} else {
			this.save(keep);
		}
	}

	@Override
	@SystemServiceLog(description = "根据标识获取所有列")
	public List<String> findColumns(String name, String userId) {
		if (Common.isEmpty(userId)) {
			return defaultColumns(name);
		}
		try {
			return currentColumns(name, userId);
		} catch (Exception e) {
			log.warn("读取显示列失败, name={}, userId={}", name, userId, e);
			return defaultColumns(name);
		}
	}

	@Override
	@SystemServiceLog(description = "编辑列")
	public synchronized BasicDataResult editColumns(String name, String showcolumn, boolean flag, String userId) {
		if (Common.isEmpty(name) || Common.isEmpty(showcolumn) || Common.isEmpty(userId)) {
			return BasicDataResult.build(400, "参数不完整", showcolumn);
		}

		List<String> list = currentColumns(name, userId);
		if (flag) {
			if (!list.contains(showcolumn)) {
				list.add(showcolumn);
			}
		} else {
			list.remove(showcolumn);
		}
		writeUnique(name, userId, list);
		return BasicDataResult.build(200, flag ? "已显示" : "已隐藏", showcolumn);
	}

	@Override
	@SystemServiceLog(description = "批量设置列")
	public synchronized BasicDataResult setColumns(String name, String clearCsv, String showCsv, String userId) {
		if (Common.isEmpty(name) || Common.isEmpty(userId)) {
			return BasicDataResult.build(400, "参数不完整", "");
		}

		List<String> list = currentColumns(name, userId);
		for (String col : parseCsv(clearCsv)) {
			list.remove(col);
		}
		for (String col : parseCsv(showCsv)) {
			if (!list.contains(col)) {
				list.add(col);
			}
		}
		writeUnique(name, userId, list);
		return BasicDataResult.build(200, "已保存", list);
	}
}
