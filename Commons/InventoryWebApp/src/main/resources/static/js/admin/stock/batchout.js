//data : $("#BatchOutstockStatisticsForm").serialize(),
//批量出库提交
function batchFormSubmit() {
	var tp = $("#type").val();
	if (tp == "1") {
		// 收集勾选的库存设备，拼接为逗号分隔的单个参数（保证多选全部出库）
		var ids = [];
		var nums = [];
		$("#stocklist tr").each(function() {
			var id = $(this).find("input[data-batchid]").attr("data-batchid");
			var num = $(this).find("input[id^='stocknum_']").val();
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
		var postData = $("#BatchOutstockStatisticsForm").serialize()
			+ "&batchid=" + encodeURIComponent(ids.join(","))
			+ "&batchnum=" + encodeURIComponent(nums.join(","));
		$.ajax({
			dataType: "json",
			type: "POST",
			url: getRootPath() + "/stockStatistics/batchOut",
			data: postData,
			success: function(data) {
				if (data.status == 200) {
					$.each(data.data, function(index, item) {
						var newInventory = item.newNum;
						var remainingNum = item.remainingNum;
						if (newInventory > 5) {
							$("#inventory_" + item.id).css("color", "green");
						} else if (newInventory == 0) {
							$("#inventory_" + item.id).css("color", "red");
						} else {
							$("#inventory_" + item.id).css("color", "blue");
						}
						if (remainingNum > 5) {
							$("#remainingNum_" + item.id).css("color", "green");
						} else if (remainingNum <= 0) {
							$("#remainingNum_" + item.id).css("color", "red");
						} else {
							$("#remainingNum_" + item.id).css("color", "blue");
						}

						$("#inventory_" + item.id).text(newInventory);
						$("#remainingNum_" + item.id).text(remainingNum.toFixed(2));
					});
					jqueryAlert({
						'icon': getRootPath() + '/plugs/alert/img/right.png',
						'content': data.msg,
						'closeTime': 2000,
					})

					$("#mystockbatchout").modal('hide');
				} else {
					jqueryAlert({
						'icon': getRootPath() + '/plugs/alert/img/error.png',
						'content': data.msg,
						'closeTime': 2000,
					})
				}


			}
		});
	} else if (tp == "2") {
		// 收集勾选的库存设备，拼接为逗号分隔的单个参数（保证多选全部预出库）
		var ids = [];
		var nums = [];
		$("#stocklist tr").each(function() {
			var id = $(this).find("input[data-batchid]").attr("data-batchid");
			var num = $(this).find("input[id^='stocknum_']").val();
			if (id) {
				ids.push(id);
				nums.push(num);
			}
		});
		if (ids.length == 0) {
			jqueryAlert({
				'icon': getRootPath() + '/plugs/alert/img/error.png',
				'content': "请至少添加一个预出库设备！",
				'closeTime': 2000,
			})
			return;
		}
		var pname = $("#number-multiple3").val();
		var newCustomer = $("#number-multiple4").val();

		// 组装提交数据（含 batchid/batchnum），供校验与正式提交复用
		var postData = $("#BatchOutstockStatisticsForm").serialize()
			+ "&batchid=" + encodeURIComponent(ids.join(","))
			+ "&batchnum=" + encodeURIComponent(nums.join(","));

		var doSubmit = function() {
			$.ajax({
				dataType: "json",
				type: "POST",
				url: getRootPath() + "/pickUpApplication/batchOut",
				data: postData,
				success: function(data) {
					if (data.status == 200) {

						jqueryAlert({
							'icon': getRootPath() + '/plugs/alert/img/right.png',
							'content': data.msg,
							'closeTime': 2000,
						})
						window.location.href = "pickUpApplications";

					} else {
						jqueryAlert({
							'icon': getRootPath() + '/plugs/alert/img/error.png',
							'content': data.msg,
							'closeTime': 2000,
						})
					}
				}
			});
		};

		// 重复出库提醒：相同 项目/客户/设备/数量 已出库(status=2) 的，提醒并请确认
		if (pname && newCustomer) {
			$.ajax({
				dataType: "json",
				type: "POST",
				url: getRootPath() + "/pickUpApplication/checkDuplicateOutboundBatch",
				data: "pnameId=" + encodeURIComponent(pname)
					+ "&newCustomerId=" + encodeURIComponent(newCustomer)
					+ "&stockIds=" + encodeURIComponent(ids.join(","))
					+ "&qtys=" + encodeURIComponent(nums.join(",")),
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
		} else {
			doSubmit();
		}
	}



}


//校验库存
function setStockNum(o) {

	var val = $("#stocknum_" + o).val();

	$.ajax({
		dataType: "json",
		type: "POST",
		url: getRootPath() + "/stock/checkNum",
		data: "id=" + o + "&num=" + val,
		success: function(data) {

			if (data.status == 200) {


			} else {
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/error.png',
					'content': data.msg,
					'closeTime': 2000,
				})
				$("#stocknum_" + o).val('')

			}

		}
	});


}








function getprojectNames2() {
	// 需要通过ajax加载对应的菜单列表
	$.ajax({
		type: 'POST',
		url: getRootPath() + "/stock/getProjectNames",
		dataType: "json",
		success: function(data) {
			var projectNames = '';
			$.each(data.data, function(index, item) {
				projectNames += "<li><a href='#'" + "onclick=setbatchProjectName('"
					+ item + "')>" + item + "</a></li>"
			});
			$("#batchmenu").html(projectNames)
		}
	});
}



//根据选择的项目来获取项目经理 项目助理
function getpname() {
	$.ajax({
		dataType: "json",
		type: "POST",
		url: getRootPath() + "/pName/ajaxgetPname",
		data: "id=" + $("#number-multiple3").val(),
		success: function(data) {

			if (data.status == 200) {
					$("#projectManager").html('');
				var pname = data.data;
			 var nameArray = pname.pm.split("/");
            // 遍历数组生成下拉选项
            $.each(nameArray, function(index, value){
                $("#projectManager").append(
                    $("<option></option>").val(value).text(value)
                );
            });
				
				//$("#projectManager").val(pname.pm);
				$("#projectAssistant").val(pname.assistant);
			} else {
				jqueryAlert({
					'icon': getRootPath() + '/plugs/alert/img/error.png',
					'content': data.msg,
					'closeTime': 2000,
				})
			}
		}
	});


}








//
//
// // 检查库存是否足够
// jQuery.validator.checkNum("checkNum", function(value, element) {
// var oldVal = $("#"+element).val();
// if(value > oldVal){
// return false ;
// }
// return true ;
// }, "出库数量不能大于当前库存数量");
//

