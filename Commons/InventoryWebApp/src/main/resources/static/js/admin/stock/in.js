var flag = true;
$().ready(function() {

		$("#commentForm").validate();
		var a = "<i class='fa fa-times-circle'></i> ";
		$("#stockStatisticsForm").validate({
			
		submitHandler:function(form){
			// 入库校验：设备名称【无】括号(中/英)且单价为0时，提示是否强制入库；有括号的设备不拦截
			var _name = ($("#stockName").text() || "").trim();
			var _price = $("#price").val();
			var _hasBracket = /[（()）]/.test(_name);
			var _priceEmpty = (_price === undefined || _price === null || String(_price).trim() === "");
			var _priceZero = false;
			if(!_priceEmpty){
				var _p = parseFloat(String(_price).trim());
				_priceZero = (!isNaN(_p) && _p === 0);
			}
			if(!_hasBracket && (_priceZero || _priceEmpty)){
				// 点击"确定"=直接强制入库（单价记为0）；点击"取消"=取消本次入库
				if(!confirm("无括号，单价为0，请确认是否入库!!\n点击“确定”强制入库（单价记为0），点击“取消”取消本次入库。")){
					return false;
				}
			}
			if (flag) {
				flag = false;
				// 校验通过后通过ajax的方式提交
				$.ajax({
					dataType:"json",
					type:"POST",
					url: getRootPath() + "/stockStatistics/in",
					data:$("#stockStatisticsForm").serialize(),
					success:function(data){
						if(data.status == 200){
							flag = true;
							var  newInventory = data.data.newNum;
							var  remainingNum = data.data.remainingNum;
							var id = $("#stockId").val();
							if(newInventory > 5){
								$("#inventory_"+id).css("color","green");
							}else if(newInventory ==0){
								$("#inventory_"+id).css("color","red");
							}else{
								$("#inventory_"+id).css("color","blue");
							}
							if(remainingNum > 5){
								$("#remainingNum_"+id).css("color","green");
							}else if(remainingNum ==0){
								$("#remainingNum_"+id).css("color","red");
							}else{
								$("#remainingNum_"+id).css("color","blue");
							}
							
							$("#inventory_"+id).text(newInventory);
							$("#remainingNum_"+id).text(remainingNum);
							$("#mystockStatistics").modal('hide');
							
							// 判断是否已存在，如果已存在则直接显示
							jqueryAlert({
							    'icon'    : getRootPath() +'/plugs/alert/img/right.png',
							    'content' : data.msg,
							    'closeTime' : 2000,
							})
						}else{
							flag = true;
							// 判断是否已存在，如果已存在则直接显示
						 jqueryAlert({
							    'icon'    : getRootPath() +'/plugs/alert/img/error.png',
							    'content' : data.msg,
							    'closeTime' : 2000,
							})
						}
						
					}
				});
			}},
			
			rules : {
				num : {
					required : true,
					number : true,
					//digits : true
					decimalMaxTwo : true
					},
				price : {
					required : true,
					number : true,
					//digits : true
					decimalMaxTwo : true
					}
			},
			messages : {
				num : {
					required : a + "请输入入库数量！",
					number : a + "请输入一个合法的数字！",
					//digits : a + "请输入整数！"
					decimalMaxTwo : a + "小数点后面最多只能输入2位"
				},
				price : {
					required : a + "请输入单价！",
					number : a + "请输入一个合法的数字！",
					decimalMaxTwo : a + "小数点后面最多只能输入2位"
				}
			}
			
		});




})















