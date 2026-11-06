$(document).ready(function() { 

	// 侧边栏收起/展开状态记忆（cookie），避免每次刷新都被强制展开
	function setSidebarCookie(collapsed) {
		try {
			var d = new Date();
			d.setTime(d.getTime() + 365 * 24 * 3600 * 1000);
			document.cookie = "sidebar_collapsed=" + (collapsed ? "1" : "0")
				+ "; expires=" + d.toUTCString() + "; path=/";
		} catch (e) {}
	}
	function getSidebarCookie() {
		try {
			var m = document.cookie.match(/(?:^|;\s*)sidebar_collapsed=([^;]+)/);
			return m ? m[1] : null;
		} catch (e) { return null; }
	}

	// toggle skin select	
	$("#skin-select #toggle").click(function() { 

		if($(this).hasClass('active')) {
			$(this).removeClass('active')
			$('#skin-select').animate({ left:0 }, 100);	
			$('.wrap-fluid').css({"width":"auto","margin-left":"250px"});
			$('.navbar').css({"margin-left":"240px"});

			$('#skin-select li').css({"text-align":"left"});
			$('#skin-select li span, ul.topnav h4, .side-dash, .noft-blue, .noft-purple-number, .noft-blue-number, .title-menu-left').css({"display":"inline-block", "float":"none"});
			//$('body').css({"padding-left":"250px"});
			
			
			$('.ul.topnav li a:hover').css({" background-color":"green!important"});

			$('.ul.topnav h4').css({"display":"none"});

			$('.tooltip-tip2').addClass('tooltipster-disable');
			$('.tooltip-tip').addClass('tooltipster-disable');

			
			$('.datepicker-wrap').css({"position":"absolute", "right":"300px"});
			$('.skin-part').css({"visibility":"visible"});
			$('#menu-showhide, .menu-left-nest').css({"margin":"10px"});
			$('.dark').css({"visibility":"visible"});

			$('.search-hover').css({"display":"none"});
			$('.dropdown-wrap').css({"position":"absolute", "left":"0px", "top":"53px"});

			// 记忆：展开
			setSidebarCookie(false);


			
		} else {
			$(this).addClass('active')
			

			//$('#skin-select').animate({ left:-200 }, 100);
			$('#skin-select').animate({ left:-200 }, 100);

			$('.wrap-fluid').css({"width":"auto", "margin-left":"50px"});
			$('.navbar').css({"margin-left":"50px"});

			$('#skin-select li').css({"text-align":"right"});
			$('#skin-select li span, ul.topnav h4, .side-dash, .noft-blue, .noft-purple-number, .noft-blue-number, .title-menu-left').css({"display":"none"});
			//$('body').css({"padding-left":"50px"});
			$('.tooltip-tip2').removeClass('tooltipster-disable');
			$('.tooltip-tip').removeClass('tooltipster-disable');
			
			$('.datepicker-wrap').css({"position":"absolute", "right":"84px"});
			
			$('.skin-part').css({"visibility":"visible", "top":"3px"});
			$('.dark').css({"visibility":"hidden"});
			$('#menu-showhide, .menu-left-nest').css({"margin":"0"});

			$('.search-hover').css({"display":"block", "position":"absolute", "right":"-100px"});

			$('.dropdown-wrap').css({"position":"absolute", "left":"-10px", "top":"53px"});

			// 记忆：收起
			setSidebarCookie(true);


			

		}
		return false;
	});
	
	
	// 根据 cookie 恢复侧边栏状态：若上次是收起，则保持收起（不再每次强制展开）
	try {
		var collapsed = getSidebarCookie();
		if (collapsed === "1") {
			// 直接以“收起”状态呈现，不触发动画
			$("#skin-select #toggle").addClass('active');
			$('#skin-select').css({ left:-200 });
			$('.wrap-fluid').css({"width":"auto","margin-left":"50px"});
			$('.navbar').css({"margin-left":"50px"});
			$('#skin-select li').css({"text-align":"right"});
			$('#skin-select li span, ul.topnav h4, .side-dash, .noft-blue, .noft-purple-number, .noft-blue-number, .title-menu-left').css({"display":"none"});
			$('.tooltip-tip2').removeClass('tooltipster-disable');
			$('.tooltip-tip').removeClass('tooltipster-disable');
			$('.datepicker-wrap').css({"position":"absolute", "right":"84px"});
			$('.skin-part').css({"visibility":"visible", "top":"3px"});
			$('.dark').css({"visibility":"hidden"});
			$('#menu-showhide, .menu-left-nest').css({"margin":"0"});
			$('.search-hover').css({"display":"block", "position":"absolute", "right":"-100px"});
			$('.dropdown-wrap').css({"position":"absolute", "left":"-10px", "top":"53px"});
		} else {
			// 默认（无 cookie 或 cookie='0'）：保持展开，复用"展开"分支的内联样式
			// （原版靠 setTimeout 触发一次 click 展开；去掉该 setTimeout 后默认会停在收起态，这里显式补回展开态）
			$('#skin-select').css({ left:0 });
			$('.wrap-fluid').css({"width":"auto","margin-left":"250px"});
			$('.navbar').css({"margin-left":"240px"});
			$('#skin-select li').css({"text-align":"left"});
			$('#skin-select li span, ul.topnav h4, .side-dash, .noft-blue, .noft-purple-number, .noft-blue-number, .title-menu-left').css({"display":"inline-block", "float":"none"});
			$('.ul.topnav h4').css({"display":"none"});
			$('.tooltip-tip2').addClass('tooltipster-disable');
			$('.tooltip-tip').addClass('tooltipster-disable');
			$('.datepicker-wrap').css({"position":"absolute", "right":"300px"});
			$('.skin-part').css({"visibility":"visible"});
			$('#menu-showhide, .menu-left-nest').css({"margin":"10px"});
			$('.dark').css({"visibility":"visible"});
			$('.search-hover').css({"display":"none"});
			$('.dropdown-wrap').css({"position":"absolute", "left":"0px", "top":"53px"});
		}
	} catch(e) {}
	

}); // end doc.ready
