package zhongchiedu.wechat.config;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

/**
 * 微信端全局异常兜底（此前 WX 全模块无任何 @ControllerAdvice，未捕获异常会直接暴露
 * Spring Whitelabel / 500 原始堆栈）。
 * 
 * 处理策略：
 * - 页面请求（服务端渲染 thymeleaf）异常 -> 跳转已有 school/error 视图
 * - AJAX / 消费 application/json 的请求异常 -> 返回 JSON {success:false,errorCode,errorMsg}
 *   与项目主应用既有 JSON 风格（success/errorCode/errorMsg/data）保持一致。
 */
@ControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(Exception.class)
	public Object handleException(Exception ex, HttpServletRequest request, HttpServletResponse response) {
		log.error("微信端未捕获异常 uri={}", request.getRequestURI(), ex);
		if (isJsonRequest(request)) {
			response.setContentType("application/json;charset=UTF-8");
			response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
			try {
				String msg = (ex != null && ex.getMessage() != null) ? ex.getMessage() : "server error";
				response.getWriter().write(
						"{\"success\":false,\"errorCode\":\"500\",\"errorMsg\":\"" + escapeJson(msg) + "\"}");
			} catch (Exception ignore) {
				// 输出失败则放弃，仍由容器兜底
			}
			return null;
		}
		return "school/error";
	}

	private boolean isJsonRequest(HttpServletRequest request) {
		String xrw = request.getHeader("X-Requested-With");
		if ("XMLHttpRequest".equalsIgnoreCase(xrw)) {
			return true;
		}
		String accept = request.getHeader("Accept");
		if (accept != null && accept.contains("application/json")) {
			return true;
		}
		String uri = request.getRequestURI();
		return uri != null && (uri.contains("/api/") || uri.endsWith(".json"));
	}

	private String escapeJson(String s) {
		if (s == null) {
			return "";
		}
		return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")
				.replace("\t", " ");
	}
}
