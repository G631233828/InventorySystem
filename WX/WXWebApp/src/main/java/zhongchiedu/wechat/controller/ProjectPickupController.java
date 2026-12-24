package zhongchiedu.wechat.controller;

import java.util.Date;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

import me.chanjar.weixin.common.bean.WxOAuth2UserInfo;
import me.chanjar.weixin.common.bean.oauth2.WxOAuth2AccessToken;
import me.chanjar.weixin.common.error.WxErrorException;
import me.chanjar.weixin.common.service.WxOAuth2Service;
import me.chanjar.weixin.mp.api.WxMpService;
import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.common.utils.Contents;
import zhongchiedu.general.pojo.User;
import zhongchiedu.inventory.pojo.NewCustomer;
import zhongchiedu.inventory.pojo.Pname;
import zhongchiedu.inventory.pojo.ProjectPickup;
import zhongchiedu.inventory.pojo.Stock;
import zhongchiedu.inventory.pojo.StockStatistics;
import zhongchiedu.inventory.service.Impl.NewCustomerServiceImpl;
import zhongchiedu.inventory.service.ProjectPickupService;
import zhongchiedu.inventory.service.SignService;
import zhongchiedu.inventory.service.StockService;
import zhongchiedu.inventory.service.StockStatisticsService;
import zhongchiedu.log.annotation.SystemControllerLog;
import zhongchiedu.wx.config.WxMpProperties;
import zhongchiedu.wx.pojo.WXUserInfo;
import zhongchiedu.wx.service.WXUserInfoService;


/**
 * 施工人员取货出库
 * @author fliay
 *
 */
@Controller
@RequestMapping("/wechat")
public class ProjectPickupController {
	
	@Autowired
	private WxMpService wxMpService;

	@Autowired
	private ProjectPickupService projectPickupService;
	
	@Autowired
	private WXUserInfoService wXUserInfoService;


	@Autowired
	private WxMpProperties wxMpProperties;
	
	@Autowired
	private StockStatisticsService stockStatisticsService;
	
	@Autowired
	private SignService signService;

	@Autowired
	private StockService stockService;

	@Autowired
	private NewCustomerServiceImpl newCustomerService;
	
	/**
	 * 出库页面 （扫码进去）
	 * @throws WxErrorException 
	 */
	@GetMapping(value = "/cargoFromStorage/{stockId}")
	public String cargoFromStorage(HttpServletRequest request,Model model,@PathVariable("stockId") String stockId)  {
		
		// 获取微信端code
				String code = request.getParameter("code");
				// 判断code是否为空，如果为空的话需要通过微信进行重定向
				if (Common.isEmpty(code)) {
					String redirect_uri = wxMpProperties.getServerUrl() +  request.getRequestURI() ;
//						return new ModelAndView(new RedirectView("https://open.weixin.qq.com/connect/oauth2/authorize?" + "appid="
//								+ wxMpProperties.getConfigs().get(0).getAppId() + "&redirect_uri=" + redirect_uri
//								+ "&response_type=code&scope=snsapi_userinfo&state=STATE#wechat_redirect"));
					return "redirect:https://open.weixin.qq.com/connect/oauth2/authorize?" + "appid="
							+ wxMpProperties.getConfigs().get(0).getAppId() + "&redirect_uri=" + redirect_uri
							+ "&response_type=code&scope=snsapi_userinfo&state=STATE#wechat_redirect";
				}
		
		
		
		
		
		
		
		//获取库存商品信息
		Stock stock = this.stockService.findOneById(stockId, Stock.class);
		model.addAttribute("stock", stock);
		BasicDataResult dr=this.newCustomerService.ajaxgetCustomer("幼儿园");
		model.addAttribute("dr",dr);
		// 通过code获取微信相关信息
		WxOAuth2Service oAuth2Service = this.wxMpService.getOAuth2Service();
		WxOAuth2AccessToken accessToken;
		try {
			accessToken = oAuth2Service.getAccessToken(code);
			WxOAuth2UserInfo userInfo = oAuth2Service.getUserInfo(accessToken, null);
			model.addAttribute("userInfo", userInfo);
			WXUserInfo wXUserInfo = new WXUserInfo();
			wXUserInfo.setUserInfo(userInfo);
			wXUserInfo.setOpenId(userInfo.getOpenid());
			WXUserInfo getwXUserInfo = this.wXUserInfoService.saveOrUpdate(wXUserInfo);
			model.addAttribute("getwXUserInfo", getwXUserInfo);
		} catch (WxErrorException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		return "general/out";
	}
	
	
	/**
	 * 出库页面 （扫码进去）
	 * @throws WxErrorException 
	 */
	@GetMapping(value = "/batchOut/{stockId}")
	public String batchOut(HttpServletRequest request,Model model,@PathVariable("stockId") String stockId)  {

		
		
		// 获取微信端code
		String code = request.getParameter("code");
		// 判断code是否为空，如果为空的话需要通过微信进行重定向
		if (Common.isEmpty(code)) {
			String redirect_uri = wxMpProperties.getServerUrl() +  request.getRequestURI() ;
//				return new ModelAndView(new RedirectView("https://open.weixin.qq.com/connect/oauth2/authorize?" + "appid="
//						+ wxMpProperties.getConfigs().get(0).getAppId() + "&redirect_uri=" + redirect_uri
//						+ "&response_type=code&scope=snsapi_userinfo&state=STATE#wechat_redirect"));
			return "redirect:https://open.weixin.qq.com/connect/oauth2/authorize?" + "appid="
					+ wxMpProperties.getConfigs().get(0).getAppId() + "&redirect_uri=" + redirect_uri
					+ "&response_type=code&scope=snsapi_userinfo&state=STATE#wechat_redirect";
		}


		String path="general/batchOut";
		
		StockStatistics stock = this.stockStatisticsService.findOneById(stockId, StockStatistics.class);
		model.addAttribute("stock", stock);

		// 负责人==领料人：本人签一次即完成，无需二次复核
		String effPic = Common.isNotEmpty(stock.getPersonInCharge()) ? stock.getPersonInCharge()
				: (stock.getPname() != null ? stock.getPname().getPm() : "");
		boolean samePerson = Common.isNotEmpty(effPic) && effPic.equals(stock.getAccepter());
		model.addAttribute("samePerson", samePerson);

		//
		if(Common.isNotEmpty(stock.getOthersign()) || (samePerson && Common.isNotEmpty(stock.getMysign()))) {
			//两个签名已经提交过 或 同人为本人签收
			Map<Object, Object> map = this.stockStatisticsService.stockStatisticsPickup(stock,"sign");
			model.addAttribute("map", map);
			if(Common.isNotEmpty(stock.getOpenId())) {
				WXUserInfo getwXUserInfo = this.wXUserInfoService.findUserByOpenId(stock.getOpenId());
				model.addAttribute("getwXUserInfo", getwXUserInfo);
			}
			//old 通过订单号查询
//			List<StockStatistics> list = this.stockStatisticsService.findByoutboundOrder(stock.getOutboundOrder());

			List<StockStatistics> list = this.stockStatisticsService.findStockStatisticsToCreateQrcode(stock.getPname(), stock.getNewCustomer(), stock.getAccepter(),stock.getDepotTime());
			model.addAttribute("list", list);
			
			path="general/batchOutSuccess";
			
		}
		if(Common.isNotEmpty(stock.getMysign())) {
			model.addAttribute("sign",stock.getMysign());
		}
		List<StockStatistics> list = this.stockStatisticsService.findStockStatisticsToCreateQrcode(stock.getPname(), stock.getNewCustomer(), stock.getAccepter(),stock.getDepotTime());
		model.addAttribute("list", list);
			model.addAttribute("stock", stock);

			// 通过code获取微信相关信息
			WxOAuth2Service oAuth2Service = this.wxMpService.getOAuth2Service();
			WxOAuth2AccessToken accessToken;
			try {
				accessToken = oAuth2Service.getAccessToken(code);
				WxOAuth2UserInfo userInfo = oAuth2Service.getUserInfo(accessToken, null);
				model.addAttribute("userInfo", userInfo);
				WXUserInfo wXUserInfo = new WXUserInfo();
				wXUserInfo.setUserInfo(userInfo);
				wXUserInfo.setOpenId(userInfo.getOpenid());
				WXUserInfo getwXUserInfo = this.wXUserInfoService.saveOrUpdate(wXUserInfo);
				model.addAttribute("getwXUserInfo", getwXUserInfo);
			} catch (WxErrorException e) {
				// TODO Auto-generated catch block
				e.printStackTrace();
			}
		
		return path;
	}
	
	
	
	@PostMapping("/projectPickup")
	// 扫码取货入口靠微信 OAuth code 识别身份，扫码用户没有 Shiro 会话；
	// 不能加 @RequiresPermissions，否则抛授权异常被全局异常处理跳到 school/error 错误页。
	@SystemControllerLog(description = "库存取货")
	public String addprojectPickup(Model model,HttpServletRequest request, @ModelAttribute("projectPickup") ProjectPickup projectPickup) {
		try {
			this.projectPickupService.saveOrUpdate(projectPickup);
			WXUserInfo wXUserInfo = this.wXUserInfoService.updateWXuserInfo(projectPickup);
			model.addAttribute("wXUserInfo", wXUserInfo);
		} catch (Exception e) {
			// 保存失败优雅降级：保留提交内容并提示，避免 500
			if (projectPickup.getCreateTime() == null) {
				projectPickup.setCreateTime(new Date());
			}
			model.addAttribute("errorMsg", "保存失败，请稍后重试");
		}
		model.addAttribute("projectPickup", projectPickup);
		return "/general/success";
	}

	@PostMapping("/stockStatisticsPickup")
	// 扫码签字入口靠微信 OAuth code 识别身份，扫码用户没有 Shiro 会话；
	// 不能加 @RequiresPermissions，否则抛授权异常被全局异常处理跳到 school/error 错误页。
	@SystemControllerLog(description = "签字")
	public String stockStatisticsPickup(Model model,HttpServletRequest request, @ModelAttribute("stockStatistics") StockStatistics stockStatistics) {
		try {
			Map<Object, Object> map = this.stockStatisticsService.stockStatisticsPickup(stockStatistics,"notsign");
			// 后端检测到空白签名：退回签字页提示重签，不标记已签名
			if (map != null && map.containsKey("signError")) {
				StockStatistics st = this.stockStatisticsService.findOneById(stockStatistics.getId(), StockStatistics.class);
				model.addAttribute("stock", st);
				String effPic = Common.isNotEmpty(st.getPersonInCharge()) ? st.getPersonInCharge()
						: (st.getPname() != null ? st.getPname().getPm() : "");
				model.addAttribute("samePerson", Common.isNotEmpty(effPic) && effPic.equals(st.getAccepter()));
				if (Common.isNotEmpty(st.getMysign())) {
					model.addAttribute("sign", st.getMysign());
				}
				List<StockStatistics> list = this.stockStatisticsService.findStockStatisticsToCreateQrcode(
						st.getPname(), st.getNewCustomer(), st.getAccepter(), st.getDepotTime());
				model.addAttribute("list", list);
				model.addAttribute("errorMsg", map.get("signError"));
				return "/general/batchOut";
			}
			ProjectPickup p = new ProjectPickup();
			p.setOpenId(stockStatistics.getOpenId());
			WXUserInfo wXUserInfo = this.wXUserInfoService.updateWXuserInfo(p);
			model.addAttribute("wXUserInfo", wXUserInfo);
			model.addAttribute("map", map);
	//		List<StockStatistics> list = this.stockStatisticsService.findByoutboundOrder(map.get("outboundOrder").toString());
			List<StockStatistics> list =  this.stockStatisticsService.findStockStatisticsToCreateQrcode((Pname)map.get("pName"), (NewCustomer)map.get("newCustomer"), map.get("accepter").toString(),null);
			model.addAttribute("list", list);
			return "/general/batchOutSuccess";
		} catch (Exception e) {
			// 签名确认失败优雅降级：回到反馈单视图并提示，避免 500
			ProjectPickup p = new ProjectPickup();
			p.setOpenId(stockStatistics.getOpenId());
			if (p.getCreateTime() == null) {
				p.setCreateTime(new Date());
			}
			model.addAttribute("projectPickup", p);
			model.addAttribute("errorMsg", "签字确认失败，请刷新后重试");
			return "/general/success";
		}
	}

	
	
	@GetMapping("/findprojectPickup/{id}")
	@SystemControllerLog(description = "查看取货记录")
	public String findprojectPickup(@PathVariable("id") String id ,Model model) {
	

		ProjectPickup projectPickup = this.projectPickupService.findOneById(id, ProjectPickup.class);
		WXUserInfo wXUserInfo = this.wXUserInfoService.updateWXuserInfo(projectPickup);
		model.addAttribute("wXUserInfo", wXUserInfo);
		model.addAttribute("projectPickup", projectPickup);
		
		return "/general/success";
	}

	
	
	
	
	
	
	@RequestMapping(value = "/projectPickupStockStatistics/in", method = RequestMethod.POST, produces = "application/json;charset=UTF-8")
	@ResponseBody
	@RequiresPermissions(value = "stockStatistics:in")
	@SystemControllerLog(description = "微信端一键出库")
	public BasicDataResult in(String id, HttpSession session) {
		User user = (User) session.getAttribute(Contents.WECHAT_WEB_SESSION);
		if(Common.isNotEmpty(id)) {
			ProjectPickup projectPickup = this.projectPickupService.findOneById(id, ProjectPickup.class);
			if(projectPickup!=null) {
				
				if(projectPickup.getStock()==null) {
					return new BasicDataResult(400, "出库过程中遇到问题，当前设备需要进行手动出库", null);
				}
				
				StockStatistics stockStatistics = new StockStatistics();
				stockStatistics.setPersonInCharge(projectPickup.getProjectLeader());
				stockStatistics.setProjectName(projectPickup.getEntryName());
				stockStatistics.setCustomer(projectPickup.getItemNo());
				stockStatistics.setNum(projectPickup.getNum());
				stockStatistics.setInOrOut(false);
				stockStatistics.setStock(projectPickup.getStock());
				BasicDataResult inOrOutstockStatistics = this.stockStatisticsService.inOrOutstockStatistics(stockStatistics, user);
				if(inOrOutstockStatistics.getStatus()==200) {
					//出库成功
					projectPickup.setStatus(true);
					this.projectPickupService.saveOrUpdate(projectPickup);
				}
				return new BasicDataResult(inOrOutstockStatistics.getStatus(), inOrOutstockStatistics.getMsg(), null);
			}
		}
		return new BasicDataResult(400, "出库过程中遇到未知错误", null);
		
		
	}
	
	
	
	
}
