
function searchVal() {

	var pageSize = $("#pageSize").val();
	var searchArea = $("#searchArea").val();
	var status = $("#pickstatus").val();
	var pnameid = $("#pnameid").val();
	var customerid = $("#customerid").val();
	var stockid = $("#stockid").val();
	var modelid = $("#modelid").val();
	var searchModel =  $("#searchModel").val();
	var searchStock =  $("#searchStock").val();
	var searchManager =  $("#searchManager").val();
	var searchAccepter =  $("#searchAccepter").val();
	var publisherid=$("#publisherid").val();
	/*
	 * if (search == null || search == "") { swal({ type : "warning", title : "",
	 * text : "查询内容不能为空!!", }); return ; }
	 */
	window.location.href = "pickUpApplications?pageSize=" + pageSize + "&searchArea=" + searchArea + "&pnameid=" + pnameid + "&status=" + status+ "&customerid=" + customerid+ "&stockid=" + stockid+ "&modelid=" + modelid +"&publisherid=" +publisherid+ "&searchModel=" + searchModel+ "&searchStock=" + searchStock+ "&searchManager=" + encodeURIComponent(searchManager)+ "&searchAccepter=" + encodeURIComponent(searchAccepter);

}


//function searchArea() {
//	
//	var pageSize = $("#pageSize").val();
//	var search = $("#serach").val();
//	window.location.href="stocks?pageSize="+pageSize+"&search="+search+"&searchArea="+searchArea;
//
//	
//}
//
//
//
//
//
//
//function searchSize() {
//	
//	var pageSize = $("#pageSize").val();
//	var search = $("#serach").val();
//	window.location.href="stocks?pageSize="+pageSize+"&search="+search;
//	
//}




function toStatistics(o) {
	window.location.href = "stockStatisticss?id=" + o;

}

function toExport() {
	jqueryAlert({
		'icon': getRootPath() + '/plugs/alert/img/right.png',
		'content': "正在导出请稍等...",
		'closeTime': 5000,
	})
	var areaId = $("#searchArea").val();


	window.location.href = "stock/export?areaId=" + areaId;


}

function Export() {
	jqueryAlert({
		'icon': getRootPath() + '/plugs/alert/img/right.png',
		'content': "正在导出请稍等...",
		'closeTime': 5000,
	})

	window.location.href = "pickUpApplication/export";


}





// 打开「显示列」弹窗（预出库管理）
function showColumn() {
	$("#mycolumn").modal('show');
}

function selectColumn(o, e) {

	var td = "#ch_" + o;
	var th = "." + o;
	var $cb = $(td);
	// 点在复选框本体时浏览器已完成切换；点在单元格空白处或程序化调用时手动切换
	var fromCheckbox = !!(e && e.target && (e.target.id === "ch_" + o || e.target.tagName === "INPUT"));
	var flag = fromCheckbox ? $cb.is(':checked') : !$cb.is(':checked');
	if (!fromCheckbox) {
		$cb.prop("checked", flag);
	}

	$.ajax({
		type: 'GET',
		url: 'pickUpApplication/columns',
		data: "column=" + o + "&flag=" + flag,
		dataType: 'json',
		success: function(data) {
			if (data.status == 200) {
				// $(td).attr("checked":flag);
				if (flag) {
					$(th).show();
				} else {
					$(th).hide();
				}
			}
		}
	})

}

$(document).ready(function() {
	if ($("#upload").val() != "") {

		$('#submit')
			.bind(
				'click',
				function() {
					var eventFun = function() {
						$
							.ajax({
								type: 'GET',
								url: 'stock/uploadprocess',
								data: {},
								dataType: 'json',
								success: function(
									data) {
									$("#proBar")
										.attr(
											"style",
											"width:"
											+ (data.nownum / data.allnum)
											* 100
											+ '%');
									$('#proBar')
										.css(
											'aria-valuenow',
											data.nownum
											+ '%');
									$('#proBar')
										.css(
											'aria-valuemax',
											data.allnum
											+ '%');
									$('#proBartext')
										.text(
											"正在导入第"
											+ data.nownum
											+ "条记录，总共"
											+ data.allnum
											+ "条记录");
									if (data.nownum == data.allnum) {
										window
											.clearInterval(intId);
									}
								}
							});
					};
					var intId = window.setInterval(
						eventFun, 100);
				});

	}


});





function cleanSearch() {
	window.location.href = "pickUpApplication/clearSearch";
}






function wechatPush(o) {
	$.ajax({
		type: 'POST',
		url: "pickUpApplication/pickUpApplicationPush",
		dataType: "json",
		data: "id=" + o,
		success: function(data) {
			if (data.status == 200) {
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/right.png',
					'content': data.data,
					'closeTime': 5000,
				})
			} else if (data.status == 201) {
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/warning.png',
					'content': data.data,
					'closeTime': 10000,
				})
			} else {
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/error.png',
					'content': data.data,
					'closeTime': 5000,
				})
			}



		}
	});
}


function batchImput() {
	$("#mybatchUpload").modal('show');

}





/**
*批量导出
*
*/
function batchAdd() {
    var batchids = "";
    var id = $("input[name='ids']:checked");
    var str = "";
    $(id).each(function() {
        str += this.value + ",";
    });
    if (str != "") {
        batchids = str.substring(0, str.length - 1);
    }
    $.ajax({
        type: 'POST',
        url: 'pickUpApplication/getbatch',
        data: "id=" + batchids,
        dataType: 'json',
        success: function(data) {
            if (data.status == 200) {
                var stocklist = "";
                $.each(data.data, function(index, item) {
                    // 处理 actualIssueQuantity 为 null 的情况，默认设为 0
                    const actualQty = item.actualIssueQuantity === null ? 0 : item.actualIssueQuantity;
                    // 计算差值（确保用处理后的值）
                    const diff = item.estimatedIssueQuantity - actualQty;
                    
                    stocklist += ` <tr id=stock_` + item.id + `>
                                   <td class="numeric">`+ item.stock.name + `</td>
                                   <td class="numeric">`+ item.stock.model + `</td>
                                   <td class="numeric">`+ item.accepter + `</td>
                                   <td class="numeric">`+ item.estimatedIssueQuantity + `</td>
                                   <!-- 显示 actualIssueQuantity 时处理为两位小数 -->
                                   <td class="numeric">`+ actualQty.toFixed(2) + `</td>
                                   <td class="numeric">
                                   <input type="hidden" name="batchid" value="`+ item.id + `"> 
                                   <!-- 差值保留两位小数 -->
                                   <input type="text" value="`+ diff.toFixed(2) + `" onblur="return setpickUpNum('`+ item.id + `','` + item.estimatedIssueQuantity + `','` + actualQty + `')"  class="form-control stockval batchout" id=pickupnum_` + item.id + `   name="batchnum" >
                                   </td>
                                   <td class="numeric">
                                   <button class="btn " type="button" onclick="return deleteStock('`+ item.id + `')" > <i  class="fa fa-trash-o"> </i>
                                  </button>
                                    </td>  </tr>`;
                });
                $("#pickuplist").html(stocklist);
                $("#mybatchAdd").modal('show');
            } else {
                jqueryAlert({
                    'icon': getRootPath() + '/plugs/alert/img/error.png',
                    'content': data.msg,
                    'closeTime': 2000,
                });
            }
        }
    });
}



//批量取货完成 删除
function deleteStock(o) {
	$("#stock_" + o).html('');
}





//校验库存
function setpickUpNum(o, o2, o3) {
    // 获取输入框元素（避免重复查询DOM）
    const $input = $(`#pickupnum_${o}`);
    // 获取并转换输入值
    const val = Number($input.val());
    // 转换参数为数字
    const numO2 = Number(o2);
    const numO3 = Number(o3);
    // 最大允许值（预出库与实际出库的差值）
    const maxVal = numO2 - numO3;

    // 校验输入是否为有效数字（包括整数和两位小数）
    const decimalPattern = /^\d+(\.\d{1,2})?$/;
    if (!decimalPattern.test($input.val().trim())) {
        showErrorMsg($input, '请输入有效的数字（最多保留两位小数）');
        return;
    }

    // 校验数值是否大于0
    if (val <= 0) {
        showErrorMsg($input, '输入值必须大于0');
        return;
    }

    // 校验数值是否超过最大值
    if (val > maxVal) {
        showErrorMsg($input, `实际出库值不能大于${maxVal.toFixed(2)}`);
        return;
    }

    // 若所有校验通过，可在此处添加后续逻辑（如保留两位小数显示）
    $input.val(val.toFixed(2));
}

// 提取错误提示共用方法，减少重复代码
function showErrorMsg($input, message) {
    jqueryAlert({
        'icon': getRootPath() + '/plugs/alert/img/error.png',
        'content': message,
        'closeTime': 2000,
    });
    $input.val('').focus(); // 清空并聚焦，方便重新输入
}






function  batchFormSubmit() {
	// 收集勾选的预出库记录，拼接为逗号分隔的单个参数（保证多条全部出库）
	var ids = [];
	var nums = [];
	$("#pickuplist tr").each(function() {
		var id = $(this).find("input[name='batchid']").val();
		var num = $(this).find("input[name='batchnum']").val();
		if (id) {
			ids.push(id);
			nums.push(num);
		}
	});
	if (ids.length == 0) {
		jqueryAlert({
			'icon': getRootPath() + '/plugs/alert/img/error.png',
			'content': "请至少添加一个出库设备！",
			'closeTime': 2000,
		})
		return;
	}
	var doSubmit = function() {
		$.ajax({
			type: 'POST',
			url: "pickUpApplication/batchAdd",
			dataType: "json",
			data: "batchid=" + encodeURIComponent(ids.join(",")) + "&batchnum=" + encodeURIComponent(nums.join(",")),
			success: function(data) {
				if (data.status == 200) {
					jqueryAlert({
						'icon': getRootPath() + '/plugs/alert/img/right.png',
						'content': data.data,
						'closeTime': 1000,
					})
					location.reload();
				}
			}
		});
	};
	// 重复出库提醒：相同 项目/客户/设备/数量 已出库(status=2) 且30天内的，提醒并请确认
	$.ajax({
		type: 'POST',
		url: getRootPath() + "/pickUpApplication/checkDuplicateOutboundBatchByIds",
		dataType: "json",
		data: "ids=" + encodeURIComponent(ids.join(",")) + "&qtys=" + encodeURIComponent(nums.join(",")),
		success: function(res) {
			if (res.data && res.data.length > 0) {
				swal({
					title: "重复出库提醒",
					text: "以下设备已出过相同项目、相同客户、相同数量和名称：\n" + res.data + "\n是否仍然保存？",
					type: "warning",
					showCancelButton: true,
					confirmButtonText: "仍然保存",
					cancelButtonText: "取消"
				}, function(confirm) {
					if (confirm) {
						doSubmit();
					}
				});
			} else {
				doSubmit();
			}
		},
		error: function() {
			// 查重异常不阻断保存
			doSubmit();
		}
	});
}


function getitem(o) {

	$("#_"+o).val('')
	$("#"+o).toggle();

}


function batchedit() {
    var a = $("input[name='ids']:checked").length;
    if (a == 0) {
        swal({
            type: "warning",
            title: "",
            text: "批量修改库存统计信息至少选择一项!!",
        });
        return;
    }
    var batchids = "";
    var id = $("input[name='ids']:checked");
    var str = "";
    $(id).each(function() {
        str += this.value + ",";
    });
    if (str != "") {
        batchids = str.substring(0, str.length - 1);
    }
    $("#stockid").val(batchids);

    $.ajax({
        type:"POST",
        url:getRootPath()+"/pickUpApplication/getPnameByIds",
        data:{ids:batchids},
        dataType:"json",
        success:function(res){
            if(res.status == 200){
                var pnameList = res.data;
                // 用于存放所有项目经理，自动去重
                let pmSet = new Set();

                $.each(pnameList,function(i,item){
                    if(item.pm){
                        // 按 / 分割
                        let pmArr = item.pm.split("/");
                        pmArr.forEach(name=>{
                            let trimName = name.trim();
                            if(trimName){
                                pmSet.add(trimName);
                            }
                        })
                    }
                });

                var optionHtml = '<option value="">--请选择项目经理--</option>';
                // Set转数组循环渲染下拉
                Array.from(pmSet).forEach(pmName=>{
                    optionHtml += `<option value="${pmName}">${pmName}</option>`;
                });
                $("#_it8").html(optionHtml);
            }else{
                $("#_it8").html('<option value="">暂无项目信息</option>');
            }
            $("#editForm").modal('show');
        }
    })
}


function batchEditForm() {
	var a = $("input[name='item']:checked").length;
	if (a == 0) {
		swal({
			type: "warning",
			title: "",
			text: "批量修改预库存信息至少选择一项!!",
		});
		return;
	}
    // 新增校验：勾选项目经理时不能选空
    if($("input[name='item'][value='personInCharge']").prop("checked")){
        if(!$("#_it8").val()){
            swal({type:"warning",text:"请选择项目经理"});
            return;
        }
    }
    // 新增校验：勾选项目名称/客户/发布人时不能选空
    if($("input[name='item'][value='pname']").prop("checked")){
        if(!$("#_it1").val()){
            swal({type:"warning",text:"请选择项目名称"});
            return;
        }
    }
    if($("input[name='item'][value='newCustomer']").prop("checked")){
        if(!$("#_it2").val()){
            swal({type:"warning",text:"请选择客户"});
            return;
        }
    }

	var description = 	$("#_it7").val();
    var personInCharge = $("#_it8").val();

	$.ajax({
		dataType: "json",
		type: "POST",
		url: getRootPath() + "/pickUpApplication/batchEdit",
		data: $("#batchStockStatisticsForm").serialize(),
		success: function(data) {
			if(data.status == 200){
				var batchids = "";
				var id = $("input[name='ids']:checked");
				$(id).each(function() {
					if(description!=""){
					 	$("#description_"+this.value).text(description);
					}
                    if(personInCharge){
                        $(`#${this.value}`).closest("tr").find("td:eq(7)").text(personInCharge);
                    }
                    if($("input[name='item'][value='pname']").prop("checked")){
                        $(`#${this.value}`).closest("tr").find("td:eq(1)").text($("#_it1 option:selected").text());
                    }
                    if($("input[name='item'][value='newCustomer']").prop("checked")){
                        $(`#${this.value}`).closest("tr").find("td:eq(2)").text($("#_it2 option:selected").text());
                    }
                    if($("input[name='item'][value='accepter']").prop("checked")){
                        $(`#${this.value}`).closest("tr").find("td:eq(6)").text($("#_it3").val());
                    }
				});

				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/right.png',
					'content': data.msg,
					'closeTime': 2000,
				})
				$("#editForm").modal('hide');
			}else{
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/error.png',
					'content': data.msg,
					'closeTime': 2000,
				})
			}
		}
	});
}


















